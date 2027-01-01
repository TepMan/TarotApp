import codecs
import logging
import os
import queue
import re
import signal
import struct
import subprocess
import tempfile
import threading
import time
import urllib.error
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


LOG = logging.getLogger("tarot-ai")
SLOT = threading.Lock()
MODEL_READY = threading.Event()
TIMEOUT = int(os.environ.get("TAROT_AI_TIMEOUT_SECONDS", "300"))
EFFORT = os.environ.get("TAROT_AI_EFFORT", "medium")
MAX_REQUEST = 128 * 1024


def decode_request(body):
    parts = []
    offset = 0
    for _ in range(2):
        if offset + 4 > len(body):
            raise ValueError("Incomplete request")
        length = struct.unpack_from(">I", body, offset)[0]
        offset += 4
        if length == 0 or offset + length > len(body):
            raise ValueError("Invalid request length")
        parts.append(body[offset:offset + length].decode("utf-8"))
        offset += length
    if offset != len(body):
        raise ValueError("Unexpected request data")
    return parts


def read_output(pipe, kind, events, stop):
    decoder = codecs.getincrementaldecoder("utf-8")("replace")

    def enqueue(text):
        while not stop.is_set():
            try:
                events.put((kind, text), timeout=0.2)
                return
            except queue.Full:
                continue

    try:
        while not stop.is_set():
            chunk = os.read(pipe.fileno(), 1024)
            if not chunk:
                break
            text = decoder.decode(chunk)
            if text:
                enqueue(text)
        tail = decoder.decode(b"", final=True)
        if tail:
            enqueue(tail)
    finally:
        enqueue(None)
        pipe.close()


class Handler(BaseHTTPRequestHandler):
    SYSTEM_ARG_PATTERN = re.compile(r"^[A-Za-z0-9 .,!?;:()\[\]{}'\"/\-_]+$")

    def validate_cli_text(self, value, field_name, max_len):
        if not isinstance(value, str) or not value:
            raise ValueError(f"Invalid {field_name}")
        if len(value) > max_len:
            raise ValueError(f"{field_name} too long")
        for ch in value:
            code = ord(ch)
            if code == 0 or (code < 32 and ch not in ("\n", "\r", "\t")):
                raise ValueError(f"Invalid characters in {field_name}")

    def validate_system_for_cli(self, value):
        if value.startswith("-"):
            raise ValueError("Invalid system value")
        if not self.SYSTEM_ARG_PATTERN.fullmatch(value):
            raise ValueError("Invalid characters in system")

    def do_GET(self):
        self.send_response(200 if self.path == "/health" else 404)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_POST(self):
        if self.path != "/analyze":
            self.send_error(404)
            return
        try:
            length = int(self.headers.get("Content-Length", "0"))
            if not 0 < length <= MAX_REQUEST:
                raise ValueError("Invalid content length")
            system, prompt = decode_request(self.rfile.read(length))
            self.validate_cli_text(system, "system", 8000)
            self.validate_system_for_cli(system)
            self.validate_cli_text(prompt, "prompt", 64000)
        except (ValueError, UnicodeDecodeError):
            self.send_error(400, "Invalid request")
            return
        if not SLOT.acquire(blocking=False):
            self.send_error(429, "Analysis already running")
            return
        try:
            self.analyze(system, prompt)
        finally:
            SLOT.release()

    def frame(self, kind, text=""):
        data = text.encode("utf-8")
        self.wfile.write(kind.encode("ascii") + struct.pack(">I", len(data)) + data)
        self.wfile.flush()

    def analyze(self, system, prompt):
        process = None
        stop = threading.Event()
        threads = []
        workdir = None
        try:
            self.send_response(200)
            self.send_header("Content-Type", "application/octet-stream")
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            end = time.monotonic() + TIMEOUT
            if not MODEL_READY.is_set():
                self.frame("A", "Das Modell wird geladen. Bitte warte einen Moment.\n")
            while not MODEL_READY.wait(timeout=1):
                if time.monotonic() >= end:
                    self.frame("E", "Das Modell konnte innerhalb des Zeitlimits nicht geladen werden.")
                    return
                self.frame("H")
            workdir = tempfile.TemporaryDirectory(prefix="tarot-collider-")
            try:
                command = ["collider", "--all-tools", "--show-thinking", "--raw",
                           "--approval", "workspace", "--max-steps", "12",
                           "--max-tokens", "3000", "--effort", EFFORT,
                           "--no-autostart", "--system", system]
                command.extend(["--", prompt])
                process = subprocess.Popen(
                    command, cwd=workdir.name, stdin=subprocess.DEVNULL,
                    stdout=subprocess.PIPE, stderr=subprocess.PIPE, start_new_session=True,
                )
                events = queue.Queue(maxsize=256)
                for pipe, kind in ((process.stdout, "T"), (process.stderr, "A")):
                    thread = threading.Thread(target=read_output, args=(pipe, kind, events, stop), daemon=True)
                    thread.start()
                    threads.append(thread)
                closed = 0
                while closed < 2:
                    if time.monotonic() >= end:
                        self.frame("E", "Die KI-Auswertung hat das Zeitlimit überschritten.")
                        return
                    try:
                        kind, text = events.get(timeout=1)
                    except queue.Empty:
                        self.frame("H")
                        continue
                    if text is None:
                        closed += 1
                    else:
                        self.frame(kind, text)
                exit_code = process.wait(timeout=max(1, end - time.monotonic()))
                if exit_code:
                    LOG.warning("Collider exited with status %s", exit_code)
                    self.frame("E", "Die KI-Auswertung ist fehlgeschlagen. Prüfe den KI-Dienst.")
                else:
                    self.frame("C")
            finally:
                stop.set()
                # Keep the leader unreaped until its process group has been terminated.
                if process and process.returncode is None:
                    try:
                        os.killpg(process.pid, signal.SIGKILL)
                    except ProcessLookupError:
                        pass
                    process.wait()
                for thread in threads:
                    thread.join(timeout=2)
        except (BrokenPipeError, ConnectionResetError):
            LOG.info("Client disconnected from AI stream")
        except (OSError, subprocess.TimeoutExpired):
            LOG.exception("Collider execution failed")
            try:
                self.frame("E", "Der KI-Dienst konnte Collider nicht ausführen.")
            except OSError:
                pass
        finally:
            if workdir:
                workdir.cleanup()


def watch_model(process, httpd):
    while process.poll() is None:
        if not MODEL_READY.is_set():
            try:
                with urllib.request.urlopen("http://127.0.0.1:8000/v1/models", timeout=1) as response:
                    if response.status == 200:
                        MODEL_READY.set()
                        LOG.info("Neutrino-2 is ready")
            except (OSError, urllib.error.URLError):
                pass
        time.sleep(1)
    LOG.error("Neutrino-2 server exited with status %s", process.returncode)
    httpd.shutdown()


def main():
    if TIMEOUT < 1:
        raise ValueError("TAROT_AI_TIMEOUT_SECONDS must be at least 1")
    if EFFORT not in {"none", "low", "medium", "high", "xhigh"}:
        raise ValueError("Invalid TAROT_AI_EFFORT")
    logging.basicConfig(level=logging.INFO)
    command = ["fermion", "serve", "neutrino-2", "--host", "127.0.0.1", "--port", "8000"]
    environment = os.environ.copy()
    if environment.get("TAROT_AI_LOW_VRAM", "").lower() == "true":
        command.extend(["--parallel", "1", "--no-spec", "--kv", "compact", "--ctx", "32k"])
        environment.setdefault("N2_ATTN_ELEMS_FIXED", "1")
        environment.setdefault("N2_ATTN_ELEMS", "1000000")
    process = subprocess.Popen(command, stdin=subprocess.DEVNULL, env=environment)
    httpd = ThreadingHTTPServer(("0.0.0.0", 8090), Handler)
    threading.Thread(target=watch_model, args=(process, httpd), daemon=True).start()
    try:
        httpd.serve_forever()
    finally:
        httpd.server_close()
        if process.poll() is None:
            process.terminate()
            process.wait(timeout=10)
    raise SystemExit(1)


if __name__ == "__main__":
    main()

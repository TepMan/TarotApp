import http.client
import os
import struct
import tempfile
import threading
import time
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

import server


def request_body():
    parts = ("System", "Frage ä")
    return b"".join(struct.pack(">I", len(data)) + data
                    for data in (part.encode("utf-8") for part in parts))


def read_frame(response):
    kind = response.read(1)
    if not kind:
        return None
    length = struct.unpack(">I", response.read(4))[0]
    return kind.decode(), response.read(length).decode()


class WorkerTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.httpd = server.ThreadingHTTPServer(("127.0.0.1", 0), server.Handler)
        cls.httpd_thread = threading.Thread(target=cls.httpd.serve_forever, daemon=True)
        cls.httpd_thread.start()

    @classmethod
    def tearDownClass(cls):
        cls.httpd.shutdown()
        cls.httpd.server_close()
        cls.httpd_thread.join()

    def setUp(self):
        server.MODEL_READY.set()
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.path_patch = patch.dict(os.environ, {"PATH": self.directory.name + os.pathsep + os.environ["PATH"]})
        self.path_patch.start()
        self.addCleanup(self.path_patch.stop)

    def collider(self, script):
        path = Path(self.directory.name) / "collider"
        path.write_text("#!/usr/bin/env python3\n" + script, encoding="utf-8")
        path.chmod(0o755)

    def connect(self):
        connection = http.client.HTTPConnection("127.0.0.1", self.httpd.server_port, timeout=5)
        self.addCleanup(connection.close)
        connection.request("POST", "/analyze", request_body(),
                           {"Content-Type": "application/octet-stream"})
        return connection.getresponse()

    def test_streams_activity_and_answer_before_completion(self):
        self.collider(
            "import os, time\n"
            "os.write(2, 'Denkt ä'.encode())\n"
            "os.write(1, 'Ant'.encode())\n"
            "time.sleep(0.3)\n"
            "os.write(1, 'wort'.encode())\n"
        )
        response = self.connect()
        self.assertEqual(200, response.status)
        frames = []
        while frame := read_frame(response):
            frames.append(frame)
            if frame[0] == "C":
                break
        self.assertEqual("Antwort", "".join(text for kind, text in frames if kind == "T"))
        self.assertEqual("Denkt ä", "".join(text for kind, text in frames if kind == "A"))
        self.assertEqual("C", frames[-1][0])

    def test_waits_until_model_is_ready(self):
        self.collider("print('Bereit', flush=True)\n")
        server.MODEL_READY.clear()
        self.addCleanup(server.MODEL_READY.set)
        timer = threading.Timer(0.2, server.MODEL_READY.set)
        timer.start()
        self.addCleanup(timer.cancel)
        response = self.connect()
        kind, text = read_frame(response)
        self.assertEqual("A", kind)
        self.assertIn("geladen", text)
        frames = []
        while frame := read_frame(response):
            frames.append(frame)
        self.assertEqual("Bereit\n", "".join(text for kind, text in frames if kind == "T"))
        self.assertEqual("C", frames[-1][0])

    def test_nonzero_exit_is_reported_as_error(self):
        self.collider("import sys\nsys.exit(2)\n")
        response = self.connect()
        frames = []
        while frame := read_frame(response):
            frames.append(frame)
        self.assertEqual("E", frames[-1][0])

    def test_timeout_stops_process_and_releases_slot(self):
        self.collider("import time\ntime.sleep(10)\n")
        with patch.object(server, "TIMEOUT", 1):
            response = self.connect()
            frames = []
            while frame := read_frame(response):
                frames.append(frame)
            self.assertEqual("E", frames[-1][0])
            self.assertIn("Zeitlimit", frames[-1][1])
        deadline = time.monotonic() + 3
        while server.SLOT.locked() and time.monotonic() < deadline:
            time.sleep(0.01)
        self.assertFalse(server.SLOT.locked())

    def test_timeout_stops_child_after_collider_exits(self):
        marker = Path(self.directory.name) / "child-finished"
        child = f"import time; from pathlib import Path; time.sleep(2); Path({str(marker)!r}).touch()"
        self.collider(
            "import os, subprocess, sys\n"
            f"subprocess.Popen([sys.executable, '-c', {child!r}])\n"
            "os._exit(0)\n"
        )
        with patch.object(server, "TIMEOUT", 1):
            response = self.connect()
            frames = []
            while frame := read_frame(response):
                frames.append(frame)
            self.assertEqual("E", frames[-1][0])
            self.assertIn("Zeitlimit", frames[-1][1])
        deadline = time.monotonic() + 4
        while server.SLOT.locked() and time.monotonic() < deadline:
            time.sleep(0.01)
        self.assertFalse(server.SLOT.locked())
        time.sleep(2)
        self.assertFalse(marker.exists(), "Collider child continued after timeout")

    def test_disconnect_stops_process_and_releases_slot(self):
        self.collider("import time\ntime.sleep(10)\n")
        connection = http.client.HTTPConnection("127.0.0.1", self.httpd.server_port, timeout=5)
        connection.request("POST", "/analyze", request_body())
        response = connection.getresponse()
        self.assertEqual("H", read_frame(response)[0])
        response.close()
        connection.close()
        deadline = time.monotonic() + 5
        while server.SLOT.locked() and time.monotonic() < deadline:
            time.sleep(0.05)
        self.assertFalse(server.SLOT.locked())

    def test_rejects_malformed_request(self):
        connection = http.client.HTTPConnection("127.0.0.1", self.httpd.server_port, timeout=5)
        self.addCleanup(connection.close)
        connection.request("POST", "/analyze", b"bad")
        self.assertEqual(400, connection.getresponse().status)

    def test_worker_stops_when_model_server_exits(self):
        process = Mock(returncode=1)
        process.poll.return_value = 1
        httpd = Mock()
        server.watch_model(process, httpd)
        httpd.shutdown.assert_called_once()


if __name__ == "__main__":
    unittest.main()

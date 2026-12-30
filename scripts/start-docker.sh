#!/usr/bin/env bash
set -euo pipefail

usage() {
  echo "Aufruf: $0 [cpu|gpu]"
}

if (( $# > 1 )); then
  usage >&2
  exit 2
fi

mode="${1:-cpu}"
case "$mode" in
  cpu|gpu) ;;
  -h|--help) usage; exit 0 ;;
  *) usage >&2; exit 2 ;;
esac

cd "$(dirname "${BASH_SOURCE[0]}")/.."
compose=(docker compose -f docker-compose.yml)
if [[ "$mode" == gpu ]]; then
  compose+=(-f docker-compose.gpu.yml)
fi
if [[ -f docker-compose.override.yml ]]; then
  compose+=(-f docker-compose.override.yml)
fi

echo "Starte TarotApp im ${mode^^}-Modus und warte auf die Dienste ..."
"${compose[@]}" up -d --build --wait --wait-timeout 300

binding=$("${compose[@]}" port frontend 80)
binding="${binding%%$'\n'*}"
port="${binding##*:}"
if [[ ! "$port" =~ ^[0-9]+$ ]]; then
  echo "Frontend-Port konnte nicht ermittelt werden: $binding" >&2
  exit 1
fi
url="http://localhost:$port"

echo "TarotApp ist unter $url erreichbar. Das KI-Modell wird gegebenenfalls noch geladen."
if ! command -v xdg-open >/dev/null 2>&1 || ! xdg-open "$url"; then
  echo "Der Browser konnte nicht geöffnet werden. Bitte $url manuell aufrufen." >&2
  exit 1
fi

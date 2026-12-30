# TarotApp

TarotApp ist eine digitale Arbeitshilfe für das physische Legen von Tarot-Karten.

Du wählst ein Legemuster, trägst je Position die gezogene Karte inkl. Orientierung ein und bekommst direkt Hinweise zur Interpretation.

---

## Inhaltsverzeichnis

- [Schnellstart](#schnellstart)
- [Installations- und Startvarianten](#installations--und-startvarianten)
- [Skripte erklärt](#skripte-erklart)
- [Versionierung und CI](#versionierung-und-ci)
- [Lizenz](#lizenz)

---

## Schnellstart

### Bedienung in 4 Schritten

1. Legemuster auswählen (z. B. 3-Karten-Legung oder Keltisches Kreuz).
2. Pro Position eine Karte auswählen.
3. Bei Bedarf Orientierung umschalten (aufrecht/umgekehrt).
4. Interpretation pro Position lesen.

### Wichtige Projektteile

- `backend/`: Spring Boot API, Datenmodell, JSON-Datenquellen
- `frontend/`: React UI, Board-Logik, Tests
- `static/card_images/720px/`: Tarot-Bilder

Detaillierte technische Doku:

- `backend/README.md`
- `frontend/README.md`

---

## Installations- und Startvarianten

### 1) Lokal als Entwicklungsumgebung (ohne Docker)

Voraussetzungen:

- JDK 21+
- Maven 3.9+
- Node.js 20+

Backend starten:

```bash
cd backend
mvn spring-boot:run
```

Frontend starten (zweites Terminal):

```bash
cd frontend
npm install
npm run dev
```

Aufruf:

- Frontend: `http://localhost:5173`
- Backend/Swagger: `http://localhost:8080/swagger-ui.html`

Optionale lokale KI-Auswertung einrichten:

```bash
./scripts/setup-ai.sh
cd backend
TAROT_AI_ENABLED=true TAROT_AI_COLLIDER_COMMAND=../.venv-ai/bin/collider mvn spring-boot:run
```

Fermion lädt und verifiziert die Neutrino-2-Gewichte bei der ersten Verwendung im lokalen Cache; die rund 4,8-GB-Gewichte werden nicht im Repository abgelegt. Die Auswertung übergibt Fragestellung und Kartenmetadaten, keine Bilder. `--all-tools` aktiviert auch Shell- und Dateisystemwerkzeuge. Ohne Docker ist die KI-Funktion standardmäßig deaktiviert und sollte nur in einer lokalen, vertrauenswürdigen Installation aktiviert werden.

### 2) Docker mit lokalem Build

Unter Linux startet das Skript die Dienste und öffnet das Frontend im Standardbrowser, sobald die Container bereit sind:

```bash
./scripts/start-docker.sh cpu  # CPU (Standard, auch ohne Argument)
./scripts/start-docker.sh gpu  # NVIDIA-GPU
```

Eine vorhandene `docker-compose.override.yml` wird berücksichtigt. Das Skript wartet auf die Container-Healthchecks, nicht auf den vollständigen Modelldownload.

Ein Befehl für Backend, Frontend und den separaten KI-Dienst:

```bash
docker compose up -d --build
```

Der KI-Dienst startet das Modell beim Containerstart; Collider führt die einzelnen Auswertungen aus. Der erste Download benötigt Internet und mehrere Gigabyte Speicherplatz; die Modell- und Download-Caches bleiben in Docker-Volumes über Neustarts und `docker compose down` hinweg erhalten. Das Backend kann schon vor dem Laden des Modells Anfragen beantworten; eine KI-Auswertung wartet bei Bedarf auf das Modell. Ohne GPU-Freigabe läuft das Modell auf der CPU und kann deutlich langsamer sein.

Für NVIDIA-GPUs müssen der NVIDIA-Treiber und das [NVIDIA Container Toolkit](https://docs.nvidia.com/datacenter/cloud-native/container-toolkit/latest/install-guide.html) auf dem Docker-Host eingerichtet sein. Dann mit zusätzlicher GPU-Konfiguration starten:

```bash
docker compose -f docker-compose.yml -f docker-compose.gpu.yml up -d --build
```

Diese Option aktiviert die Collider-`--low-vram` entsprechenden Modelleinstellungen für Grafikkarten mit 8 GB. Eine gleichzeitig laufende lokale Modellinstanz kann denselben GPU-Speicher beanspruchen. Das Zeitlimit beträgt 300 Sekunden; falls der erste Modelldownload länger dauert, kann es beim Start etwa mit `TAROT_AI_TIMEOUT_SECONDS=1800 docker compose up -d --build` erhöht werden (bei GPU-Nutzung dieselbe Variable vor den obigen Befehl setzen). Der Denkaufwand ist standardmäßig `medium` und kann insbesondere für den langsameren CPU-Betrieb mit `TAROT_AI_EFFORT=low` oder `none` reduziert werden.

Die Compose-Variante aktiviert die KI automatisch und bindet Frontend und Backend standardmäßig nur an `127.0.0.1`. Collider darf mit `--all-tools` im KI-Container auch Shell- und Dateisystemwerkzeuge verwenden; die Containertrennung ist keine vollständige Sicherheitsgarantie. Keine sensiblen Host-Verzeichnisse oder Docker-Sockets einbinden und die Anwendung nicht ungeschützt im Netzwerk bereitstellen. Der KI-Dienst veröffentlicht keinen Host-Port.

Stoppen:

```bash
docker compose down
```

Optional lokale Anpassungen (z. B. Ports):

```bash
cp docker-compose.override.example.yml docker-compose.override.yml
```

### 3) Docker mit fertigen GHCR-Images (Deployment)

Die GHCR-Variante enthält derzeit keinen KI-Dienst; dafür die lokale Compose-Buildvariante oben verwenden.

Konfiguration anlegen:

```bash
cp .env.ghcr.example .env.ghcr
```

Dann in `.env.ghcr` setzen:

- `GHCR_OWNER` (GitHub User/Org, kleingeschrieben)
- `APP_VERSION` (z. B. `1.0.2`, `1.0`, `latest`)

Starten:

```bash
docker compose --env-file .env.ghcr -f docker-compose.ghcr.yml up -d
```

Update:

```bash
docker compose --env-file .env.ghcr -f docker-compose.ghcr.yml pull
docker compose --env-file .env.ghcr -f docker-compose.ghcr.yml up -d
```

Stoppen:

```bash
docker compose --env-file .env.ghcr -f docker-compose.ghcr.yml down
```

Optional GHCR-Override (eigene Ports):

```bash
cp docker-compose.ghcr.override.example.yml docker-compose.ghcr.override.yml
```

---

## Skripte erklärt

- `scripts/deploy.sh <version>`
  - setzt `APP_VERSION` in `.env.ghcr`
  - zieht Images aus GHCR und startet/aktualisiert Container
  - wartet auf Healthchecks
- `scripts/rollback.sh <version>`
  - führt einen gezielten Rollback auf eine ältere Version aus
- `scripts/status.sh`
  - zeigt Zielversion aus `.env.ghcr`, Container-Health und Compose-Status

Beispiele:

```bash
bash scripts/deploy.sh 1.0.2
bash scripts/rollback.sh 1.0.1
bash scripts/status.sh
```

Trockenlauf (ohne echte Docker-Aktion):

```bash
bash scripts/deploy.sh 1.0.2 --dry-run
```

---

## Versionierung und CI

- Zentrale Versionsquelle: `version.json`
- Push auf `dev`: Patch-Bump (x.y.z -> x.y.z+1)
- Push auf `main`: Minor-Bump (x.y.z -> x.(y+1).0)
- Major-Version wird manuell in `version.json` erhöht
- GHCR-Publishing läuft nur bei Push auf `main`

---

## Lizenz

- Eigener Quellcode steht unter **Apache License 2.0** (`LICENSE`)
- Tarot-Bilder unter `static/card_images/` stammen aus `https://github.com/mixvlad/TarotCards` und stehen laut Upstream unter **CC BY-NC**
- Bilddateien sind nicht Teil der Apache-2.0-Lizenz

Mehr Details: `THIRD_PARTY_LICENSES.md` und `NOTICE`.


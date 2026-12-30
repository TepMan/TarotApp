# TarotApp

TarotApp ist eine digitale Arbeitshilfe für das physische Legen von Tarot-Karten.

Du wählst ein Legemuster, trägst je Position die gezogene Karte inkl. Orientierung ein und bekommst Hinweise zur Interpretation. Optional deutet das lokal betriebene Modell Neutrino-2 die gesamte Legung zu einer eigenen Fragestellung.

---

## Inhaltsverzeichnis

- [Schnellstart](#schnellstart)
- [KI-Auswertung](#ki-auswertung)
- [Installations- und Startvarianten](#installations--und-startvarianten)
- [Skripte erklärt](#skripte-erklart)
- [Versionierung und CI](#versionierung-und-ci)
- [Lizenz](#lizenz)

---

## Schnellstart

### Vom Klonen zur laufenden Anwendung

Voraussetzungen: Git, Docker Engine mit Compose-Plugin und ein laufender Docker-Dienst. Für die automatisierte Browseröffnung unter Linux wird außerdem `xdg-open` benötigt. Der erste Build und Modelldownload benötigen Internet und mehrere Gigabyte freien Speicherplatz.

1. Repository klonen und das Projektverzeichnis öffnen. Diese Anleitung verwendet den Entwicklungsbranch `dev`, solange die KI-Integration dort liegt:

   ```bash
   git clone --branch dev https://github.com/TepMan/TarotApp.git
   cd TarotApp
   ```

2. Kartenbilder bereitstellen. Sie sind **nicht im TarotApp-Repository enthalten**, werden aber für den Docker-Build benötigt. Das folgende Beispiel lädt das Rider-Waite-Deck aus dem Fremd-Repository und kopiert dessen Bilder an den erwarteten Ort:

   ```bash
   git clone --depth 1 --filter=blob:none --sparse --branch main https://github.com/mixvlad/TarotCards.git ../TarotCards
   git -C ../TarotCards sparse-checkout set tarot/rider-waite/720px
   mkdir -p static/card_images/720px
   cp -n ../TarotCards/tarot/rider-waite/720px/*.jpg static/card_images/720px/
   ```

   Ist `../TarotCards` bereits vorhanden, einen anderen Klonpfad wählen oder einen geeigneten vorhandenen Klon verwenden. `cp -n` überschreibt keine bereits vorhandenen Bilder. Die Dateien müssen direkt in `static/card_images/720px/` liegen, z. B. `static/card_images/720px/00_Fool.jpg`. Die Lizenzbedingungen des jeweils verwendeten Bildsatzes beachten; siehe [Lizenz](#lizenz).

3. Container lokal bauen und starten:

   ```bash
   ./scripts/start-docker.sh cpu
   ```

   Für eine NVIDIA-GPU stattdessen `./scripts/start-docker.sh gpu` verwenden. Dafür müssen NVIDIA-Treiber und [NVIDIA Container Toolkit](https://docs.nvidia.com/datacenter/cloud-native/container-toolkit/latest/install-guide.html) auf dem Host eingerichtet sein. Die GPU-Variante verwendet Einstellungen für Grafikkarten mit 8 GB Speicher.

4. Das Skript wartet auf die Container-Healthchecks und öffnet das Frontend im Standardbrowser. Falls das Öffnen nicht klappt, die ausgegebene URL manuell aufrufen; standardmäßig ist das `http://localhost:5173`.

5. Ein Legemuster und für jede Position eine Karte auswählen. Unter dem Legebild eine Fragestellung eingeben und **KI-Auswertung starten…** auswählen.

Der Modelldownload und das Laden des Modells können nach dem Start der Container noch laufen. Eine früh gestartete Auswertung wartet darauf, jedoch nur bis zum konfigurierten Zeitlimit. Hinweise zu Logs, Volumes und manuellen Compose-Befehlen stehen unter [Docker mit lokalem Build](#2-docker-mit-lokalem-build).

### Bedienung

1. Legemuster auswählen (z. B. 3-Karten-Legung oder Keltisches Kreuz).
2. Pro Position eine Karte auswählen.
3. Bei Bedarf Orientierung umschalten (aufrecht/umgekehrt).
4. Interpretation pro Position lesen.
5. Optional unter dem Legebild eine KI-Auswertung zur eigenen Fragestellung starten.

### Wichtige Projektteile

- `backend/`: Spring Boot API, Datenmodell, JSON-Datenquellen
- `frontend/`: React UI, Board-Logik, Tests
- `ai/`: separater KI-Dienst mit Fermion Collider und Neutrino-2
- `static/card_images/720px/`: lokal bereitzustellende Tarot-Bilder (nicht im Repository enthalten)

Detaillierte technische Doku:

- `backend/README.md`
- `frontend/README.md`

---

## KI-Auswertung

Das Backend übergibt dem Modell eine Rolle als Tarot-Expertin, die Fragestellung sowie Legemuster und Karteninformationen: Positionen, Kartennamen, Orientierung und vorhandene Bedeutungen. **Es werden keine Kartenbilder übergeben.** Das Modell formuliert daraus eine zusammenhängende Deutung; diese ist keine fachliche Beratung und kann Fehler enthalten.

Unter dem Legebild müssen alle Positionen belegt und eine Fragestellung eingegeben sein. Die Checkbox **Modellausgabe während der Berechnung anzeigen** zeigt die laufende Antwort sowie Denktext und Werkzeugmeldungen. Ohne Checkbox erscheint währenddessen ein Ladehinweis; nach Abschluss wird in beiden Fällen die fertige Antwort angezeigt. Es kann jeweils nur eine Auswertung gleichzeitig laufen.

Im lokalen Docker-Betrieb läuft Neutrino-2 im Dienst `ai`; das Backend leitet dessen Ausgabe als Server-Sent Events an das Frontend weiter. Der KI-Dienst startet das Modell beim Containerstart, und Collider führt die Auswertung aus. Ohne Docker kann Collider alternativ lokal als Prozess gestartet werden. Die [GHCR-Variante](#3-docker-mit-fertigen-ghcr-images-deployment) enthält derzeit keinen KI-Dienst.

**Datenschutz und Sicherheit:** Die Inferenz läuft lokal, aber Collider startet mit `--all-tools`: Neben der Websuche sind auch Shell- und Dateisystemwerkzeuge verfügbar. Bei einer Websuche können Informationen an externe Dienste gelangen. Keine sensiblen Daten eingeben, keine sensiblen Host-Verzeichnisse oder Docker-Sockets einbinden und die Anwendung nicht ungeschützt im Netzwerk bereitstellen. Die Containertrennung ist keine vollständige Sicherheitsgarantie. Außerhalb der lokalen Compose-Konfiguration ist die KI standardmäßig deaktiviert.

---

## Installations- und Startvarianten

### 1) Lokal als Entwicklungsumgebung (ohne Docker)

Voraussetzungen:

- JDK 21+
- Maven 3.9+
- Node.js 22.22.2 oder neuer innerhalb der 22.x-Reihe

Die Kartenbilder wie im [Schnellstart](#vom-klonen-zur-laufenden-anwendung) beschrieben bereitstellen, damit sie lokal angezeigt werden.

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

Optionale lokale KI-Auswertung einrichten (im Repository-Root; Python 3 mit `venv` und `pip` erforderlich):

```bash
./scripts/setup-ai.sh
cd backend
TAROT_AI_ENABLED=true TAROT_AI_COLLIDER_COMMAND=../.venv-ai/bin/collider mvn spring-boot:run
```

Fermion lädt und verifiziert die Neutrino-2-Gewichte bei der ersten Verwendung im lokalen Cache; die rund 4,8 GB großen Gewichte werden nicht im Repository abgelegt. Ohne Docker hat Collider Zugriff auf die Berechtigungen des ausführenden Benutzers: nur in einer lokalen, vertrauenswürdigen Umgebung nutzen.

### 2) Docker mit lokalem Build

Der [Schnellstart](#vom-klonen-zur-laufenden-anwendung) verwendet das Startskript. Alternativ können die Images direkt mit Compose lokal gebaut und die drei Dienste gestartet werden:

```bash
docker compose up -d --build
```

Für NVIDIA-GPUs nach Einrichtung des NVIDIA Container Toolkit:

```bash
docker compose -f docker-compose.yml -f docker-compose.gpu.yml up -d --build
```

Das Startskript verwendet CPU, wenn kein Argument angegeben wird, und berücksichtigt eine vorhandene `docker-compose.override.yml`. Bei manuellen GPU-Befehlen mit `-f` muss eine gewünschte Override-Datei zusätzlich mit `-f docker-compose.override.yml` angegeben werden. Das Skript wartet auf die Healthchecks, aber nicht auf den vollständigen Modelldownload. Falls der Browser nicht geöffnet werden kann, bleibt die Anwendung gestartet und die ausgegebene URL kann manuell aufgerufen werden.

#### Betrieb und Fehlerdiagnose

```bash
docker compose ps          # Status und Healthchecks
docker compose logs -f ai  # Modelldownload und Modellstart; Strg+C beendet die Anzeige
docker compose down        # Container und Compose-Netzwerk stoppen/entfernen
```

`Neutrino-2 is ready` im KI-Log signalisiert, dass das Modell geladen ist. Ein gesunder KI-Container allein bedeutet das noch nicht. Bei Problemen auch `docker compose logs backend` prüfen. Ohne GPU-Freigabe läuft das Modell auf der CPU und kann deutlich langsamer sein. Bei GPU-Speicherproblemen eine gleichzeitig laufende lokale Modellinstanz beenden; `nvidia-smi` zeigt die GPU-Belegung.

Das Zeitlimit für Laden und Auswertung beträgt standardmäßig 300 Sekunden. Bei langsamer CPU oder erstem Download kann es erhöht werden; der Denkaufwand ist standardmäßig `medium` und kann auf `none`, `low`, `medium`, `high` oder `xhigh` gesetzt werden:

```bash
TAROT_AI_TIMEOUT_SECONDS=1800 TAROT_AI_EFFORT=low ./scripts/start-docker.sh cpu
```

Diese Variablen werden auch beim GPU-Start oder vor dem jeweiligen Compose-Befehl gesetzt. Frontend und Backend sind standardmäßig nur über `127.0.0.1` erreichbar; der KI-Dienst veröffentlicht keinen Host-Port.

#### Images und persistente Daten

Compose baut die Images für `frontend`, `backend` und `ai` lokal. Das Backend-Image enthält die zum Buildzeitpunkt lokal unter `static/card_images/720px/` vorhandenen Bilder. Nach Änderungen am Quellcode oder an den Bildern das Startskript erneut ausführen oder den passenden Compose-Startbefehl mit `--build` wiederholen. Die lokal gebauten Images sind von den veröffentlichten GHCR-Images unabhängig.

Modellgewichte und Hugging-Face-Cache liegen in den Docker-Volumes `ai-models` und `ai-cache`. Sie bleiben beim Neustart, Neu-Build und bei `docker compose down` erhalten. Der tatsächliche Speicherort hängt von Docker und dem Compose-Projektnamen ab:

```bash
docker volume ls
docker volume inspect DEIN_VOLUME_NAME
```

`DEIN_VOLUME_NAME` durch den vollständigen Namen aus der Liste ersetzen. Im Ergebnis von `inspect` zeigt `Mountpoint` den Pfad auf dem Docker-Host. **Achtung:** `docker compose down -v` löscht die Compose-Volumes samt Modell und Cache; danach ist gegebenenfalls ein erneuter Download erforderlich.

Für lokale Anpassungen, etwa andere Ports:

```bash
cp docker-compose.override.example.yml docker-compose.override.yml
```

### 3) Docker mit fertigen GHCR-Images (Deployment)

Die GHCR-Variante enthält derzeit keinen KI-Dienst; dafür die lokale Compose-Buildvariante oben verwenden.
Der Publishing-Workflow lädt die Kartenbilder für den Backend-Build separat aus einer festgelegten Revision des Rider-Waite-Decks und prüft, ob alle benötigten Dateien vorhanden sind. Ein frischer Checkout enthält sie nicht.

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

- `scripts/start-docker.sh [cpu|gpu]`
  - baut und startet die lokalen Compose-Dienste, wartet auf ihre Healthchecks und öffnet das Frontend mit `xdg-open`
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
- Tarot-Bilder unter `static/card_images/` sind nicht Teil dieses Repositories. Für sie gelten die Bedingungen des jeweils verwendeten Bildsatzes. Das oben verlinkte aktuelle Rider-Waite-Deck wird laut Upstream als gemeinfrei ausgewiesen; ältere oder andere Bildsätze können abweichende Bedingungen haben.
- Bilddateien sind nicht Teil der Apache-2.0-Lizenz

Mehr Details: `THIRD_PARTY_LICENSES.md` und `NOTICE`.


# TarotApp Backend

Spring Boot Backend fuer die TarotApp. Das Backend stellt eine REST-API fuer Karten, Interpretationen und Legemuster sowie einen Endpunkt fuer optionale KI-Auswertungen bereit.

---

## Inhaltsverzeichnis

- [Techstack](#techstack)
- [Aufgabe des Backends](#aufgabe-des-backends)
- [Starten und Testen](#starten-und-testen)
- [Optionale lokale KI-Auswertung](#optionale-lokale-ki-auswertung)
- [API-Endpunkte](#api-endpunkte)
- [Fehlerformat](#fehlerformat)
- [Datenquellen](#datenquellen)
- [Architektur (kurz)](#architektur-kurz)
- [Konfiguration](#konfiguration)
- [CI](#ci)

---

## Techstack

- Java 21
- Spring Boot 4.1
- Spring Web (REST)
- Jackson (JSON)
- springdoc-openapi (Swagger UI)
- Maven
- JUnit 5 / Spring Boot Test

---

## Aufgabe des Backends

- Karten- und Legemusterdaten aus JSON-Dateien laden
- API-Endpunkte fuer Suche, Filter und Details bereitstellen
- Interpretationsdaten je Karte und Orientierung liefern
- Kartenbilder unter `/images/**` ausliefern
- Optionale KI-Auswertungen starten und als Server-Sent Events weiterleiten

---

## Starten und Testen

Voraussetzungen:

- JDK 21+
- Maven 3.9+

Start:

```bash
cd backend
mvn spring-boot:run
```

Tests:

```bash
cd backend
mvn test
```

## Optionale lokale KI-Auswertung

Die KI-Auswertung startet Fermion Collider als lokalen Prozess. Im Repository-Root wird die projektbezogene Installation eingerichtet:

```bash
./scripts/setup-ai.sh
```

Backend lokal mit aktivierter KI starten:

```bash
cd backend
TAROT_AI_ENABLED=true TAROT_AI_COLLIDER_COMMAND=../.venv-ai/bin/collider mvn spring-boot:run
```

Collider startet Neutrino-2 bei Bedarf. Die erste Verwendung lädt die Modellgewichte in den lokalen Fermion-Cache. Das Backend erstellt einen Tarot-Systemprompt und übergibt die Fragestellung, das Legemuster und die Kartenmetadaten samt Orientierung und Bedeutungen; keine Bilddateien. Collider wird mit `--all-tools` gestartet, das neben Websuche auch Shell- und Dateisystemwerkzeuge freischaltet. Eine Websuche kann Informationen an externe Dienste übermitteln. Außerhalb der lokalen Compose-Konfiguration ist die Funktion standardmäßig deaktiviert (`TAROT_AI_ENABLED=false`). Nur in einer vertrauenswürdigen Umgebung nutzen und das aktivierte Backend niemals ungeschützt im Netzwerk bereitstellen.

Bei `docker compose up -d --build` läuft Collider stattdessen im separaten Dienst `ai`; das Backend leitet dessen Live-Ausgaben über SSE weiter. `TAROT_AI_SERVICE_URL` legt bei Bedarf den internen Dienst-Endpunkt fest; ohne diese Einstellung bleibt der lokale Prozessstart erhalten. Das Modell startet mit dem KI-Dienst, persistente Volumes speichern die beim ersten Start heruntergeladenen Gewichte. GPU-Konfiguration und weitere Hinweise stehen in der [Haupt-README](../README.md#2-docker-mit-lokalem-build). Die GHCR-Variante enthält weiterhin keinen KI-Dienst.

`TAROT_AI_TIMEOUT_SECONDS` begrenzt die Auswertung einschließlich des Wartens auf das Modell (Standard: 300 Sekunden). Im Compose-KI-Dienst steuert `TAROT_AI_EFFORT` den Denkaufwand (Standard: `medium`). Die Healthchecks melden die Erreichbarkeit der Dienste, nicht den Abschluss des Modelldownloads. Es kann jeweils nur eine Auswertung gleichzeitig laufen.

API/Docs:

- API Basis: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`

---

## API-Endpunkte

### Karten

| Methode | Endpoint | Beschreibung |
|---------|----------|--------------|
| GET | `/api/cards` | Alle Karten |
| GET | `/api/cards?suit=...` | Genau ein Suit-Filter |
| GET | `/api/cards?search=...` | Genau eine Namenssuche |
| GET | `/api/cards?number=...` | Genau ein Nummernfilter |
| GET | `/api/cards/suits` | Alle verfuegbaren Suits |
| GET | `/api/cards/{name}` | Einzelkarte nach Namen |
| GET | `/api/cards/{name}/interpretation?orientation=upright` | Interpretation der Karte; alternativ `orientation=reversed` |

Wichtige Regel fuer `/api/cards`:

- Es ist genau ein Filter gleichzeitig erlaubt (`suit` oder `search` oder `number`).
- Bei mehreren Filtern kommt `400 Bad Request`.

### Legemuster

| Methode | Endpoint | Beschreibung |
|---------|----------|--------------|
| GET | `/api/spreads` | Kompakte Liste aller Legemuster |
| GET | `/api/spreads/{id}` | Legemuster inklusive Positionen |

### KI-Auswertung

| Methode | Endpoint | Beschreibung |
|---------|----------|--------------|
| POST | `/api/ai/readings` | Optionale KI-Auswertung als Server-Sent-Events-Stream |

---

## Fehlerformat

Alle Fehler werden im selben JSON-Format geliefert:

```json
{
  "status": 404,
  "error": "NOT_FOUND",
  "message": "Keine Karte mit diesem Namen gefunden.",
  "path": "/api/cards/Unbekannt"
}
```

Umgesetzt in:

- `src/main/java/com/tarotapp/exception/GlobalExceptionHandler.java`
- `src/main/java/com/tarotapp/api/ApiError.java`

---

## Datenquellen

| Datei | Inhalt |
|-------|--------|
| `src/main/resources/data/complete.json` | 78 Tarot-Karten und Bedeutungen |
| `src/main/resources/data/images_assertions.json` | Zuordnung Karte -> Bilddatei |
| `src/main/resources/data/spreads.json` | Legemuster inkl. Positionen |

Hinweis zu Bildern:

- Die API liefert relative Bildpfade wie `/images/00_Fool.jpg`.
- Die Bilddateien sind nicht im Repository enthalten und müssen vor dem lokalen Start bzw. Docker-Build unter `static/card_images/720px/` bereitgestellt werden. Eine Anleitung steht im [Schnellstart](../README.md#vom-klonen-zur-laufenden-anwendung).
- Auslieferung erfolgt ueber die Resource-Handler in `WebConfig`.

---

## Architektur (kurz)

- `controller/`: REST-Endpunkte
- `service/`: Fachlogik
- `repository/`: Zugriff auf geladene In-Memory-Daten
- `util/JsonDataLoader`: Laden der JSON-Dateien beim Start
- `model/`: Domainmodelle (`Card`, `Spread`, `SpreadPosition`)
- `api/`: DTOs fuer API-Antworten
- `config/`: CORS, statische Ressourcen, OpenAPI

---

## Konfiguration

Wichtige Stellen:

- `src/main/resources/application.properties`
  - `server.port=8080`
  - Swagger/OpenAPI-Pfade
  - statische Ressourcen
- `src/main/java/com/tarotapp/config/WebConfig.java`
  - CORS fuer `/api/**`
  - Bildauslieferung unter `/images/**`
- `src/main/java/com/tarotapp/config/OpenApiConfig.java`
  - OpenAPI-Metadaten

---

## CI

Workflow fuer Backend-Tests:

- `.github/workflows/backend-tests.yml`

Zusatzcheck bei PR von `dev` nach `main`:

- `.github/workflows/pr-release-check.yml`

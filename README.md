# ClubNesh

Vereinssoftware für Mitglieder, Trainingsgruppen, Anwesenheit, Beiträge, QR-Rechnungen und Zahlungsabgleich.
Alle Vereine laufen auf einer gemeinsamen Instanz; PostgreSQL Row-Level Security trennt ihre Daten.

## Layout

| Ordner | Inhalt |
| --- | --- |
| `backend/` | Java 25, Spring Boot 4.1 (Spring JDBC, Flyway, Security, Mail), Maven Wrapper. Package `ch.clubnesh`. |
| `app/` | Flutter-App (zuerst Web, danach Android/iOS), Texte in `lib/l10n/` mit Deutsch als Vorlage. |
| `deploy/` | Docker Compose für die lokale Entwicklung (`docker-compose.dev.yml`) und den Betrieb. |
| `docs/` | Betriebs- und Entwicklungsdokumentation. |
| `openspec/` | Spezifikationen und Changes (OpenSpec). |

## Voraussetzungen

- JDK 25 (`JAVA_HOME` muss darauf zeigen, z. B. `export JAVA_HOME=$(/usr/libexec/java_home -v 25)` oder unter
  Homebrew `export JAVA_HOME=/opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home`)
- Docker mit Compose (für die Entwicklungsdatenbank und Testcontainers; mit Colima getestet)
- Flutter (stable, 3.47)

## Lokale Entwicklung

Datenbank (PostgreSQL 17 auf Port **5433**, mit `pg_trgm` und den Rollen `clubnesh_owner`, `clubnesh_app`,
`clubnesh_platform`) und Mailpit starten:

```sh
docker-compose -f deploy/docker-compose.dev.yml up -d
```

Mailpit zeigt alle versendeten E-Mails unter <http://localhost:8025> (SMTP auf `localhost:1025`).

Backend starten (Port 8082):

```sh
cd backend
./mvnw spring-boot:run
```

Oder ohne lokale Datenbank, mit einer Testcontainers-Datenbank: `TestBackendApplication` aus der IDE starten.

App im Browser starten:

```sh
cd app
flutter pub get
flutter run -d chrome --dart-define=API_BASE_URL=http://localhost:8082
```

## Umgebungsvariablen

Alle Einstellungen des Backends haben das Präfix `CLUBNESH_`. Die Standardwerte passen zur lokalen Entwicklung.

| Variable | Standard | Bedeutung |
| --- | --- | --- |
| `CLUBNESH_DB_URL` | `jdbc:postgresql://localhost:5433/clubnesh` | JDBC-URL der Datenbank |
| `CLUBNESH_DB_USER` / `CLUBNESH_DB_PASSWORD` | `clubnesh_owner` | Rolle für die Flyway-Migrationen |
| `CLUBNESH_PORT` | `8082` | HTTP-Port des Backends |
| `CLUBNESH_API_DOCS` | `true` | OpenAPI-Beschreibung unter `/v3/api-docs` |

Weitere Variablen (Laufzeit- und Plattformrolle, SMTP `CLUBNESH_SMTP_*`, Domain) kommen mit den jeweiligen Tasks dazu
und werden hier ergänzt.

## Tests

```sh
cd backend
./mvnw verify            # Unit- und Integrationstests (Testcontainers, Docker nötig)

cd app
flutter analyze
flutter test
```

Die CI (`.github/workflows/ci.yml`) führt zusätzlich einen Lint mit `-Xlint:all` aus, bei dem Warnungen als Fehler
gelten, und baut die Web-App.

Synthetische Testdateien (Clubdesk-Export, camt.054, Bank-, RaiseNow- und PayPal-CSV) für manuelle Tests in der App
erzeugt `ch.clubnesh.fixtures.FixtureFiles` (Klasse in den Backend-Tests starten; schreibt nach `target/fixtures`).

## Echte Daten: `openspec/inputDocs/`

Der Ordner `openspec/inputDocs/` enthält echte Personen- und Bankdaten des Pilotvereins (Mitgliederexport,
Kontoauszüge, Rechnung). Er ist in `.gitignore` eingetragen und darf **nie** committet oder als Test-Fixture verwendet
werden. Die Dateien dienen nur der Analyse von Struktur und Anzahlen; Tests verwenden ausschliesslich synthetische Daten
mit derselben Struktur (`backend/src/test/java/ch/clubnesh/fixtures`).

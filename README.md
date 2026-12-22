# ClubNesh

Vereinssoftware für Mitglieder, Trainingsgruppen, Anwesenheit, Beiträge, QR-Rechnungen und Zahlungsabgleich.
Alle Vereine laufen auf einer gemeinsamen Instanz; PostgreSQL Row-Level Security trennt ihre Daten.

## Layout

| Ordner | Inhalt |
| --- | --- |
| `backend/` | Java 25, Spring Boot 4.1 (Spring JDBC, Flyway, Security, Mail), Maven Wrapper. Package `ch.clubnesh`. |
| `app-expo/` | App mit React Native und Expo (TypeScript, Expo Router; zuerst Web, danach Android/iOS). Texte in `src/i18n/locales/` mit Deutsch (`de.json`) als Vorlage. |
| `app/` | Früheres Flutter-Grundgerüst; bleibt liegen, wird aber nicht weiterentwickelt und nicht in der CI geprüft. |
| `deploy/` | Docker Compose für die lokale Entwicklung (`docker-compose.dev.yml`) und den Betrieb (`docker-compose.yml`, siehe [`docs/operations.md`](docs/operations.md)). |
| `docs/` | Betriebs- und Entwicklungsdokumentation. |
| `openspec/` | Spezifikationen und Changes (OpenSpec). |

## Voraussetzungen

- JDK 25 (`JAVA_HOME` muss darauf zeigen, z. B. `export JAVA_HOME=$(/usr/libexec/java_home -v 25)` oder unter
  Homebrew `export JAVA_HOME=/opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home`)
- Docker mit Compose (für die Entwicklungsdatenbank und Testcontainers; mit Colima getestet)
- Node.js 24 mit npm (für `app-expo/`)

## Lokale Entwicklung

Datenbank (PostgreSQL 17 auf Port **5433**, mit `pg_trgm` und den Rollen `clubnesh_owner`, `clubnesh_app`,
`clubnesh_platform`) und Mailpit starten:

```sh
docker-compose -f deploy/docker-compose.dev.yml up -d
```

Mailpit zeigt alle versendeten E-Mails unter <http://localhost:8025> (SMTP auf `localhost:1025`).

Backend starten (Port 8090):

```sh
cd backend
./mvnw spring-boot:run
```

Für eine andere lokale Portwahl, z. B. bei mehreren parallelen Instanzen:

```sh
cd backend
CLUBNESH_PORT=8091 ./mvnw spring-boot:run
```

Oder ohne lokale Datenbank, mit einer Testcontainers-Datenbank: `TestBackendApplication` aus der IDE starten.

App im Browser starten (Port 5180, wie in `CLUBNESH_APP_URL` und der CORS-Einstellung des Backends):

```sh
cd app-expo
npm install
npm run web
```

Die Adresse des Backends kommt aus `EXPO_PUBLIC_API_BASE_URL` (Standard `http://localhost:8090`). Läuft das Backend auf
einem anderen Port, muss die Expo-App dieselbe Adresse verwenden, z. B.:

```sh
cd app-expo
EXPO_PUBLIC_API_BASE_URL=http://localhost:8091 npm run web
```

Android und iOS starten mit `npm run android` bzw. `npm run ios` (Expo Go oder Emulator). Pakete immer mit
`npx expo install <paket>` hinzufügen, damit die Versionen zum Expo SDK passen.

## Umgebungsvariablen

Alle Einstellungen des Backends haben das Präfix `CLUBNESH_`. Die Standardwerte passen zur lokalen Entwicklung.

| Variable | Standard | Bedeutung |
| --- | --- | --- |
| `CLUBNESH_DB_URL` | `jdbc:postgresql://localhost:5433/clubnesh` | JDBC-URL der Datenbank |
| `CLUBNESH_DB_OWNER_USER` / `CLUBNESH_DB_OWNER_PASSWORD` | `clubnesh_owner` | Rolle für die Flyway-Migrationen (Eigentümer der Tabellen) |
| `CLUBNESH_DB_APP_USER` / `CLUBNESH_DB_APP_PASSWORD` | `clubnesh_app` | Laufzeitrolle, durch Row-Level Security auf einen Verein beschränkt |
| `CLUBNESH_DB_PLATFORM_USER` / `CLUBNESH_DB_PLATFORM_PASSWORD` | `clubnesh_platform` | Rolle für Plattformaufgaben (Login, Vereine anlegen und löschen, Mailversand) |
| `CLUBNESH_PORT` | `8090` | HTTP-Port des Backends |
| `CLUBNESH_API_DOCS` | `true` | OpenAPI-Beschreibung unter `/v3/api-docs` |
| `CLUBNESH_APP_URL` | `http://localhost:5180` | Adresse der App, für Links in E-Mails |
| `CLUBNESH_SMTP_HOST` / `CLUBNESH_SMTP_PORT` | `localhost` / `1025` | SMTP-Server (lokal Mailpit; im Betrieb 587 mit STARTTLS) |
| `CLUBNESH_SMTP_USER` / `CLUBNESH_SMTP_PASSWORD` | leer | SMTP-Anmeldung |
| `CLUBNESH_SMTP_STARTTLS` | `false` | STARTTLS verwenden |
| `CLUBNESH_SMTP_FROM` | `ClubNesh <noreply@clubnesh.ch>` | Absender der E-Mails |
| `CLUBNESH_MAIL_BATCH_SIZE` | `30` | E-Mails pro Versanddurchgang |
| `CLUBNESH_MAIL_DAILY_LIMIT` | `0` (unbegrenzt) | Tageskontingent des E-Mail-Anbieters für die ganze Instanz |
| `CLUBNESH_MAIL_MONTHLY_LIMIT` | `0` (unbegrenzt) | Monatskontingent des E-Mail-Anbieters |
| `CLUBNESH_MAIL_RATE_PER_SECOND` | `0` (unbegrenzt) | Höchstens so viele E-Mails pro Sekunde an den Anbieter |
| `CLUBNESH_MAIL_PRIORITY_RESERVE` | `0` | Teil des Tageskontingents, der für Einladungen, Passwort-Resets und Datenexport-Links reserviert bleibt |
| `CLUBNESH_EVENT_RETENTION_DAYS` | `90` | Tage nach dem Ende eines Anlasses, bis Namen und Kontaktdaten der Helfer gelöscht werden (siehe `docs/events.md`) |

Die Passwörter in den Standardwerten gelten nur für die lokale Entwicklungsdatenbank.

### Versandkontingent (Resend-Gratiskonto)

E-Mails über dem Kontingent bleiben in der Warteschlange und gehen automatisch am nächsten Tag (bzw. Monat) raus, ohne einen der drei Versuche zu verbrauchen. Tag und Monat beginnen um Mitternacht UTC (`clubnesh.mail.quota-zone`). Eine E-Mail, die nach 7 Tagen noch nicht versendet ist, gilt als fehlgeschlagen. Vor dem Versand eines Rechnungslaufs oder von Mahnungen zeigt die App, wie viele E-Mails heute rausgehen und wann die letzte voraussichtlich versendet wird.

Werte für das Gratiskonto von Resend (vor dem Go-live auf <https://resend.com/pricing> prüfen) und Resend-SMTP:

```sh
CLUBNESH_SMTP_HOST=smtp.resend.com CLUBNESH_SMTP_PORT=587 CLUBNESH_SMTP_STARTTLS=true
CLUBNESH_SMTP_USER=resend CLUBNESH_SMTP_PASSWORD=<API-Key>
CLUBNESH_MAIL_DAILY_LIMIT=100 CLUBNESH_MAIL_MONTHLY_LIMIT=3000
CLUBNESH_MAIL_RATE_PER_SECOND=2 CLUBNESH_MAIL_PRIORITY_RESERVE=10
```

Für ein höheres Kontingent (bezahlter Plan oder anderer Anbieter) genügt es, die Werte anzupassen oder auf `0` zu setzen und das Backend neu zu starten. Das Resend-Konto sollte nur für ClubNesh verwendet werden, sonst stimmt die eigene Zählung nicht.

## Tests

```sh
cd backend
./mvnw verify            # Unit- und Integrationstests (Testcontainers, Docker nötig)

cd app-expo
npm run lint             # ESLint (eslint-config-expo), Warnungen gelten als Fehler
npm run typecheck        # TypeScript
npm test                 # Jest (jest-expo) mit React Native Testing Library
npm run build:web        # statischer Web-Build nach dist/
```

Die CI (`.github/workflows/ci.yml`) führt zusätzlich im Backend einen Lint mit `-Xlint:all` aus, bei dem Warnungen als
Fehler gelten, und baut die Web-App.

Synthetische Testdateien (Clubdesk-Mitglieder- und -Rechnungsexport, camt.054, Bank-, RaiseNow- und PayPal-CSV) für
manuelle Tests in der App erzeugt `ch.clubnesh.fixtures.FixtureFiles` (Klasse in den Backend-Tests starten; schreibt
nach `target/fixtures`).

## Wechsel von Clubdesk

Ein Verein, der von Clubdesk wechselt, übernimmt zuerst die Mitglieder und danach die offenen Rechnungen. Die
Reihenfolge ist: Mitgliederimport → letzter Zahlungsabgleich in Clubdesk → Rechnungsexport in Clubdesk (CSV, alle
Spalten, mindestens die offenen Rechnungen) → Import unter **Finanzen → Rechnungen → «Aus Clubdesk importieren»** mit
Vergleich von Anzahl und Summe offen → Kontoauszüge nur noch in ClubNesh. Die Schritt-für-Schritt-Anleitung steht in
[`docs/clubdesk-wechsel.md`](docs/clubdesk-wechsel.md).

## Echte Daten: `openspec/inputDocs/`

Der Ordner `openspec/inputDocs/` enthält echte Personen- und Bankdaten des Pilotvereins (Mitgliederexport,
Kontoauszüge, Rechnung). Er ist in `.gitignore` eingetragen und darf **nie** committet oder als Test-Fixture verwendet
werden. Die Dateien dienen nur der Analyse von Struktur und Anzahlen; Tests verwenden ausschliesslich synthetische Daten
mit derselben Struktur (`backend/src/test/java/ch/clubnesh/fixtures`).

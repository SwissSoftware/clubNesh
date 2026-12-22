# Betrieb

Diese Anleitung beschreibt, wie ClubNesh auf einem Server läuft (Tasks 10.1 und 10.2 des Changes
`add-club-core-attendance-billing`, Design-Entscheidung 15). Alle Vereine laufen auf **einer** Instanz unter
`app.clubnesh.ch`; PostgreSQL Row-Level Security trennt ihre Daten (Design-Entscheidung 2).

## Aufbau

`deploy/docker-compose.yml` startet vier Container:

| Dienst | Aufgabe |
| --- | --- |
| `web` | Caddy: HTTPS mit Let's Encrypt, liefert die Web-App (`app-expo/`) aus, leitet `/api/*` an das Backend weiter und leitet `clubnesh.ch` und `www.clubnesh.ch` mit 301 weiter. Einziger Dienst mit offenen Ports (80, 443). |
| `backend` | Spring Boot (`backend/`), Port 8090 nur im Docker-Netz. Speicherlimit 1 GB. |
| `postgres` | PostgreSQL 17. Legt beim ersten Start die Rollen `clubnesh_owner`, `clubnesh_app` und `clubnesh_platform` an (`deploy/initdb/01-roles.sh`). |
| `backup` | Tägliches `pg_dump` nach `deploy/backups/` und Kopie auf einen Schweizer S3-Speicher. |

Die Logos der Vereine liegen in der Datenbank. Ausserhalb der Datenbank gibt es nur die Datenexporte, die auf den
Download warten (Volume `exports`). Sie müssen nicht gesichert werden.

## Installation

Voraussetzungen: ein Linux-Server mit Docker und Compose (mindestens 2 GB RAM), Ports 80 und 443 von aussen erreichbar,
DNS wie im nächsten Abschnitt.

```sh
git clone https://github.com/SwissSoftware/clubNesh.git
cd clubNesh/deploy
cp .env.example .env
```

In `deploy/.env` ausfüllen:

- `CLUBNESH_ACME_EMAIL`: Adresse für Hinweise von Let's Encrypt.
- `CLUBNESH_PG_ADMIN_PASSWORD`, `CLUBNESH_DB_OWNER_PASSWORD`, `CLUBNESH_DB_APP_PASSWORD`, `CLUBNESH_DB_PLATFORM_PASSWORD`:
  vier verschiedene, lange Zufallswerte, z. B. mit `openssl rand -hex 24`.
- `CLUBNESH_SMTP_*`: siehe Abschnitt [E-Mail](#e-mail).
- `CLUBNESH_BACKUP_*`: siehe Abschnitt [Backup](#backup).

`.env` enthält Geheimnisse und ist in `deploy/.gitignore` eingetragen. Danach starten:

```sh
docker compose up -d --build
docker compose ps          # backend "healthy", web "Up"
docker compose logs -f web # Caddy holt die Zertifikate
```

Die Rollen werden nur beim **ersten** Start auf einem leeren Volume mit den Passwörtern aus `.env` angelegt. Wer ein
Passwort später ändert, muss es auch in der Datenbank ändern, z. B.:

```sh
docker compose exec postgres psql -U postgres -d clubnesh -c "ALTER ROLE clubnesh_app PASSWORD '<neu>'"
docker compose up -d backend
```

### Aktualisieren

```sh
git pull
docker compose up -d --build
```

Das Backend führt neue Flyway-Migrationen beim Start aus. Vorher ein Backup erstellen
(`docker compose exec backup /scripts/backup.sh`).

### Lokal testen

Der ganze Aufbau lässt sich lokal prüfen, ohne Let's Encrypt. In einer zweiten Env-Datei `CLUBNESH_CADDY_GLOBAL=local_certs`,
`CLUBNESH_HTTP_PORT=8080`, `CLUBNESH_HTTPS_PORT=8443` und Testpasswörter setzen, dann:

```sh
docker compose -p clubnesh-test --env-file test.env up -d --build
docker cp clubnesh-test-web-1:/data/caddy/pki/authorities/local/root.crt caddy-root.crt
curl --cacert caddy-root.crt --resolve app.clubnesh.ch:8443:127.0.0.1 https://app.clubnesh.ch:8443/api/me   # 401
curl --cacert caddy-root.crt --resolve clubnesh.ch:8443:127.0.0.1 -I https://clubnesh.ch:8443/               # 301
docker compose -p clubnesh-test down -v
```

## DNS bei Infomaniak

Beide Domains liegen bei Infomaniak (Manager → Domains → DNS-Zone).

**clubnesh.ch** (App, Weiterleitung und E-Mail):

| Name | Typ | Wert |
| --- | --- | --- |
| `app` | A (und AAAA, falls vorhanden) | IP des Servers |
| `@` | A (und AAAA) | IP des Servers (Caddy antwortet mit 301) |
| `www` | CNAME | `clubnesh.ch.` |
| SPF, DKIM, DMARC | TXT/CNAME | siehe [E-Mail](#e-mail) |

Ein CAA-Eintrag ist nicht nötig. Falls einer existiert, muss er `letsencrypt.org` erlauben.

**clubnesh.com** (öffentliche Produktseite): Die Seite `https://www.clubnesh.com/` läuft auf dem Webhosting von
Infomaniak, nicht auf diesem Server. `www` und `@` zeigen auf das Webhosting (Infomaniak richtet die Einträge beim
Verknüpfen der Domain mit dem Hosting selbst ein); `clubnesh.com` leitet dort auf `www.clubnesh.com` weiter.

Solange die Produktseite fehlt, leitet Caddy `clubnesh.ch` und `www.clubnesh.ch` auf die App weiter
(`CLUBNESH_WEBSITE=https://app.clubnesh.ch`). Sobald sie online ist:

```sh
# deploy/.env
CLUBNESH_WEBSITE=https://www.clubnesh.com/
docker compose up -d web
```

## E-Mail

ClubNesh versendet Einladungen, Passwort-Resets, Rechnungen, Erinnerungen und Helfer-Mails über SMTP mit dem Absender
`CLUBNESH_SMTP_FROM` (Standard `noreply@clubnesh.ch`). Damit die Mails nicht im Spam landen, braucht `clubnesh.ch`
diese DNS-Einträge (Werte gibt der Mail-Anbieter vor, z. B. Resend unter *Domains*):

- **SPF**: TXT auf `@` (bzw. auf der Absender-Subdomain des Anbieters), z. B. `v=spf1 include:<anbieter> ~all`. Es darf
  nur **einen** SPF-Eintrag pro Name geben; mehrere Anbieter werden im selben Eintrag aufgeführt.
- **DKIM**: der TXT- oder CNAME-Eintrag des Anbieters, z. B. `resend._domainkey`.
- **DMARC**: TXT auf `_dmarc`, zu Beginn `v=DMARC1; p=none; rua=mailto:<eigene Adresse>`. Nach einigen Wochen ohne
  Fehler in den Berichten auf `p=quarantine` erhöhen.

Danach in `deploy/.env` den SMTP-Zugang eintragen (Werte für Resend und das Gratis-Kontingent stehen im README,
Abschnitt «Versandkontingent») und `docker compose up -d backend` ausführen. Prüfen: Eine Passwort-Reset-Mail an eine
Gmail-Adresse kommt an, und unter «Original anzeigen» stehen SPF, DKIM und DMARC auf `PASS`.

## Erster Verein

1. **Plattformbetreiber anlegen** (einmalig). Das Konto bekommt erst über «Passwort vergessen» ein Passwort:

   ```sh
   docker compose exec postgres psql -U postgres -d clubnesh -c \
     "INSERT INTO app_user (email, display_name, platform_operator) VALUES ('<deine-adresse>', '<Name>', true)"
   ```

   Dann `https://app.clubnesh.ch` öffnen, **Passwort vergessen** wählen, die Adresse eingeben und über den Link in der
   E-Mail ein Passwort setzen. (Kommt keine E-Mail, zuerst den Abschnitt [E-Mail](#e-mail) prüfen:
   `docker compose logs backend | grep -i mail`.)

2. **Verein anlegen**: Nach dem Login erscheint auf der Vereinswahl der Bereich **Plattformbetrieb**. Unter
   **Neuer Verein** Name, Kürzel (z. B. `tvmuster`) und die E-Mail des ersten Vereinsadmins eingeben. Diese Person
   erhält eine Einladung. Mit der eigenen Adresse wird man selbst Admin des Vereins.

3. **Konten erfassen**: Der Vereinsadmin erfasst unter **Verein → Zahlungskonten** das Konto für die Rechnungen
   (QR-IBAN und Referenz-Präfix der Bank oder normale IBAN, Kontoinhaber mit Adresse) und legt es als Standard fest.
   Unter **Verein** prüft er Name, Adresse und Logo, die auf den Rechnungen erscheinen, sowie die nächste
   Rechnungsnummer.

4. Danach Mitglieder importieren; beim Wechsel von Clubdesk nach [`clubdesk-wechsel.md`](clubdesk-wechsel.md).

## Backup

Der Dienst `backup` erstellt jeden Tag um `CLUBNESH_BACKUP_TIME` (Standard 03:30 Uhr Schweizer Zeit) eine Datei
`deploy/backups/clubnesh-<JJJJ-MM-TT_HHMM>.dump` (`pg_dump`, Custom-Format) und löscht Dateien, die älter als
`CLUBNESH_BACKUP_KEEP_DAYS` (Standard 14) Tage sind.

**Kopie auf S3**: Ist `CLUBNESH_BACKUP_REMOTE` gesetzt, kopiert der Dienst jede Datei mit rclone auf einen
S3-kompatiblen Speicher in der Schweiz (z. B. Infomaniak Object Storage oder Swiss Backup) und löscht dort ebenfalls
alte Dateien. Beispiel für Infomaniak Object Storage:

```sh
CLUBNESH_BACKUP_REMOTE=backup:clubnesh-backup/prod
CLUBNESH_BACKUP_S3_PROVIDER=Other
CLUBNESH_BACKUP_S3_ENDPOINT=<S3-Endpunkt aus der Infomaniak-Konsole>
CLUBNESH_BACKUP_S3_REGION=<Region aus der Infomaniak-Konsole>
CLUBNESH_BACKUP_S3_ACCESS_KEY=<Access Key>
CLUBNESH_BACKUP_S3_SECRET_KEY=<Secret Key>
```

Endpunkt und Region stehen in der Infomaniak-Konsole beim Object Storage. Der Bucket muss bereits existieren. Ist
`CLUBNESH_BACKUP_REMOTE` leer, schreibt der Dienst beim Start eine Warnung ins Log, und die Backups liegen nur auf dem
Server.

Sofort ein Backup erstellen und das Log prüfen:

```sh
docker compose exec backup /scripts/backup.sh
docker compose logs backup     # "backup clubnesh-... written and copied to backup:..."; Fehler: "BACKUP FAILED"
```

## Wiederherstellung

`restore.sh` ersetzt die ganze Datenbank durch ein Backup. Es läuft in einer Transaktion: Bei einem Fehler bleibt die
Datenbank unverändert. Liegt die Datei nicht auf dem Server, holt das Skript sie vom S3-Speicher.

**Auf demselben Server** (z. B. nach einem Bedienfehler):

```sh
cd deploy
ls backups/                                               # Zeitstempel wählen, z. B. 2027-01-15_0330
docker compose stop backend
docker compose exec backup /scripts/restore.sh 2027-01-15_0330
docker compose start backend
```

**Auf einem neuen Server oder in eine leere Datenbank**:

1. Installation wie oben, mit **denselben** Passwörtern in `deploy/.env` wie auf dem alten Server (die Rollen werden
   aus `.env` angelegt, das Backup enthält nur Daten, Rechte und Eigentümer).
2. Nur Datenbank und Backup-Dienst starten, damit das Backend die leere Datenbank nicht zuerst migriert:

   ```sh
   docker compose up -d --build postgres backup
   ```

3. Backup zurückspielen; ohne Datei auf dem Server wird sie vom S3-Speicher geholt:

   ```sh
   docker compose exec backup /scripts/restore.sh 2027-01-15_0330
   ```

4. Alles starten und prüfen:

   ```sh
   docker compose up -d
   docker compose logs backend | grep -E "DbValidate|DbMigrate"   # "Successfully validated", "up to date"
   ```

   Danach mit einem bestehenden Konto anmelden und kontrollieren, dass die Vereine und die letzten Daten vorhanden sind.

Dieser Ablauf wurde lokal geprüft: Backup erstellt, alle Volumes gelöscht, Rollen neu angelegt, Backup in die leere
Datenbank zurückgespielt. Danach waren Login, `/api/me` und der angelegte Verein wieder da.

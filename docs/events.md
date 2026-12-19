# Anlässe und Helfereinsätze

Der Vereinsadmin plant Anlässe mit Schichten (Tab "Events" in der App). Helferinnen und Helfer tragen sich über einen
öffentlichen Link ohne Login ein und über ihren persönlichen Link wieder aus. Anforderungen und Entscheide stehen im
Change `openspec/changes/add-event-staffing/`. Der Code liegt in `backend/src/main/java/ch/clubnesh/event/`.

## Öffentliche Routen `/api/public/**`

`SecurityConfig` gibt nur `/api/public/**` ohne Login frei. Alle Routen arbeiten mit einem Token aus dem Link, nie mit
einer ID:

| Route | Zweck |
| --- | --- |
| `GET /api/public/events/{token}` | Anlass mit Schichten und Zahlen (eingetragen, benötigt, frei), ohne Namen oder Kontaktdaten |
| `GET /api/public/events/{token}/logo` | Logo des Vereins |
| `POST /api/public/events/{token}/signups` | Selbsteintrag in eine oder mehrere Schichten |
| `GET /api/public/signups/{token}` | Eigene Einträge (persönlicher Link aus der Bestätigungs-E-Mail) |
| `GET /api/public/signups/{token}/logo` | Logo des Vereins für die Seite des persönlichen Links |
| `DELETE /api/public/signups/{token}` | Aus allen noch offenen Schichten austragen |
| `DELETE /api/public/signups/{token}/shifts/{shiftId}` | Aus einer Schicht austragen |

In der App gehören dazu die Seiten `/e/<token>` (Anlass) und `/e/signup/<token>` (persönlicher Link). Sie liegen
ausserhalb der Gruppe `(app)` und brauchen keine Session.

**Auflösung des Vereins:** Die Tokens sind 128 Bit Zufall (Base64url, 22 Zeichen). Die Plattformtabelle
`public_event_link` ordnet den SHA-256-Hash eines Tokens dem Verein und dem Ziel (Anlass oder Person) zu. Eine Anfrage
liest sie über `PlatformDb` und arbeitet danach mit `TenantContext.callAs(club, …)` unter Row-Level Security.
`clubnesh_app` schreibt die Tabelle nur über die `SECURITY DEFINER`-Funktionen `set_public_event_link` und
`delete_public_event_link`, die nur den Verein der laufenden Transaktion annehmen. Entwürfe und unbekannte Tokens
ergeben dieselbe 404. Den Anlass-Token speichert `event.public_token` im Klartext, weil der Admin den Link immer wieder
kopiert. Der persönliche Token steht nur in der E-Mail, gespeichert ist nur sein Hash.

**Schutz:** Ein verstecktes Feld `website` (Honeypot) führt zu 202 ohne Eintrag. Pro Client-IP sind höchstens 10
Einträge in 10 Minuten möglich (im Speicher, danach 429). Die IP liest Tomcat wegen `server.forward-headers-strategy:
native` aus `X-Forwarded-For` des Proxys. Pro Absenden sind höchstens 10 Schichten möglich.

**Volle Schichten:** Ein Eintrag sperrt die gewählten Schichten nach ID sortiert (`FOR UPDATE`), zählt die Einträge und
speichert alles oder nichts (409 mit `fullShiftIds` bzw. `duplicateShiftIds`). Eintragen ist nur bei Status
"Veröffentlicht" und vor dem Anmeldeschluss möglich. Ohne Anmeldeschluss gilt der Beginn der Schicht. Austragen geht
bis zum selben Zeitpunkt, auch wenn der Admin den Anlass geschlossen hat.

## E-Mails

`EVENT_SIGNUP_CONFIRMATION` (Eintrag), `EVENT_SIGNUP_REMOVED` (Schicht gelöscht oder Eintrag vom Admin entfernt) und
`EVENT_CANCELLED` (Absage, eine pro Person) laufen mit Priorität 1 über die Outbox und zählen zum Mail-Kontingent.
Antwortadresse ist die Kontaktadresse des Vereins. Hat der Verein keine, fehlt die Antwortadresse, und der Satz
"Bei Fragen antworten Sie einfach auf diese E-Mail." entfällt (`mail.event.replyHint`). Die Texte stehen in
`backend/src/main/resources/i18n/messages.properties` (`mail.event.*`).

## Löschlauf

`EventRetentionJob` läuft täglich um 03:00 Uhr (Europe/Zurich) für jeden Verein. Bei Anlässen, deren Ende länger als
`CLUBNESH_EVENT_RETENTION_DAYS` (Standard 90) zurückliegt, setzt er Vorname, Nachname, E-Mail, Telefon und Bemerkung
der Einträge auf NULL, löscht die Personen samt ihren persönlichen Links und setzt `event.purged_at`. Die Zeilen in
`event_signup` bleiben, deshalb stimmt die Besetzung pro Schicht weiterhin. Der Link des Anlasses bleibt gültig.

Mit dem Verein werden Anlässe, Schichten, Einträge und Links über `ON DELETE CASCADE` gelöscht. Der Datenexport enthält
die Tabellen `event*` sowie lesbar `events.csv`, `event_shifts.csv` und `event_signups.csv` (nur noch nicht gelöschte
Einträge).

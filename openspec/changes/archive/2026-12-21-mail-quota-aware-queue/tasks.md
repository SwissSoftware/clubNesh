# Tasks

## 1. Datenmodell und Konfiguration

- [x] 1.1 Migration `V16__mail_outbox_priority.sql`: Spalte `priority smallint NOT NULL DEFAULT 1`, bestehende `INVITATION`/`PASSWORD_RESET`/`DATA_EXPORT`-Zeilen auf 0, Index `mail_outbox_pending` neu auf `(priority, created_at) WHERE status = 'PENDING'`, Teilindex auf `sent_at WHERE status = 'SENT'`; prüfen, dass `./mvnw test` (inkl. RLS-Katalogtest) grün bleibt
- [x] 1.2 `application.yml`: `clubnesh.mail.daily-limit`, `monthly-limit`, `rate-per-second`, `priority-reserve` (Vorgabe 0, Variablen `CLUBNESH_MAIL_*`), `quota-zone` (UTC), `max-age` (7d); prüfen, dass das Backend ohne gesetzte Variablen startet
- [x] 1.3 README: Variablen in die Tabelle aufnehmen, Abschnitt "Resend-Gratiskonto" mit den Werten 100/3000/2/10 und dem Hinweis, dass ein bezahlter Plan nur neue Werte braucht; prüfen, dass die Variablennamen mit `application.yml` übereinstimmen

## 2. Kontingent und Priorität in der Outbox

- [x] 2.1 `MailOutbox.insert` setzt `priority` je nach `kind` (0 für Einladung, Reset, Datenexport); Test: eingereihte Mails haben die erwartete Priorität
- [x] 2.2 Klasse `MailQuota` mit Zählung des Verbrauchs im Tages- und Monatsfenster (`quota-zone`, injizierte `Clock`) und Restkontingent mit bzw. ohne Reserve; Unit-Tests für Tageswechsel, Monatswechsel und "kein Limit"
- [x] 2.3 `sendPending` holt nach `ORDER BY priority, created_at` höchstens so viele Mails, wie das Restkontingent erlaubt (Priorität 1 ohne Reserve); Integrationstest: 150 Rechnungs-Mails bei Limit 100/Reserve 10 → 90 versendet, 60 PENDING mit `attempts = 0`, nach Vorstellen der Uhr um einen Tag die restlichen 60 versendet (Scenario "Rechnungslauf über dem Tageskontingent")
- [x] 2.4 Monatslimit berücksichtigen; Test zum Scenario "Monatskontingent erreicht"
- [x] 2.5 Test zum Scenario "Passwort-Reset während eines grossen Laufs": Reset geht trotz 90 verbrauchter Rechnungs-Mails sofort raus
- [x] 2.6 Höchstrate: Pause zwischen Sends über austauschbare Sleep-Funktion; Test mit Fake-Sleep prüft Abstände bei `rate-per-second = 2`
- [x] 2.7 Test zum Scenario "Kein Kontingent konfiguriert": bestehende Mail-, Rechnungs- und Mahnungstests laufen unverändert grün

## 3. Fehlerklassen und Höchstalter

- [x] 3.1 `RecordingMailSender` erweitern: Fehler mit wählbarem SMTP-Code und Text simulieren (z. B. `failNext(count, 451, "rate limit")`), Verbindungsfehler simulieren
- [x] 3.2 Fehlerklassifizierung (Limit, vorübergehend, dauerhaft) gemäss design.md Entscheidung 3 mit SMTP-Code aus der Ursachenkette; Unit-Tests für 421/450/451/452, 550 mit "quota", 550 "mailbox unavailable", Verbindungs-Timeout
- [x] 3.3 Limit-Fehler: kein Versuch verbraucht, `blockedUntil` im Speicher (nächstes Tagesfenster bzw. 1 Minute); Integrationstest zum Scenario "Anbieter meldet Tageslimit"
- [x] 3.4 Vorübergehende Fehler: kein Versuch verbraucht, `next_attempt_at` + 5 Min; Test zum Scenario "Vorübergehender Fehler"
- [x] 3.5 Dauerhafte Fehler wie bisher (3 Versuche, dann FAILED und Listener); bestehender Test "Unzustellbare E-Mail" bleibt grün
- [x] 3.6 Höchstalter: Mails älter als `max-age` werden FAILED mit verständlicher Meldung und an die Listener gemeldet; Test zum Scenario "Zu lange in der Warteschlange" prüft `EMAIL_FAILED` auf der Rechnung

## 4. Prognose im Backend

- [x] 4.1 `MailQuota.forecast(count)` (heute möglich, letzter Versandtag) unter Berücksichtigung bereits wartender Mails mit Priorität 1 und des Monatslimits; Unit-Tests für "reicht", "reicht nicht" und "kein Limit"
- [x] 4.2 Endpunkt `GET /api/mail/forecast?count=` für Kassier und Vereinsadmin, liefert nur `{ limited, today, lastDay }`; Test für Berechtigung (Trainer bekommt 403) und Antwort; `docs/api/openapi.json` neu erzeugen
- [x] 4.3 `expectedSendDate` für Rechnungen und Mahnungen mit `EMAIL_QUEUED`, wenn der Versand erst an einem späteren Tag erwartet wird; Test: nach dem 150er-Lauf haben 60 Rechnungen das Datum von morgen, die übrigen keines

## 5. App

- [x] 5.1 `billing/api.ts` und `payments/api.ts`: Forecast-Aufruf und Feld `expectedSendDate`; Typecheck (`npx tsc --noEmit`) grün
- [x] 5.2 `RunDetail.tsx`: Bestätigungsdialog "Freigeben und versenden" zeigt bei `limited` den Hinweis "heute X, Rest voraussichtlich bis <Datum>" (Anzahl aus neuem Feld `draftEmails` des Laufs); Jest-Tests in `__tests__/billing/runDetail.test.tsx` (Scenarios "Hinweis im Bestätigungsdialog" und "Kontingent reicht")
- [x] 5.3 Mahnversand: gleicher Hinweis im Bestätigungsdialog von `OpenItemsScreen.tsx` (dort wird versendet; Anzahl = ausgewählte Rechnungen als Obergrenze), `RemindersScreen.tsx` zeigt "voraussichtlich am"; Jest-Test in `__tests__/payments/openItems.test.tsx`
- [x] 5.4 `InvoiceDetail.tsx` und `InvoiceList.tsx`: bei `EMAIL_QUEUED` mit `expectedSendDate` "voraussichtlich am <Datum>" anzeigen; Übersetzungen in `app-expo/src/i18n/locales` ergänzen; Jest-Tests grün (Scenario "Rechnung wartet auf morgen")

## 6. Gesamtprüfung

- [x] 6.1 Ende-zu-Ende lokal mit Mailpit und `CLUBNESH_MAIL_DAILY_LIMIT=5`: Lauf mit 8 E-Mail-Rechnungen freigeben, prüfen, dass 5 in Mailpit ankommen, 3 auf "in Warteschlange, voraussichtlich morgen" stehen und keine auf "Versand fehlgeschlagen"
- [x] 6.2 `./mvnw verify` im Backend und `npm test` in `app-expo` grün

## Workflow follow-up

- Vor dem Go-live die aktuellen Limits des Resend-Plans prüfen und die Produktionsvariablen setzen.
- Change nach Review archivieren (nach `add-club-core-attendance-billing`, damit `membership-billing` als Hauptspec existiert).

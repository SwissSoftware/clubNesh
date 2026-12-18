# Proposal

## Why

ClubNesh versendet E-Mails über Resend. Das Gratiskonto erlaubt 100 E-Mails pro Tag (3000 pro Monat) und wenige Anfragen pro Sekunde. Ein Rechnungslauf mit 150 E-Mails überschreitet das Tageskontingent. Die Outbox (`MailOutbox`) kennt kein Kontingent: Sie schickt bis zu 30 Mails alle 10 Sekunden, wertet die Ablehnung des Anbieters als normalen Fehler und markiert eine Mail nach 3 Versuchen innerhalb von rund 15 Minuten endgültig als fehlgeschlagen. Ab der 101. Mail landen die Rechnungen also auf "Versand fehlgeschlagen", und der Kassier muss sie am nächsten Tag einzeln neu versenden. Ausserdem blockiert ein voller Tag auch Einladungen und Passwort-Resets.

## What Changes

- Die Outbox kennt ein konfigurierbares Tages- und Monatskontingent sowie eine Höchstrate pro Sekunde. Ist das Kontingent aufgebraucht, bleiben Mails in der Warteschlange und gehen automatisch im nächsten Zeitfenster raus, ohne dass ein Versuch verbraucht wird.
- Meldet der Anbieter ein Kontingent- oder Ratenlimit oder einen vorübergehenden Fehler (SMTP 4xx), wird die Mail zurückgestellt statt als Fehlversuch gezählt. Nur dauerhafte Fehler (z. B. unbekannte Adresse) zählen weiter gegen die 3 Versuche. Eine Mail, die 7 Tage lang nicht versendet werden konnte, gilt als fehlgeschlagen.
- Einladungen, Passwort-Resets und Datenexport-Links haben Vorrang vor Rechnungen und Mahnungen. Ein kleiner Teil des Tageskontingents bleibt für sie reserviert.
- Vor "Freigeben und versenden" (Rechnungslauf) und vor dem Mahnversand zeigt die App, wie viele E-Mails heute noch rausgehen und wie viele erst an folgenden Tagen. Rechnungen, die auf den nächsten Tag warten, stehen weiter auf "E-Mail in Warteschlange" und zeigen den voraussichtlichen Versandtag.
- Ein höheres Kontingent (bezahlter Resend-Plan oder anderer Anbieter) ist reine Konfiguration: Kontingent ändern oder ausschalten, ohne Codeänderung. Das README beschreibt die Variablen und die Werte für das Resend-Gratiskonto.

**Nicht Teil dieses Changes:** Wechsel auf die HTTP-API von Resend (Versand bleibt SMTP), Auswertung von Bounce-Webhooks, Kontingent pro Verein, automatisches Hochstufen des Resend-Plans.

## Capabilities

### New Capabilities
- `mail-delivery`: Zustellung der ausgehenden E-Mails über die Outbox: Kontingent und Rate des Anbieters, Zurückstellen auf das nächste Zeitfenster, Wiederholungen bei Fehlern, Vorrang wichtiger Mails und die Anzeige, wann wartende Mails versendet werden.

### Modified Capabilities
- Keine. `membership-billing` (Requirement "Versandstatus") liegt noch nicht unter `openspec/specs/`, sondern im laufenden Change `add-club-core-attendance-billing`. Die Statuswerte bleiben unverändert (`EMAIL_QUEUED` deckt auch zurückgestellte Mails ab). Das Verhalten beim Warten wird deshalb in `mail-delivery` beschrieben.

## Impact

- Backend: `ch.clubnesh.mail.MailOutbox` (Auswahl, Rate, Fehlerklassen, Kontingent), neue Flyway-Migration für `mail_outbox` (Priorität, Zurückstellung), `application.yml` (`clubnesh.mail.*`), neuer Endpunkt für die Kontingentprognose, Rechnungs- und Mahn-Endpunkte liefern den voraussichtlichen Versandtag.
- App (`app-expo/src/features/billing`, Mahnungen): Hinweis im Bestätigungsdialog, voraussichtlicher Versandtag bei wartenden Rechnungen, Übersetzungen.
- Tests: `RecordingMailSender` muss vorübergehende und Kontingentfehler simulieren können; neue Tests in `backend/src/test/java/ch/clubnesh/mail/`.
- Betrieb: neue Umgebungsvariablen `CLUBNESH_MAIL_DAILY_LIMIT`, `CLUBNESH_MAIL_MONTHLY_LIMIT`, `CLUBNESH_MAIL_RATE_PER_SECOND`, `CLUBNESH_MAIL_PRIORITY_RESERVE`. Ohne Werte verhält sich ClubNesh wie bisher ohne Kontingent (z. B. mit Mailpit).

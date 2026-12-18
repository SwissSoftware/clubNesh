# Design

## Context

Siehe proposal.md (Why). Ist-Zustand in `backend/src/main/java/ch/clubnesh/mail/MailOutbox.java`:

- `queue`/`queuePlatform` schreiben in `mail_outbox` (V3) mit `status` PENDING/SENT/FAILED, `attempts`, `next_attempt_at`.
- `sendPending` läuft alle 10 s (`clubnesh.mail.interval`), holt bis `batch-size` (30) fällige Mails nach `created_at` und sendet sie ohne Pause hintereinander.
- Jede Exception zählt als Versuch, Wartezeit 5 Min × Versuch, nach `MAX_ATTEMPTS = 3` FAILED und `MailStatusListener.mailFinished(..., false, error)`. Bei Rechnungen setzt `InvoiceService.deliveryFinished` dann `EMAIL_FAILED`, bei Mahnungen `ReminderService`.
- Mail-Arten: `INVITATION`, `PASSWORD_RESET`, `DATA_EXPORT`, `INVOICE`, `REMINDER`.
- Versand per SMTP über Spring Mail. Resend bietet SMTP (`smtp.resend.com`, Port 587/465). Ein Resend-Konto gilt für die ganze Instanz, also für alle Vereine zusammen.
- Tests nutzen `RecordingMailSender` (simuliert heute nur `550`-Fehler) und `IntegrationTest.deliverMails()`, das `sendPending` bis 0 aufruft.

## Goals / Non-Goals

**Goals:**
- Grosse Läufe gehen ohne Eingriff über mehrere Tage raus, keine Rechnung wird wegen des Kontingents als fehlgeschlagen markiert.
- Kontingent, Rate und Reserve sind reine Konfiguration; ohne Konfiguration bleibt das bisherige Verhalten (Entwicklung mit Mailpit).
- Ein höheres Kontingent braucht nur neue Werte in den Umgebungsvariablen.

**Non-Goals:**
- Kein Kontingent pro Verein, keine faire Verteilung zwischen Vereinen (bei der aktuellen Grösse unnötig, Reihenfolge nach Einreihung genügt).
- Keine Resend-HTTP-API, keine Abfrage des Restkontingents beim Anbieter, keine Bounce-Webhooks.
- Keine Mehr-Instanzen-Koordination: Es läuft ein Backend pro Installation (Entscheidung 15 im Core-Change).

## Decisions

### 1. Kontingent selbst zählen, aus `mail_outbox`
Verbrauch = Anzahl Zeilen mit `status = 'SENT'` und `sent_at` im aktuellen Tages- bzw. Monatsfenster. Vor jedem Lauf berechnet `sendPending` das Restkontingent und holt höchstens so viele Mails. Neue Konfiguration unter `clubnesh.mail`:
- `daily-limit` (`CLUBNESH_MAIL_DAILY_LIMIT`, Vorgabe 0 = unbegrenzt), `monthly-limit` (`CLUBNESH_MAIL_MONTHLY_LIMIT`, 0 = unbegrenzt)
- `rate-per-second` (`CLUBNESH_MAIL_RATE_PER_SECOND`, Vorgabe 0 = unbegrenzt)
- `priority-reserve` (`CLUBNESH_MAIL_PRIORITY_RESERVE`, Vorgabe 0)
- `quota-zone` (Vorgabe `UTC`): Zeitzone, in der Tag und Monat beginnen.
- `max-age` (Vorgabe `7d`)

Für das Resend-Gratiskonto dokumentiert das README: `DAILY_LIMIT=100`, `MONTHLY_LIMIT=3000`, `RATE_PER_SECOND=2`, `PRIORITY_RESERVE=10`. Die Werte von Resend vor dem Go-live auf der Preisseite prüfen.
- *Warum:* Die Daten liegen schon in der Outbox, ein Index auf `sent_at` genügt. Ein vorausschauendes Zählen vermeidet, dass der Anbieter überhaupt ablehnen muss, und erlaubt die Prognose (Entscheidung 6).
- *Alternative:* Nur auf Ablehnungen des Anbieters reagieren. Verworfen, weil dann keine Prognose möglich ist und die Fehlermeldungen von Resend per SMTP nicht vertraglich festgelegt sind. Die Reaktion auf Ablehnungen bleibt als zweite Absicherung (Entscheidung 3).

### 2. Zurückstellen ohne Schreibzugriff, Fenster als Zustand im Speicher
Ist das Kontingent erschöpft, holt `sendPending` einfach keine (bzw. nur vorrangige) Mails; die Zeilen bleiben PENDING mit unverändertem `next_attempt_at` und `attempts`. Meldet der Anbieter ein Limit (Entscheidung 3), merkt sich `MailOutbox` ein `blockedUntil` (Beginn des nächsten Tagesfensters) im Speicher; bis dahin wird nichts versendet. Nach einem Neustart greift wieder die eigene Zählung; schlimmstenfalls lehnt der Anbieter einmal erneut ab und die Sperre wird neu gesetzt.
- *Warum:* Kein Massen-Update von 60 Zeilen, keine verlorenen Versuche, kein zusätzlicher Zustand in der Datenbank.
- *Alternative:* `next_attempt_at` aller wartenden Mails auf morgen setzen. Verworfen: Viele Updates, und ein Kontingent-Wechsel (z. B. bezahlter Plan) würde erst am nächsten Tag wirken.

### 3. Fehlerklassen
Neue Klassifizierung der Exception in `MailOutbox`:
- **Limit:** SMTP-Code 421, 450, 451, 452 oder ein 5xx-Code mit einem Text, der auf ein Limit hinweist (Gross-/Kleinschreibung egal). → Kein Versuch verbraucht, `blockedUntil` = nächstes Tagesfenster bei Tages- oder Monatslimit-Text (`daily`, `monthly`, `per day`, `sending quota`, `account quota`), sonst 1 Minute (`rate`, `too many`, `sending limit` oder einer der vier 4xx-Codes). Ein blosses `quota` oder `limit` genügt bewusst nicht: "552 Mailbox over quota" oder "message size limit" betreffen nur einen Empfänger bzw. eine Mail und bleiben dauerhafte Fehler.
- **Vorübergehend:** übrige 4xx-Codes, `MailSendException` ohne Code wegen Verbindungs- oder Timeout-Fehler (`MailConnectException`, `SocketTimeoutException` in der Ursache). → Kein Versuch verbraucht, `next_attempt_at` = jetzt + 5 Min, `last_error` gesetzt.
- **Dauerhaft:** alles andere (insbesondere 5xx ohne Limit-Text, `MessagingException` beim Aufbau). → Wie bisher: Versuch zählt, nach 3 FAILED.
Der SMTP-Code wird aus `SMTPSendFailedException`/`SMTPAddressFailedException` (Jakarta Mail, `getReturnCode()`) in der Ursachenkette gelesen, ersatzweise aus dem Anfang der Meldung.
- *Warum:* Nur so verbraucht ein Ratenlimit keine Versuche, während eine falsche Adresse nach wie vor schnell als fehlgeschlagen erscheint.

### 4. Höchstalter statt endlosem Warten
Mails, deren `created_at` älter als `max-age` ist, werden zu Beginn von `sendPending` auf FAILED gesetzt (`last_error` = "Versandkontingent reichte nicht aus …" bzw. letzter Fehler) und an die Listener gemeldet. Damit sieht der Kassier eine dauerhaft hängende Rechnung und kann sie ins Sammel-PDF übernehmen.

### 5. Priorität und Reserve
Neue Spalte `priority smallint NOT NULL DEFAULT 1` (0 = vorrangig). `insert` setzt 0 für `INVITATION`, `PASSWORD_RESET`, `DATA_EXPORT`, 1 sonst; bestehende Zeilen erhalten den Default. Auswahl: `ORDER BY priority, created_at`. Für priority 1 gilt als Restkontingent `dailyLeft - priorityReserve`, für priority 0 das volle Restkontingent. Der Index `mail_outbox_pending` wird um `priority, created_at` ergänzt.
- *Alternative:* Getrennte Warteschlangen. Verworfen, eine Spalte reicht.

### 6. Prognose für die App
Neue Klasse `MailQuota` (im Paket `mail`) mit `forecast(int count)`: berechnet aus Restkontingent (ohne Reserve), Anzahl bereits wartender Mails mit Priorität 1 und den Limits, wie viele der `count` neuen Mails heute rausgehen und an welchem Tag die letzte voraussichtlich geht. Das Monatskontingent wird mitberücksichtigt. Ohne Limit: alle heute.
- Endpunkt `GET /api/mail/forecast?count=150` (Rollen Kassier und Vereinsadmin) liefert `{ limited, today, lastDay }`. Gibt nur die Prognose zurück, keine absoluten Verbrauchszahlen der Instanz, damit ein Verein nichts über das Volumen anderer Vereine erfährt.
- Rechnungs- und Mahnungsdaten mit `EMAIL_QUEUED` erhalten ein Feld `expectedSendDate` (nur wenn später als heute), berechnet aus der Position der Mail in der Warteschlange (`MailQuota.expectedDate(mailId)`).
- Der Lauf (`Invoices.Run`) erhält `draftEmails`: Entwürfe mit Versandart E-Mail und Adresse, also genau die, die beim Freigeben per E-Mail gehen. Beim Mahnversand kennt die App nur die Auswahl; die Prognose nimmt deren Anzahl als Obergrenze.
- *Warum:* Ein generischer Endpunkt mit `count` dient Rechnungslauf und Mahnungen gleichermassen.

### 7. Rate pro Sekunde
Bei `rate-per-second > 0` wartet `sendPending` zwischen zwei Sends mindestens `1000 / rate` ms (über die injizierte `Clock` und eine austauschbare Sleep-Funktion, damit Tests nicht warten). Da `@Scheduled(fixedDelay)` erst nach Ende des Laufs neu startet, gibt es keine Überlappung.

## Risks / Trade-offs

- [Resend zählt anders als ClubNesh, z. B. Zeitzone des Tageswechsels oder Mails aus anderen Quellen im selben Konto] → `quota-zone` konfigurierbar; die Limit-Erkennung (Entscheidung 3) fängt Abweichungen ab, ohne Versuche zu verbrauchen. Das Resend-Konto nur für ClubNesh verwenden.
- [Limit-Texte von Resend ändern sich, eine Limit-Ablehnung wird als dauerhaft gewertet] → Die eigene Zählung verhindert den Fall im Normalbetrieb; nach 3 Versuchen lässt sich die Rechnung neu versenden. Die erkannten Muster stehen an einer Stelle und sind getestet.
- [Ein Verein mit 150 Rechnungen verzögert die Rechnungen eines anderen Vereins um einen Tag] → Akzeptiert; die Prognose im Dialog macht es sichtbar. Bei mehr Vereinen ist ein bezahlter Plan nötig (nur Konfiguration).
- [Rechnungen kommen bei den Mitgliedern an verschiedenen Tagen an, Fälligkeit wird knapp] → Die Prognose im Dialog nennt den letzten Versandtag; der Kassier kann die Zahlungsfrist anpassen oder vorher ein höheres Kontingent konfigurieren.
- [Zählabfrage bei jedem Lauf alle 10 s] → Teilindex auf `sent_at WHERE status = 'SENT'`; Abfrage nur, wenn ein Limit konfiguriert ist.

## Migration Plan

1. Migration (nächste freie Nummer nach V15) fügt `priority` hinzu, setzt bestehende `INVITATION`/`PASSWORD_RESET`/`DATA_EXPORT`-Zeilen auf 0 und legt die Indizes an. Rückwärtskompatibel, keine Datenänderung an Status oder Versuchen.
2. Deploy ohne neue Variablen verhält sich wie bisher.
3. In der Produktion die Resend-Werte setzen (`CLUBNESH_MAIL_DAILY_LIMIT=100` usw.) und das Backend neu starten.
4. Bereits FAILED markierte Rechnungen aus früheren Läufen bleiben FAILED; der Kassier versendet sie wie bisher über "Erneut versenden".
5. Rollback: Variablen entfernen; die Spalte `priority` schadet der alten Version nicht.

# Proposal

## Why

Unser Verein arbeitet heute mit drei Systemen: Clubdesk für Rechnungen und Webseite, eine separate App für die Anwesenheit im Training und SharePoint für Dokumente. Dafür bezahlen wir mehrere Lizenzen. Die Daten liegen in verschiedenen Systemen, Mitgliederlisten werden doppelt gepflegt, und die Trainer haben kein Werkzeug, mit dem sie ihre Gruppen selbst verwalten können.

Die Rechnungsstellung ist besonders aufwändig. Die Beiträge hängen von der Gruppe ab, und Familienpakete müssen heute von Hand erkannt werden: Wer gehört zu welcher Familie, wer tanzt, welche Kinder sind höchstens 16? Ziel ist, nur die Gruppen sauber zu pflegen. Danach soll der Beitragslauf per Knopfdruck alle Rechnungen inklusive Familienpaketen korrekt berechnen und per E-Mail versenden.

ClubNesh bündelt das in einer eigenen Software. Diese soll später wie PayNesh auch an andere Vereine verkauft werden. Deshalb muss die Mandantenfähigkeit von Anfang an Teil der Grundlage sein. Dieser erste Change löst die Anwesenheits-App und den Rechnungsteil von Clubdesk ab.

## What Changes

- Neues Produkt ClubNesh: Backend (Java 25, Spring Boot 4, PostgreSQL) und App (React Native mit Expo und TypeScript; zuerst Web, danach Android/iOS), Oberfläche zuerst auf Deutsch und mehrsprachig vorbereitet.
- Mandantenfähigkeit: Alle Vereine laufen auf einer gemeinsamen Instanz und Datenbank. PostgreSQL Row-Level Security trennt die Daten. Ein Verein kann mehrere Zahlungskonten haben (z. B. Vereinskonto mit QR-IBAN und TWINT-Konto). Das Präfix für QR-Referenzen der Bank und die nächste Rechnungsnr sind einstellbar, damit die Nummern von Clubdesk weitergeführt werden können.
- Benutzer und Rollen: Login per E-Mail und Passwort. Rollen sind Vereinsadmin, Kassier und Trainer. Trainer sehen nur ihre eigenen Gruppen.
- Mitgliederverwaltung: alle Felder des Clubdesk-Exports, Zusatzfelder (z. B. Schuhgrösse) und Erziehungsberechtigte. Haushalte werden automatisch erkannt (Adresse, Nachname, Geburtsdatum). Import und Export als CSV, kompatibel mit dem Clubdesk-Export inklusive Gruppen und Funktionen, und der Export lässt sich wieder importieren.
- Trainingsgruppen: Trainingsgruppen und Organisationsgruppen (Vorstand, Passive, Sponsoren), Funktionen in Gruppen (z. B. Leiter), wiederkehrende Trainingszeiten, Absagen.
- Anwesenheit: Der Trainer erfasst die Anwesenheit pro Training am Handy, auch bei schlechtem Empfang. Dazu kommen Auswertungen und ein Export.
- Beitragsregeln: ein Jahresbeitrag pro Gruppe, ein Beitrag für Funktionen (z. B. Leiter CHF 100) und Familienpakete, die die Einzelbeiträge eines Haushalts ersetzen. Kinder ohne tanzenden Elternteil bekommen eine Einzelrechnung. Eine Vorschau zeigt vor jedem Lauf die Berechnung.
- Beitragsrechnungen: Rechnungsläufe für ausgewählte Gruppen (Hauptlauf Tanzgruppen, separater Lauf Passivmitglieder), Einzelrechnungen (z. B. Sponsoren), Schweizer QR-Rechnung im Layout der bisherigen Clubdesk-Rechnung, "Freigeben und versenden" per Knopfdruck per E-Mail, PDF-Download für Druck und Kontrolle, Storno.
- Zahlungsabgleich: Import von camt.053/054, Bank-CSV mit gespeichertem Spalten-Mapping, RaiseNow/TWINT-CSV und PayPal-CSV. Zahlungen werden automatisch über die QR-Referenz zugeordnet. Für TWINT-Zahlungen ohne Referenz schlägt das System eine Zuordnung über Name und Telefonnummer vor. Dazu kommen Importprotokolle mit Rückgängig, offene Posten und Zahlungserinnerungen.

**Nicht Teil dieses Changes** (spätere Changes): öffentliche Vereinswebseite, Dokumentenablage (Ersatz für SharePoint), Self-Service-Portal für Mitglieder und Eltern, Selbstregistrierung und Lizenzierung für fremde Vereine, Online-Zahlung direkt in ClubNesh, Buchhaltung (Belastungen auf den Kontoauszügen werden nicht verarbeitet).

## Capabilities

### New Capabilities
- `club-tenancy`: Verein als Mandant, Datentrennung zwischen Vereinen, Anlage durch den Plattformbetreiber, Vereinseinstellungen inklusive Zahlungskonten und Nummernkreis, Datenexport und Löschung pro Verein.
- `access-control`: Benutzerkonten, Login, Passwort-Reset, Rollen (Vereinsadmin, Kassier, Trainer) und deren Berechtigungen.
- `member-management`: Mitgliederstammdaten, Zusatzfelder, Erziehungsberechtigte, Haushalte, CSV-Import und -Export (Clubdesk-kompatibel).
- `training-groups`: Trainings- und Organisationsgruppen, Funktionen, Zuordnung von Trainern und Mitgliedern, Trainingsplan.
- `attendance-tracking`: Erfassung der Anwesenheit pro Training, Auswertungen und Export.
- `membership-fees`: Berechnung der Beiträge aus Gruppen, Funktionen und Familienpaketen, Vorschau.
- `membership-billing`: Rechnungsläufe, Einzelrechnungen, QR-Rechnung als PDF, Versand und Storno.
- `payment-reconciliation`: Import von Zahlungsdateien (camt, Bank-CSV, RaiseNow/TWINT, PayPal), automatische und manuelle Zuordnung, Importprotokolle, offene Posten, Zahlungserinnerungen.

### Modified Capabilities
- keine (neues Projekt)

## Impact

- Neues Repository-Layout analog PayNesh: `backend/`, `app/`, `deploy/`, `docs/`.
- Abhängigkeiten: Spring Boot 4 (Web, Security, JDBC, Mail), Flyway, PostgreSQL 17, Testcontainers, `net.codecrete.qrbill:qrbill-generator`, OpenPDF sowie Expo (React Native, TypeScript).
- Betrieb: ein gehosteter Server in der Schweiz mit Caddy (HTTPS), Backend, PostgreSQL und täglichem Backup. Die App läuft unter `app.clubnesh.ch`. `clubnesh.com` ist für die spätere Produktseite reserviert, wie bei PayNesh.
- Datenschutz (revDSG): Personendaten von Minderjährigen und Bankdaten werden verarbeitet. Die echten Beispieldateien in `openspec/inputDocs/` dienen nur der Analyse. Sie gehören nicht ins Repository, und Tests verwenden synthetische Daten mit gleicher Struktur.
- Migration: Mitglieder werden mit Gruppen per CSV aus Clubdesk importiert. Die Rechnungsnrn werden fortgeführt. Offene Clubdesk-Rechnungen werden mit dem Rechnungsimport aus dem Change `import-clubdesk-invoices` übernommen und in ClubNesh weitergeführt.

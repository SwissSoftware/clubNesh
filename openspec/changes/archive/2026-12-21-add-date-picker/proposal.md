# Proposal

## Why

Alle Datumsfelder der App sind heute reine Texteingaben im Format `TT.MM.JJJJ`. Auf dem Handy ist das umständlich, und man sieht nicht, auf welchen Wochentag ein Datum fällt. Das ist z. B. bei Trainings, Schliessungen und Anlässen wichtig. Die Eingabe per Tastatur bleibt schnell und soll erhalten bleiben. Zusätzlich soll man das Datum in einem Kalender auswählen können.

## What Changes

- Jedes Datumsfeld bekommt neben dem Textfeld eine Kalender-Schaltfläche. Sie öffnet einen Kalender mit Monatsansicht, in dem man ein Datum antippen kann.
- Die Texteingabe bleibt unverändert: dieselben Formate (`18.12.2026`, `18.12.26`, `1.2.2026`, `2026-12-18`) und dieselbe Fehlermeldung bei ungültigen Daten.
- Der Kalender öffnet beim gültigen Datum im Feld, sonst beim heutigen Monat. Er hebt das gewählte Datum und heute hervor und beginnt die Woche am Montag (Schweizer Konvention).
- Man kann monatsweise blättern und schnell ein Jahr wählen. Das braucht man z. B. beim Geburtsdatum.
- Ein ausgewähltes Datum steht danach im Format `TT.MM.JJJJ` im Textfeld und wird wie ein getipptes Datum gemeldet. Eine allfällige Fehlermeldung verschwindet.
- Die Änderung wirkt in der gemeinsamen Datumsfeld-Komponente und damit automatisch in allen Formularen (Mitglieder, Zusatzfelder, Gruppen, Trainings, Serien, Schliessungen, Anlässe, Schichten, Rechnungen, Läufe, Zahlungen, Berichte).
- Es gibt keine Änderung am Backend oder an der API. Keine **BREAKING** Changes.

## Capabilities

### New Capabilities
- `date-input`: Wie Benutzer in der App Daten erfassen: Texteingabe in Schweizer Format und Auswahl über einen Kalender, mit gemeinsamer Validierung.

### Modified Capabilities
_Keine._ Die fachlichen Specs nennen die Datumserfassung nicht. Ihre Anforderungen bleiben unverändert.

## Impact

- `app-expo/src/ui/DateField.tsx` (erweitert) und eine neue Kalender-Komponente in `app-expo/src/ui/`.
- Datumshilfen in `app-expo/src/lib/format.ts` (Monatsraster, Wochentage).
- Übersetzungen `common.datePicker.*` in `app-expo/src/i18n/locales/de.json` und `en.json`.
- Neue Tests unter `app-expo/__tests__/ui/`. Bestehende Tests, die Datumsfelder per `getByLabelText` befüllen, müssen weiter grün bleiben.
- Keine neue Abhängigkeit. Keine Native-Module, deshalb weiterhin ohne Development Build lauffähig.

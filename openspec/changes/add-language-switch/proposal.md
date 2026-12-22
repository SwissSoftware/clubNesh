# Proposal

## Why

Die App übernimmt die Sprache des Geräts bzw. des Browsers (Deutsch oder Englisch, sonst Deutsch). Wer ein englisch eingestelltes Gerät oder einen englischen Browser hat, sieht die App auf Englisch und kann das nicht ändern, ohne die Systemsprache umzustellen. Für einen Schweizer Verein ist Deutsch die Arbeitssprache; die Benutzer sollen die Sprache in der App selbst wählen können.

## What Changes

- Im Bereich "Verein" gibt es eine Auswahl "Sprache" mit "Automatisch (Gerätesprache)", "Deutsch" und "English".
- Die Wahl gilt sofort, ohne Neuladen, und wird auf dem Gerät gespeichert. Beim nächsten Start (auch vor der Anmeldung und nach dem Abmelden) erscheint die App in der gewählten Sprache.
- Ohne Wahl ("Automatisch") bleibt das bisherige Verhalten: Gerätesprache, sonst Deutsch.

**Nicht Teil dieses Changes:** Sprache pro Benutzerkonto auf dem Server, Übersetzung der Fehlermeldungen des Servers (sie sind weiterhin deutsch), Sprache von E-Mails und Rechnungs-PDFs, weitere Sprachen.

## Capabilities

### New Capabilities
- `app-language`: Sprache der App wählen und auf dem Gerät speichern.

### Modified Capabilities
- keine

## Impact

- `app-expo/`: `src/i18n/` (gespeicherte Sprache laden und setzen), neue Komponente `src/features/club/LanguageCard.tsx` im Bereich "Verein", Texte in `locales/{de,en}.json`, Jest-Test `__tests__/club/languageCard.test.tsx`.
- Genutzt wird das vorhandene Paket `@react-native-async-storage/async-storage`. Keine neuen Pakete.
- Backend: keine Änderung.

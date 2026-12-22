# Tasks

## 1. Sprache speichern und laden

- [x] 1.1 `app-expo/src/i18n/language.ts` nach design.md, Entscheidungen 1–3: `LanguagePreference = 'auto' | 'de' | 'en'`, `loadStoredLanguage()`, `getLanguagePreference()`, `setLanguagePreference()` mit AsyncStorage-Schlüssel `clubnesh.language`; `deviceLanguage()` aus `src/i18n/index.ts` exportieren. `loadStoredLanguage()` beim Start im Root-Layout aufrufen. Prüfen: Jest-Test zeigt, dass eine gespeicherte Wahl beim Laden gesetzt wird, "auto" den Eintrag löscht und die Gerätesprache setzt, und dass eine ungültige gespeicherte Sprache ignoriert wird.

## 2. Auswahl im Bereich "Verein"

- [x] 2.1 `src/features/club/LanguageCard.tsx` mit `ChoiceChips` ("Automatisch (Gerätesprache)" bzw. "Automatic (device language)", "Deutsch", "English") im Tab "Verein" für alle Rollen; Texte unter `club.language.*` in `locales/de.json` und `locales/en.json`. Prüfen: Jest-Test für "Auf Deutsch umstellen" (englische App, "Deutsch" wählen, danach erscheinen der Kartentitel und die übrigen Texte deutsch, und die Wahl ist gespeichert) und für "Automatisch".

## 3. Integration

- [x] 3.1 `npm run lint`, `npm run typecheck`, `npm test` und `npm run build:web` sind grün; `openspec validate add-language-switch --strict` ist "valid".
- [ ] 3.2 Im Browser mit englischer Browsersprache "Deutsch" wählen, neu laden, abmelden. Prüfen: Die App und die Login-Seite bleiben deutsch.

## Workflow follow-up

- Nach der Abnahme archivieren (`openspec archive add-language-switch`).

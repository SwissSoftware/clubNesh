# Design

## Kontext

`src/i18n/index.ts` initialisiert i18next synchron mit `deviceLanguage()` (expo-localization). Datumsauswahl und Zeitbereiche lesen `i18n.language`, folgen also automatisch einer geänderten Sprache.

## Entscheidungen

1. **Speicherung auf dem Gerät** mit AsyncStorage unter `clubnesh.language` (Werte `de`, `en`; kein Eintrag = automatisch), wie `clubnesh.activeClub` in `src/auth/clubStore.ts`. Eine Sprache pro Benutzerkonto auf dem Server wäre mehr Aufwand (Migration, Endpunkt) und hilft vor der Anmeldung nicht. Beim Abmelden bleibt die Wahl erhalten, sie gehört zum Gerät.
2. **Start:** i18next startet wie bisher synchron mit der Gerätesprache, damit kein Ladezustand nötig ist. `src/i18n/language.ts` exportiert `loadStoredLanguage()`, das die gespeicherte Wahl liest und `i18n.changeLanguage` aufruft; das Root-Layout ruft es einmal beim Start auf. Ein kurzes Aufblitzen der Gerätesprache beim Kaltstart ist in Kauf genommen.
3. **Umschalten:** `setLanguagePreference('auto' | 'de' | 'en')` speichert bzw. löscht den Eintrag und setzt `i18n.changeLanguage(...)`; bei "auto" mit `deviceLanguage()`. react-i18next rendert alle Texte neu, auch Tab-Titel.
4. **Ort der Auswahl:** eine Karte "Sprache" mit `ChoiceChips` im Tab "Verein", sichtbar für alle Rollen. Die Namen der Sprachen stehen in ihrer eigenen Sprache ("Deutsch", "English"), damit man sie auch in der falschen Sprache findet.

## Risiken

- Fehlermeldungen des Servers bleiben deutsch, auch wenn die App englisch ist (bisher genauso).

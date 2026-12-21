# Tasks

## 1. Voraussetzung

- [x] 1.1 Change `add-club-logo-web` abschliessen (Task 4.1) und archivieren (`openspec archive add-club-logo-web`). Prüfen: `openspec/specs/app-branding/spec.md` existiert und enthält die Anforderungen "Produktlogo von ClubNesh", "Vereinslogo für alle Benutzer anzeigen" und "Logos vorerst nur in der Web-Version".

## 2. Logo im Kopf aller Tabs

- [x] 2.1 `app-expo/src/ui/HeaderBrand.tsx` nach design.md, Entscheidung 1, umsetzen (Web: `clubnesh-logo.png` 112 × 28 px; nativ: `clubnesh-mark-96.png` 28 × 28 px; `accessibilityLabel="ClubNesh"`, `testID="header-brand"`) und aus `src/ui/index.ts` exportieren. Prüfen: Neuer Jest-Test `__tests__/branding/headerBrand.test.tsx` zeigt mit `Platform.OS = 'web'` das Bild mit Schriftzug (Quelle `clubnesh-logo.png`) und mit der Standardplattform die Bildmarke (Quelle `clubnesh-mark-96.png`).
- [x] 2.2 `tabStackScreenOptions` in `src/features/club/tabStackScreenOptions.tsx` nach design.md, Entscheidung 4, anlegen (`stackScreenOptions` plus `headerRight: () => <HeaderBrand />`, mit Kommentar, dass eigene `headerRight` das Logo selbst rendern müssen) und in allen Stack-Layouts unter `src/app/(app)/` statt `stackScreenOptions` verwenden. `stackScreenOptions` in `src/ui/theme.ts` bleibt ohne Logo (Root-Stack). Prüfen: Ein Jest-Test zeigt, dass "Passwort vergessen" im Root-Stack kein `header-brand` hat. Zudem: Ein Jest-Test rendert das Stack-Layout eines Tabs (z. B. `club/_layout.tsx` mit `index` und `audit`) und findet `header-brand` auf der Übersicht und auf der Unterseite. `npm run typecheck` ist grün.
- [x] 2.3 Im Start-Tab (`src/app/(app)/_layout.tsx`) `headerRight: () => <HeaderBrand />` für `index` setzen und die Bildmarke aus `ClubHeaderTitle` entfernen (design.md, Entscheidung 2). Prüfen: `__tests__/club/clubHeaderTitle.test.tsx` angepasst: Mit Logo zeigt der Titel Vereinslogo und Namen, ohne Logo nur den Namen, und `clubnesh-mark` kommt im Titel nicht mehr vor.

- [x] 2.4 `src/features/club/ClubPageTitle.tsx` nach design.md, Entscheidung 5, umsetzen und in der Web-Version als `headerTitle` in `tabStackScreenOptions` einhängen. Prüfen: Jest-Tests (Web) mit `mockFetch` zeigen auf der Übersicht und einer Unterseite eines Tabs das Vereinslogo "Logo von {Verein}" und den Seitentitel, aber nicht den Vereinsnamen. Ohne Logo (404) nur den Seitentitel. Mit der Standardplattform kein Vereinslogo.

## 3. Integration

- [ ] 3.1 Im Browser (`npm run web`) und in einer nativen Vorschau (Expo Go oder Simulator) alle Tabs und je eine Unterseite durchgehen. Prüfen: Web zeigt rechts oben auf jeder Seite das Logo mit Schriftzug, die App nur die Bildmarke. Web zeigt auf allen Tabs ausser Start links das Vereinslogo vor dem Seitentitel (ohne Vereinsnamen), die Startseite Vereinslogo und Namen. Zurück-Pfeil und Titel bleiben links, die Startseite zeigt die Marke nicht doppelt, und Login sowie Vereinsauswahl sehen in der App unverändert aus. `npm run lint`, `npm run typecheck`, `npm test` und `npm run build:web` sind grün.
- [x] 3.2 `openspec validate show-brand-on-all-tabs --strict` ausführen. Prüfen: Das Ergebnis ist "valid".

## Workflow follow-up

- Nach der Abnahme archivieren (`openspec archive show-brand-on-all-tabs`).

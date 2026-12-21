# Design

## Context

- Die Tabs liegen in `app-expo/src/app/(app)/_layout.tsx` (`Tabs` aus `expo-router/js-tabs`). Nur der Tab `index` zeigt den Kopf des Tab-Navigators (`headerShown: tab.name === 'index'`). Alle anderen Tabs (`members`, `groups`, `finance`, `events`, `club`, dazu das versteckte `trainings`) haben ein eigenes `Stack`-Layout, und jedes nutzt `stackScreenOptions` aus `src/ui/theme.ts`. Keine Seite in `(app)` setzt eigene `headerLeft`/`headerRight`-Optionen.
- Der Kopf der Startseite ist im Web `ClubHeaderTitle` (Bildmarke 32 px, Vereinslogo, Name) und nativ nur der Vereinsname als Text.
- `src/ui/BrandLogo.tsx` zeigt das grosse Logo auf Login und Vereinsauswahl (nur Web). Die Assets `assets/brand/clubnesh-logo.png` (383 × 96) und `clubnesh-mark-96.png` (96 × 96) sind vorhanden.
- Die Spec `app-branding` liegt noch im Change `add-club-logo-web` (siehe proposal.md, Hinweis bei den Capabilities).

## Goals / Non-Goals

**Goals:**
- Eine einzige Komponente für das Logo im Kopf, eingehängt an zwei Stellen: in `tabStackScreenOptions` (deckt alle Tabs ausser Start und alle Unterseiten ab) und im Kopf des Start-Tabs.
- Das Vereinslogo (Web) auf allen Tabs ausser Start links vor dem Seitentitel, ohne Vereinsnamen.
- Plattformweiche an einer Stelle: Web mit Schriftzug, nativ nur Bildmarke.

**Non-Goals:**
- Keine eigene, dauerhaft sichtbare Leiste über den Tabs.
- Kein Logo auf Seiten ausserhalb von `(app)` (Login, Passwort vergessen, `token/[token]`, `e/...`): Diese regelt weiterhin `BrandLogo`.
- Kein Antippen des Logos (keine Navigation zur Startseite).

## Decisions

### 1. Komponente `HeaderBrand` als `headerRight`
Neue Komponente `src/ui/HeaderBrand.tsx`, exportiert aus `src/ui/index.ts`:
- Web: `clubnesh-logo.png`, Höhe 28 px, Breite aus dem Seitenverhältnis (383/96 → 112 px), `accessibilityLabel="ClubNesh"`.
- Nativ: `clubnesh-mark-96.png`, 28 × 28 px, `accessibilityLabel="ClubNesh"`.
- Rechter Abstand `spacing.md`, damit das Logo nicht am Rand klebt.
- `testID="header-brand"` für die Tests.

Eingehängt als `headerRight: () => <HeaderBrand />` in `tabStackScreenOptions` (Entscheidung 4) und in den Optionen des Tabs `index`.
- *Alternative:* `headerLeft`. Verworfen, weil dort auf Unterseiten der Zurück-Pfeil steht und das Logo sonst je nach Seite springt oder den Pfeil verdrängt.
- *Alternative:* eigene Leiste über dem `Tabs`-Navigator im `(app)/_layout.tsx`. Verworfen, weil dann zwei Köpfe übereinander stehen (Leiste plus Stack-Kopf) und auf dem Handy Platz verloren geht.
- *Alternative:* `headerRight` in jedem einzelnen `_layout.tsx`. Verworfen, weil eine gemeinsame Stelle (`tabStackScreenOptions`) neue Tabs automatisch abdeckt.

### 2. Start-Tab: Bildmarke links entfällt
`ClubHeaderTitle` zeigt nur noch Vereinslogo (falls vorhanden) und Vereinsnamen. Die ClubNesh-Bildmarke ist rechts in `HeaderBrand`. Sonst stünde die Marke auf der Startseite doppelt. Nativ bleibt der Titel der Vereinsname als Text, neu mit `headerRight`.

### 3. Plattformweiche mit `Platform.OS`
Wie bei `BrandLogo` per `Platform.OS === 'web'` statt `.web.tsx`-Dateien. Jest rendert standardmässig die native Variante, die Web-Variante wird im Test mit `Platform.OS = 'web'` geprüft (Muster aus `__tests__/branding/brandLogo.test.tsx`).

### 4. Eigene Optionen `tabStackScreenOptions` statt `stackScreenOptions`
`stackScreenOptions` gilt auch für den Root-Stack (`src/app/_layout.tsx`). Dort haben "Passwort vergessen", `token/[token]` und die öffentlichen Anlass-Seiten einen sichtbaren Kopf, der in den Apps laut Spec unverändert bleiben muss. Deshalb bleibt `stackScreenOptions` (Farben, Hintergrund) wie bisher, und die Stack-Layouts unter `(app)/` nutzen neu `tabStackScreenOptions` aus `src/features/club/tabStackScreenOptions.tsx`: `stackScreenOptions` plus `headerRight` (ClubNesh-Logo) und in der Web-Version `headerTitle` mit Vereinslogo (Entscheidung 5). Es liegt bei den Club-Features, weil es `useClubLogo()` braucht und `src/ui` nicht von Features abhängen soll. Die Optionen sind eine Funktion, damit `Platform.OS` beim Rendern geprüft wird (wichtig für Tests mit `runAsWeb`).

### 5. Vereinslogo links vor dem Seitentitel (nur Web)
Neue Komponente `src/features/club/ClubPageTitle.tsx` als `headerTitle`: Vereinslogo aus `useClubLogo()` (28 px hoch, Breite nach Seitenverhältnis, max. 96 px, `contain`, `accessibilityLabel` "Logo von {Verein}", `testID="club-page-logo"`), daneben der Seitentitel mit `HeaderTitle` aus `expo-router/react-navigation`, damit Schrift und Kürzen wie bisher bleiben. Ohne Logo nur der Seitentitel. Der Zurück-Pfeil bleibt davor, weil `headerTitle` rechts von `headerLeft` steht. Nativ wird `headerTitle` nicht gesetzt (Vereinslogo nur im Web, nativer Titel unverändert).
- *Alternative:* Vereinslogo rechts neben dem ClubNesh-Logo. Vom Benutzer verworfen: Das Vereinslogo soll links beim Titel stehen.
- *Alternative:* Logo in der Tab-Leiste. Verworfen, die Tab-Leiste bleibt reine Navigation.

## Risks / Trade-offs

- [Vereinslogo verschiebt den Seitentitel je nach Seite (mit/ohne Zurück-Pfeil)] → Bewusst so gewählt (Benutzerwunsch: Logo beim Titel). Die Reihenfolge Pfeil, Logo, Titel bleibt überall gleich.

- [Schmales Browserfenster: Logo mit Schriftzug (112 px) plus langer Seitentitel] → Der Titel kürzt sich mit "…" (Standard von React Navigation). Der Benutzer wünscht im Web ausdrücklich den Schriftzug, deshalb keine Umschaltung nach Breite. Ein Wechsel auf die Bildmarke bei schmalen Fenstern wäre eine Spec-Änderung und ist bewusst nicht Teil dieses Changes.
- [Seiten mit eigenem `headerRight` in Zukunft (z. B. ein "Speichern"-Knopf) überschreiben das Logo] → Im Kommentar an `tabStackScreenOptions` festhalten, dass eigene `headerRight` das Logo selbst mit rendern müssen.
- [Abhängigkeit vom unarchivierten Change `add-club-logo-web`] → Als erste Aufgabe archivieren, bevor die Spec-Delta greift.

## Migration Plan

Keine Datenmigration und keine Backend-Änderung. Wirksam mit dem nächsten Build der Web-Version bzw. der Apps. Rollback über das vorherige App-Build.

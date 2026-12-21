# Proposal

## Why

Nach der Anmeldung zeigt die App das ClubNesh-Logo nur im Kopf der Startseite (und nur in der Web-Version). Wer in "Mitglieder", "Gruppen", "Finanzen", "Anlässe" oder "Verein" wechselt, sieht keine Marke mehr, und in den Apps für Android und iOS fehlt das Logo ganz. ClubNesh soll an andere Vereine verkauft werden, deshalb soll die Marke auf jeder Seite sichtbar sein.

## What Changes

- Das ClubNesh-Logo erscheint nach der Anmeldung auf jedem Tab und auf jeder Unterseite, immer an derselben Stelle im Kopf (rechts oben).
- Web-Version: Logo mit Schriftzug ("ClubNesh"). Apps für Android und iOS: nur die Bildmarke (Icon), ohne Schriftzug.
- Im Kopf der Startseite fällt die Bildmarke links vor dem Vereinslogo weg, weil das Logo jetzt rechts steht. Links bleiben Vereinslogo (falls vorhanden, nur Web) und Vereinsname.
- Die Startseite in den nativen Apps zeigt weiterhin den Vereinsnamen als Titel, dazu rechts die Bildmarke.
- Web-Version: Auf allen anderen Tabs und ihren Unterseiten steht das Vereinslogo (falls vorhanden) links im Kopf vor dem Seitentitel, ohne Vereinsnamen. Die Startseite bleibt bei Vereinslogo und Vereinsname.
- Seiten ausserhalb der Tabs mit eigenem Kopf (Passwort vergessen, Link aus Einladung bzw. Passwort-Reset, öffentliche Anlass-Seiten) bekommen weder das ClubNesh-Logo im Kopf noch das Vereinslogo.
- Die Einschränkung "Logos vorerst nur in der Web-Version" gilt nur noch für das Vereinslogo und dessen Upload. Das Produktlogo im Kopf der Seiten nach der Anmeldung gibt es nun auf allen Plattformen.

**Nicht Teil dieses Changes:** Seiten ohne Anmeldung und die Vereinsauswahl in den nativen Apps (bleiben beim Text-Schriftzug), Vereinslogo in den nativen Apps, App-Icon und Splash-Screen, neue Logo-Grafiken.

## Capabilities

### New Capabilities
- keine

### Modified Capabilities
- `app-branding`: Die Anforderung "Produktlogo von ClubNesh" verlangt das Logo neu auf allen Tabs und Unterseiten nach der Anmeldung (Web mit Schriftzug, nativ nur Bildmarke) statt nur als Bildmarke auf der Startseite. Die Anforderung "Vereinslogo für alle Benutzer anzeigen" verlangt das Vereinslogo in der Web-Version neu auch links im Kopf aller anderen Tabs und Unterseiten (ohne Vereinsnamen). Die Anforderung "Logos vorerst nur in der Web-Version" wird auf das Vereinslogo eingegrenzt.
  Hinweis: `app-branding` liegt noch im Change `add-club-logo-web` (nicht archiviert, offen ist nur Task 4.1). Dieser Change setzt voraus, dass `add-club-logo-web` vorher archiviert wird, damit die Spec unter `openspec/specs/app-branding/` existiert.

## Impact

- `app-expo/`: neue Komponente für das Logo im Kopf (`src/ui/HeaderBrand.tsx`), neuer Seitentitel mit Vereinslogo (`src/features/club/ClubPageTitle.tsx`) und gemeinsame Optionen `tabStackScreenOptions` für die Stack-Layouts der Tabs (die Optionen `stackScreenOptions` des Root-Stacks bleiben ohne Logo), Kopf der Startseite in `src/app/(app)/_layout.tsx`, `src/features/club/ClubHeaderTitle.tsx` (Bildmarke entfällt) und die zugehörigen Tests unter `__tests__/club/` und `__tests__/branding/`.
- Genutzt werden die vorhandenen Assets `assets/brand/clubnesh-logo.png` und `clubnesh-mark-96.png`. Keine neuen Grafiken, keine neuen Pakete.
- Backend: keine Änderung.

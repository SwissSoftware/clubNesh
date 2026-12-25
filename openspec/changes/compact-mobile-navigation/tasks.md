# Tasks

## 1. Grenze für kleine Bildschirme und ClubNesh-Logo

- [x] 1.1 `compactBreakpoint` in `src/ui/theme.ts` und den Hook `src/ui/useCompactLayout.ts` nach design.md, Entscheidung 1, anlegen und aus `src/ui/index.ts` exportieren. Dazu einen Test-Helfer unter `__tests__/support/`, der die Fensterbreite setzt und nach jedem Test zurücksetzt. Prüfen: Ein Jest-Test ergibt `true` bei 375 und 767 px und `false` bei 768 und 1280 px.
- [x] 1.2 `HeaderBrand` nach Entscheidung 3 umstellen und den Kommentar der Komponente anpassen. Prüfen: `headerBrand.test.tsx` zeigt im Web bei 1280 px den Schriftzug (112 × 28), im Web bei 375 px die Bildmarke (28 × 28) und nativ immer die Bildmarke. `brandLogo.test.tsx` zeigt im Web auch bei 375 px den Schriftzug auf dem Login.

## 2. Tab-Leiste

- [x] 2.1 In `src/app/(app)/_layout.tsx` die Labels bei kleiner Breite ausblenden, den Namen für Screenreader setzen und die Icons vertikal zentrieren (Entscheidung 2). Prüfen: `tabs.test.tsx` findet bei 375 px keinen sichtbaren Text "Mitglieder" in der Tab-Leiste, aber den Tab über seinen Namen, nativ und als Web. Bei 1280 px ist der Text sichtbar. Die bestehenden Tests zu den Rollen bleiben grün.

## 3. Vereinsname im Kopf der Startseite

- [x] 3.1 `src/features/club/clubNameFontSize.ts` nach Entscheidung 4 umsetzen. Prüfen: Unit-Tests für kurzen Namen (Grundgrösse), langen Namen bei wenig Platz (kleiner als die Grundgrösse, mindestens 13), langen Namen bei viel Platz (Grundgrösse), extrem langen Namen (13) und Breite 0 (13).
- [x] 3.2 `ClubHeaderTitle` mit berechneter Schriftgrösse, Umbruch auf zwei Zeilen und `flexShrink` umsetzen und den Titelbereich des Start-Tabs begrenzen (Entscheidung 4). Prüfen: `clubHeaderTitle.test.tsx` deckt die vier Szenarien der Spec "Langer Vereinsname im Kopf der Startseite" über `fontSize` und `numberOfLines` ab, und die bestehenden Tests bleiben grün.
- [x] 3.3 `ClubHeaderTitle` auch in den Apps als `headerTitle` des Start-Tabs verwenden (Entscheidung 5). Prüfen: Ein Jest-Test ohne `runAsWeb` zeigt den Vereinsnamen als Überschrift ohne Vereinslogo und sendet keine Anfrage an `/api/club/logo`.

## 4. Integration

- [x] 4.1 Im Browser (`npm run web`) mit einem Testverein mit langem Namen und Logo bei 320, 375, 767, 768 und 1280 px Breite prüfen: Startseite, ein weiterer Tab, eine Unterseite und der Login. Prüfen: Die Darstellung entspricht den Specs, nichts überdeckt sich, die Icons sind vertikal zentriert, und beim Ändern der Fensterbreite wechselt die Darstellung ohne Neuladen.
- [x] 4.2 In `app-expo/` `npm run lint`, `npm run typecheck`, `npm test` und `npm run build:web` ausführen, dazu `openspec validate compact-mobile-navigation --strict`. Prüfen: Alle Befehle enden ohne Fehler.

## Workflow follow-up

- Nach der Abnahme archivieren (`openspec archive compact-mobile-navigation`).

# Android-TV-Launcher (Ninja TV Home)

Schlanker, werbefreier Launcher für Android TV auf Basis von **CleanYourTV** und **Ninja TV Home**. Baut keinerlei externe Verbindungen auf und skaliert automatisch für 720p-, 1080p- und 4K-TVs.

## Funktionen (v3.8.14-ninja)

- **Obere Leiste mit eigenen Buttons:** `Quellen` → `WLAN` → `Launcher-Einstellungen` → `TV-Einstellungen` – kompaktes Layout für 720p/1080p/4K ohne Überlappung mit Uhrzeit/Datum, dynamische D-Pad-Fokusketten
- **Launcher-Einstellungen im Fusion-Stil** mit den Bereichen `AUSSEHEN`, `LAYOUT & VERHALTEN` und `SYSTEM & WERKZEUGE`
- **Hintergrund-Wechsler** (Bereich `AUSSEHEN`): große Vorschaukarte (`Hintergrunddesign: …` / `Designs mit großer Vorschau ansehen`) öffnet die Vollbild-Design-Galerie (`DesignPickerActivity`) mit speicherschonend heruntergerechneten Vorschauen:
  - `Ninja (Sharingan)` – animiertes Eye-Tracking
  - `Assassin's Creed` – native **4K (`3840×2160`) Starkregen-Szene** mit blutverschmiertem Dolch, 1.040 Tiefenregen-Tropfen + 14 driftenden diagonalen Regenvorhängen hinter der Skyline und 118 animierten Abperl-/Spritz-Effekten auf Anzug und Boden (`StormSplashAnchors`)
- **Bereich `LAYOUT & VERHALTEN`:** `Apps pro Zeile`, `Zeilen unter dem Dock`, `Deckkraft der Dock-Leiste`, direkt darunter `App-Farbschein`, dann `Animationen`, `Erweiterte Effekte`, `Rahmenfarbe` und `Design-Auswahl zurücksetzen`. Die Uhr folgt automatisch der TV-Systemeinstellung
- **Wählbare Rahmenfarbe** für die fokussierte App-Kachel (Dock, App-Raster und `+`-Kachel): `Weiß` (Standard), `Rot`, `Blau`, `Gelb`, `Lila`, `Grün` – kräftiger, deckender Rahmen, der auch auf hellen Bannern sichtbar bleibt
- **Kein milchiger Schleier bei `Animationen: Aus`:** die weißen Verlaufs-Ebenen auf der fokussierten Kachel werden dann komplett abgeschaltet, nur der farbige Rahmen bleibt sichtbar
- **App-Farbschein (Ambient Glow)** – optional, in den Launcher-Einstellungen an-/ausschaltbar (Standard: Aus)
- **App-Verwaltung auf dem Startbildschirm** – Langdruck auf eine App: `Durch andere App ersetzen`, `Zum Dock hinzufügen`, `Verschieben`, `Entfernen`, `App-Info`; die `+`-Kachel am Ende des Grids fügt ausgeblendete oder installierte Apps wieder hinzu
- **Bereich `SYSTEM & WERKZEUGE`:** `Debloating (App-Assistent)` und `Werks-Launcher (Ohne PC)`
- **Debloating-Assistent** (`Debloating (App-Assistent)`) – zeigt bekannte Bloatware (umschaltbar: alle System-Apps) mit Live-Status `Aktiv` / `Deaktiviert`; per OK lassen sich Apps – auch geschützte System-Apps, bei denen Android TV den Deaktivieren-Button ausblendet (z. B. Druck-Spooler) – direkt am TV ohne PC über lokales Loopback-ADB (`127.0.0.1:5555`) deaktivieren und wieder aktivieren. Systemkritische Pakete sind per Schutzliste gesperrt, `Android App-Info öffnen` bleibt als Fallback; beim Umschalten zwischen `Aktiv` und `Deaktiviert` blitzen die Zeilen nicht mehr auf; USB-Debugging muss nur währenddessen an sein und kann danach wieder ausgeschaltet werden
- **`Gerät scannen & optimieren`** (neu im Debloating-Assistenten) – liest den TV komplett offline aus und zeigt alle noch aktiven, unnötigen Dienste: 90 kuratierte Pakete + 8 Musterregeln (u. a. AirPlay/HomeKit, Alexa, Shop-/Demo-Apps, Telemetrie/Feedback, Druckdienste, Bildschirmschoner, Werbung/Empfehlungen) mit Stufen `Sicher` (67) und `Optional` (23) samt kurzer Erklärung je Paket; 38 systemkritische Kernpakete (Play Store, Play-Dienste, Bluetooth, TV-Eingänge, Tastatur, Einstellungen) fest gesperrt; 3 Modi (`Scan-Empfehlungen`, `Bekannte Bloatware`, `Alle System-Apps`); flackerfreies Umschalten per Localhost-ADB
- **Werks-Launcher (Ohne PC)** – integrierter, reiner Java-Localhost-ADB-Client (`127.0.0.1:5555`; `AdbCrypto`, `LocalAdbClient`, `StockLauncherActivity`) zeigt den Status des Werks-Launchers und deaktiviert (`pm disable-user --user 0`) bzw. aktiviert (`pm enable`) ihn direkt am TV. Voraussetzung: einmalig Entwickleroptionen + USB-/Netzwerk-Debugging einschalten und „Debugging zulassen?“ bestätigen. Danach kann USB-Debugging wieder ausgeschaltet werden – die Deaktivierung bleibt dauerhaft erhalten.
- **Sofortige Rückkehr auf Home & Speicher bei echter Speichernot:** Bei normalen App-Wechseln bleiben Hintergrund und App-Kacheln im RAM, sodass Home beim Zurückkehren ohne Verzögerung sofort wieder da ist (kein 2-Sekunden-Trim). Erst bei echtem Speicherdruck des Systems geben `onTrimMemory()` und `onLowMemory()` den Speicher sauber frei – die Bitmaps werden dabei HWUI-sicher nur entkoppelt statt recycelt (kein RenderThread-Absturz), und `onPause()` stoppt eine laufende Sharingan-Blick-Animation (`pauseAnimation()`)

## Bedienung

- **Launcher-Einstellungen:** eigener Button `Launcher-Einstellungen` in der oberen Leiste
- **TV-Systemeinstellungen:** Button `TV-Einstellungen` in der oberen Leiste
- **Werks-Launcher deaktivieren/aktivieren:** Launcher-Einstellungen → `Werks-Launcher (Ohne PC)`. Tipp: Vor dem Deinstallieren von Ninja TV Home den Werks-Launcher dort wieder aktivieren.
- **Apps verwalten:** OK auf einer App lange drücken bzw. die `+`-Kachel am Ende des Grids wählen

## Changelog

### v3.8.14-ninja (versionCode 43)
- Darstellungsfix: Modus-Button kompakt einzeilig (`Modus: Scan-Empfehlungen (19)` usw., `singleLine` + `ellipsize="end"` auf beiden oberen Buttons), Text wird nicht mehr abgeschnitten; 4 überflüssige Strings entfernt (341/341 Unit-Tests, 0 Lint-Fehler)

### v3.8.13-ninja (versionCode 42)
- Neuer Button `Gerät scannen & optimieren` im Debloating-Assistenten: Offline-Scan aller aktiven System-Apps gegen 90 kuratierte Pakete + 8 Musterregeln (AirPlay/HomeKit, Alexa, Demo, Telemetrie, Druckdienste u. v. m.), Stufen `Sicher` (67) / `Optional` (23) mit Erklärung, Zusammenfassung mit Gerätename, 3 Modi, Kernschutz auf 38 Pakete erweitert; deaktivierte Zeilen bleiben zum Rückgängigmachen kurz stehen (341/341 Unit-Tests, 0 Lint-Fehler)

### v3.8.12-ninja (versionCode 41)
- Sofortiger Home-Rücksprung wie in v3.8.7-ninja: Der 2-Sekunden-`onStop`-Trim, `TRIM_MEMORY_UI_HIDDEN`, die `480×270`-Rückkehr-Vorschau und `DesignDecodeExecutor` sind wieder entfernt – Hintergrund und Apps bleiben bei normalen App-Wechseln im Speicher und sind beim Drücken der Home-Taste ohne Verzögerung sofort wieder da
- Beibehalten: flackerfreie Debloating-Liste (`setSupportsChangeAnimations(false)`), `eyeTracker.pauseAnimation()` in `onPause()`, kein `bitmap.recycle()` in `releaseAssets()` (HWUI-Absturzschutz) und `onLowMemory()` als Sicherheitsanker bei echter Speichernot (334/334 Unit-Tests, 0 Lint-Fehler)

### v3.8.11-ninja (versionCode 40)
- Versuch gegen den kurzen schwarzen Bildschirm und das Aufpoppen des Hintergrunds beim Zurückkehren nach mehr als 2 Sekunden im Hintergrund: winzige `480×270`-`RGB_565`-Rückkehr-Vorschau (ca. 253 KiB), kein Regen/Blitz/Spritzer über Schwarz, Soft-Trim (nur schwere Design-Bitmaps) vs. Hard-Trim (Dock, Pool, Glow, Vorschauen erst bei echtem Speicherdruck)
- Beim Test wirkte das Erscheinen von Hintergrund und Apps verzögert; mit v3.8.12-ninja wieder zurückgenommen

### v3.8.10-ninja (versionCode 39)
- Flackerfreie Debloating-Liste: `setSupportsChangeAnimations(false)` in `DebloatAssistantActivity` verhindert das kurze Aufblitzen einer Zeile beim Umschalten zwischen `Aktiv` und `Deaktiviert` (336/336 Unit-Tests, 0 Lint-Fehler)

### v3.8.9-ninja (versionCode 38)
- Volle Hintergrund-RAM-Freigabe nach 2 Sekunden (`releaseBackgroundMemory()`): Hintergrund-Bitmaps, App-Kacheln samt `RecyclerView`-Pool und Ambient-Glow werden freigegeben (ca. 80–90 MB beim 4K-Sturm); Rückkehr innerhalb von 2 Sekunden behält alles, echter Speicherdruck (`TRIM_MEMORY_UI_HIDDEN` wird über den 2-Sekunden-Timer geleitet, `shouldReleaseNow()`) oder `onLowMemory()` räumt sofort
- Asynchrones Nachladen: `StormLightningView` und `EyeTrackerView` dekodieren die `ARGB_8888`-Wallpaper über den gemeinsamen Hintergrund-Thread `DesignDecodeExecutor` mit Generations-Zähler – kein Blockieren des UI-Threads beim Zurückkehren auf Home, während des Ladens bleibt der Hintergrund dunkel (`#101419`)
- OOM-Fallback ohne Endlos-Retries, doppelte Release-Blöcke zusammengeführt (336/336 Unit-Tests, 0 Lint-Fehler)

### v3.8.8-ninja (versionCode 37)
- Sofortige Freigabe der Hintergrund-Bitmaps und Regen-Puffer, sobald eine andere App oder die TV-Einstellungen im Vollbild liegen (ca. 73,7 MB beim 4K-Assassin-Hintergrund, ca. 6,3 MB bei Ninja); App-Kacheln blieben zunächst im Speicher
- `onPause()` stoppt zusätzlich zur Sturm-Animation auch eine laufende Blick-Animation der Sharingan-Augen
- Bitmaps in `releaseAssets()` sauber entkoppelt statt hart recycelt (kein HWUI-RenderThread-Absturz beim schnellen Wechseln), Nachladen in voller `ARGB_8888`-Qualität (334/334 Unit-Tests, 0 Lint-Fehler)

### v3.8.7-ninja (versionCode 36)
- Launcher-Einstellungen im Stil von Living TV Fusion neu gegliedert: `AUSSEHEN` mit großer Vorschaukarte, die die Vollbild-Design-Galerie (`DesignPickerActivity`) für `Ninja (Sharingan)` und `Assassin's Creed` (4K Starkregen) öffnet; `LAYOUT & VERHALTEN`; eigener Bereich `SYSTEM & WERKZEUGE` für `Debloating (App-Assistent)` und `Werks-Launcher (Ohne PC)`
- Bereich `EFFEKTE` entfernt; `Uhr` entfernt (folgt automatisch der TV-Systemzeit) und `Übergang beim App-Start` entfernt
- `Design übernehmen` umbenannt in `Design-Auswahl zurücksetzen`, Erklärungstext darunter entfernt
- Vorschau-Bitmaps speicherschonend in `RGB_565` mit sauberem `recycle()`, OOM-Fallback bei der Sturm-Vorschau (334/334 Unit-Tests, 0 Lint-Fehler)

### v3.8.6-ninja (versionCode 35)
- Neuer Button `Rahmenfarbe` direkt unter `Erweiterte Effekte` mit Farbwahl-Dialog: `Weiß` (Standard), `Rot`, `Blau`, `Gelb`, `Lila`, `Grün` – kräftiger `2,5dp`-Rahmen über Dock, App-Raster und `+`-Kachel
- Bei `Animationen: Aus` entfällt der milchige Schleier auf der fokussierten App-Kachel komplett
- Rahmenfarbe wird nach dem Verschieben von Apps sauber wiederhergestellt (330/330 Unit-Tests, 0 Lint-Fehler)

### v3.8.5-ninja (versionCode 34)
- Debloating-Assistent: Deaktivieren / Wieder aktivieren direkt am TV ohne PC über lokales Loopback-ADB (`127.0.0.1:5555`), auch für geschützte System-Apps; feste Sicherheits-Schutzliste für systemkritische Pakete, App-Info als Fallback
- Gemeinsame ADB-Status-/Fehlerlogik in `LocalAdbUi`, speicherschonenderes Einlesen der App-Liste, gezielte Zeilen-Aktualisierung ohne Fokussprung (324/324 Unit-Tests, 0 Lint-Fehler)

### v3.8.4-ninja (versionCode 33)
- Redundante Einträge `TV-Systemeinstellungen` und `Standard-Startbildschirm wählen` aus den Launcher-Einstellungen entfernt (inkl. totem Code)

### v3.8.3-ninja (versionCode 32)
- Eigener Button `Launcher-Einstellungen` zwischen `WLAN` und `TV-Einstellungen` (vorher `Einstellungen`), kompaktes Top-Bar-Layout
- Langdruck-Menü auf dem Einstellungs-Button (`Modulkarten`, `Dock bearbeiten`, `Apps anordnen`) entfernt – App-Langdruckmenüs und `+`-Kachel bleiben
- Alter 720p-Assassin-Hintergrund entfernt; bestehende Auswahl wird automatisch auf die 4K-Starkregen-Version migriert

### v3.8.2-ninja (versionCode 31)
- Neuer 4K-Hintergrund **Assassin's Creed (Starkregen)** (`3840×2160`): Starkregen, Regenvorhänge, 118 Abperl-/Spritz-Effekte
- OOM-sicheres, auflösungsbegrenztes Dekodieren (`ARGB_8888`, auf 1080p-Geräten automatisch herunterskaliert, beim Wechsel sofort freigegeben) und keine Allokationen pro Frame

### v3.8.1-ninja (versionCode 30)
- **Werks-Launcher (Ohne PC):** Lokaler Loopback-ADB-Client (`127.0.0.1:5555`) direkt in den Launcher-Einstellungen zum Deaktivieren und Wiederaktivieren des Werks-Launchers ohne PC

### v3.8.0-ninja (versionCode 29)
- Optionaler App-Farbschein (`Ambient Glow`, standardmäßig aus), In-App-Debloating-Assistent ohne ADB, Entfernung von 24 visuellen Alt-Klassen sowie umfassende RAM- und Performance-Optimierungen

## Technische Eckdaten

| | |
|---|---|
| Paketname | `dev.nextechquantum.ninjatvhome` |
| Voraussetzung | Android TV 8.0+ (`minSdk 26`, `targetSdk 34`) |
| Version | `3.8.14-ninja` (versionCode 43) |
| Netzwerk | `android.permission.INTERNET` wird ausschließlich für lokales Loopback-ADB (`127.0.0.1:5555`) zum eigenen TV genutzt; keine Verbindung zu externen Servern oder ins Internet |
| Optimiert für | Geräte mit wenig RAM (z. B. Android TV 10 / 2 GB RAM) |

## Selbst bauen & installieren

```bash
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/<apk-datei>.apk
```

Signierschlüssel und `keystore.properties` werden nur lokal gehalten und sind nicht Teil des Repos (per `.gitignore` ausgeschlossen).

**Hinweis:** Auf vielen Android-TVs (z. B. Sony BRAVIA) lässt sich der Standard-Launcher nur fest setzen, wenn der Werks-Launcher deaktiviert wird – direkt am TV über `Werks-Launcher (Ohne PC)` oder alternativ per PC:

```bash
adb shell pm disable-user --user 0 com.google.android.tvlauncher
```

Rückgängig: `adb shell pm enable com.google.android.tvlauncher`

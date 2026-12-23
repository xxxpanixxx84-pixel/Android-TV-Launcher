# Android-TV-Launcher (Ninja TV Home)

Schlanker, werbefreier Launcher für Android TV auf Basis von **CleanYourTV** und **Ninja TV Home**. Baut keinerlei externe Verbindungen auf und skaliert automatisch für 720p-, 1080p- und 4K-TVs.

## Funktionen (v3.8.5-ninja)

- **Obere Leiste mit eigenen Buttons:** `Quellen` → `WLAN` → `Launcher-Einstellungen` → `TV-Einstellungen` – kompaktes Layout für 720p/1080p/4K ohne Überlappung mit Uhrzeit/Datum, dynamische D-Pad-Fokusketten
- **Hintergrund-Wechsler** (Launcher-Einstellungen):
  - `Ninja (Sharingan)` – animiertes Eye-Tracking
  - `Assassin's Creed` – native **4K (`3840×2160`) Starkregen-Szene** mit blutverschmiertem Dolch, 1.040 Tiefenregen-Tropfen + 14 driftenden diagonalen Regenvorhängen hinter der Skyline und 118 animierten Abperl-/Spritz-Effekten auf Anzug und Boden (`StormSplashAnchors`)
- **App-Farbschein (Ambient Glow)** – optional, in den Launcher-Einstellungen an-/ausschaltbar (Standard: Aus)
- **App-Verwaltung auf dem Startbildschirm** – Langdruck auf eine App: `Durch andere App ersetzen`, `Zum Dock hinzufügen`, `Verschieben`, `Entfernen`, `App-Info`; die `+`-Kachel am Ende des Grids fügt ausgeblendete oder installierte Apps wieder hinzu
- **Debloating-Assistent** (`Debloating (App-Assistent)`) – zeigt bekannte Bloatware (umschaltbar: alle System-Apps) mit Live-Status `Aktiv` / `Deaktiviert`; per OK lassen sich Apps – auch geschützte System-Apps, bei denen Android TV den Deaktivieren-Button ausblendet (z. B. Druck-Spooler) – direkt am TV ohne PC über lokales Loopback-ADB (`127.0.0.1:5555`) deaktivieren und wieder aktivieren. Systemkritische Pakete sind per Schutzliste gesperrt, `Android App-Info öffnen` bleibt als Fallback; USB-Debugging muss nur währenddessen an sein und kann danach wieder ausgeschaltet werden
- **Werks-Launcher (Ohne PC)** – integrierter, reiner Java-Localhost-ADB-Client (`127.0.0.1:5555`; `AdbCrypto`, `LocalAdbClient`, `StockLauncherActivity`) zeigt den Status des Werks-Launchers und deaktiviert (`pm disable-user --user 0`) bzw. aktiviert (`pm enable`) ihn direkt am TV. Voraussetzung: einmalig Entwickleroptionen + USB-/Netzwerk-Debugging einschalten und „Debugging zulassen?“ bestätigen. Danach kann USB-Debugging wieder ausgeschaltet werden – die Deaktivierung bleibt dauerhaft erhalten.

## Bedienung

- **Launcher-Einstellungen:** eigener Button `Launcher-Einstellungen` in der oberen Leiste
- **TV-Systemeinstellungen:** Button `TV-Einstellungen` in der oberen Leiste
- **Werks-Launcher deaktivieren/aktivieren:** Launcher-Einstellungen → `Werks-Launcher (Ohne PC)`. Tipp: Vor dem Deinstallieren von Ninja TV Home den Werks-Launcher dort wieder aktivieren.
- **Apps verwalten:** OK auf einer App lange drücken bzw. die `+`-Kachel am Ende des Grids wählen

## Changelog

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
| Version | `3.8.5-ninja` (versionCode 34) |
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

# Android-TV-Launcher (Ninja TV Home)

Schlanker, werbefreier Launcher für Android TV auf Basis von **CleanYourTV** und **Ninja TV Home**. Baut keinerlei externe Verbindungen auf und skaliert automatisch für 720p-, 1080p- und 4K-TVs.

## Funktionen (v3.8.1-ninja)

- **Hintergrund-Wechsler** (Launcher-Einstellungen):
  - `Ninja (Sharingan)` – animiertes Eye-Tracking
  - `Assassin's Creed` – 3D-Tiefenregen und rotes Wetterleuchten durch die Wolken bei Fernbedienungs-Eingaben
- **App-Farbschein (Ambient Glow)** – optional, in den Launcher-Einstellungen an-/ausschaltbar (Standard: Aus)
- **App-Verwaltung auf dem Startbildschirm** – Langdruck auf eine App: `Zum Dock hinzufügen`, `Verschieben`, `Entfernen`, `Info`; die `+`-Kachel am Ende des Grids fügt ausgeblendete oder installierte Apps wieder hinzu
- **Debloating-Assistent** (`Debloating (App-Assistent)`) – ohne ADB und ohne Root; zeigt bekannte Bloatware (umschaltbar: alle System-Apps) mit Live-Status `Aktiv` / `Deaktiviert` und öffnet per OK direkt die Android-App-Info zum Deaktivieren
- **Werks-Launcher (Ohne PC)** – in den Launcher-Einstellungen: integrierter, reiner Java-Localhost-ADB-Client (`127.0.0.1:5555`; `AdbCrypto`, `LocalAdbClient`, `StockLauncherActivity`) zeigt den Status des Werks-Launchers und deaktiviert (`pm disable-user --user 0`) bzw. aktiviert (`pm enable`) ihn direkt am TV – ohne PC. Voraussetzung: einmalig Entwickleroptionen + USB-/Netzwerk-Debugging einschalten und am TV „Debugging zulassen?“ bestätigen (am besten „Immer zulassen“)

## Bedienung

- **Launcher-Einstellungen:** OK auf dem Einstellungs-Symbol lange gedrückt halten
- **Werks-Launcher deaktivieren/aktivieren:** Launcher-Einstellungen → `Werks-Launcher (Ohne PC)`. Tipp: Vor dem Deinstallieren von Ninja TV Home den Werks-Launcher dort wieder aktivieren.
- **Apps verwalten:** OK auf einer App lange drücken bzw. die `+`-Kachel am Ende des Grids wählen

## Technische Eckdaten

| | |
|---|---|
| Paketname | `dev.nextechquantum.ninjatvhome` |
| Voraussetzung | Android TV 8.0+ (`minSdk 26`, `targetSdk 34`) |
| Version | `3.8.1-ninja` (versionCode 30) |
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

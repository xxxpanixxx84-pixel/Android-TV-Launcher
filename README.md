# Android-TV-Launcher (Ninja TV Home)

Schlanker, werbefreier Launcher für Android TV auf Basis von **CleanYourTV** und **Ninja TV Home**. Läuft zu 100 % offline (keine `INTERNET`-Berechtigung) und skaliert automatisch für 720p-, 1080p- und 4K-TVs.

## Funktionen (v3.8.0-ninja)

- **Hintergrund-Wechsler** (Launcher-Einstellungen):
  - `Ninja (Sharingan)` – animiertes Eye-Tracking
  - `Assassin's Creed` – 3D-Tiefenregen und rotes Wetterleuchten durch die Wolken bei Fernbedienungs-Eingaben
- **App-Farbschein (Ambient Glow)** – optional, in den Launcher-Einstellungen an-/ausschaltbar (Standard: Aus)
- **App-Verwaltung auf dem Startbildschirm** – Langdruck auf eine App: `Zum Dock hinzufügen`, `Verschieben`, `Entfernen`, `Info`; die `+`-Kachel am Ende des Grids fügt ausgeblendete oder installierte Apps wieder hinzu
- **Debloating-Assistent** (`Debloating (App-Assistent)`) – ohne ADB und ohne Root; zeigt bekannte Bloatware (umschaltbar: alle System-Apps) mit Live-Status `Aktiv` / `Deaktiviert` und öffnet per OK direkt die Android-App-Info zum Deaktivieren

## Bedienung

- **Launcher-Einstellungen:** OK auf dem Einstellungs-Symbol lange gedrückt halten
- **Apps verwalten:** OK auf einer App lange drücken bzw. die `+`-Kachel am Ende des Grids wählen

## Technische Eckdaten

| | |
|---|---|
| Paketname | `dev.nextechquantum.ninjatvhome` |
| Voraussetzung | Android TV 8.0+ (`minSdk 26`, `targetSdk 34`) |
| Version | `3.8.0-ninja` (versionCode 29) |
| Internet | keine `INTERNET`-Berechtigung |
| Optimiert für | Geräte mit wenig RAM (z. B. Android TV 10 / 2 GB RAM) |

## Selbst bauen & installieren

```bash
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/<apk-datei>.apk
```

Signierschlüssel und `keystore.properties` werden nur lokal gehalten und sind nicht Teil des Repos (per `.gitignore` ausgeschlossen).

**Hinweis:** Auf vielen Android-TVs (z. B. Sony BRAVIA) lässt sich der Standard-Launcher nur fest setzen, wenn der Werks-Launcher per ADB deaktiviert wird:

```bash
adb shell pm disable-user --user 0 com.google.android.tvlauncher
```

Rückgängig: `adb shell pm enable com.google.android.tvlauncher`

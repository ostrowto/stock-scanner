# Stock Scanner (Android) — Anleitung & Stock Market Tracker Integration

> 🌍 **Sprachen:** [English (README.md)](README.md) · [Polski (README.pl.md)](README.pl.md) · **Deutsch**
>
> **Verwandte Projekte:**
> - Hauptanwendung (Backend, Charts, C++20-Engines, Hub API v1): **[ostrowto/stock-market-tracker](https://github.com/ostrowto/stock-market-tracker)**
> - Android-App (CameraX + ML Kit OCR): **[ostrowto/stock-scanner](https://github.com/ostrowto/stock-scanner)**
> - Vorschau & API-Vertrag in der Web-App: `/investor/scanner` (erreichbar über `/investor`)

## 1. Wozu dient diese App?

Das manuelle Abtippen von Depotpositionen aus einer Broker-App (Ticker, Stückzahl inkl. Bruchteilen, Einstandspreis, Währung) ist langsam und fehleranfällig. **Stock Scanner** löst das in einem Schritt: **Depot auf dem ersten Telefon öffnen, Bildschirm mit der Kamera des zweiten Telefons scannen und Positionen in wenigen Sekunden in dein Stock Market Tracker Profil übernehmen**.

Jeder Benutzer (Slots **1–10**, PIN-geschützt) kann seine eigene Watchlist und Depotliste pflegen — ohne Bankpasswörter, ohne Broker-API-Keys und ohne mühsames Tippen.

## 2. Datenschutz & Sicherheit

- **100% lokales OCR (On-Device):** Die App nutzt **CameraX** und **Google ML Kit Text Recognition v2 (Latin)** direkt auf dem Gerät. Keine Fotos oder Kamerabilder **verlassen das Smartphone oder gelangen in eine Cloud bzw. auf einen Server**.
- **Nur geprüfte Daten werden gesendet:** Der Server erhält ausschließlich freigegebenes JSON (`symbol`, `broker`, `shares`, `avg_cost`, `currency`).
- **Prüfung vor dem Speichern:** Smartphone-Displays können spiegeln oder Moiré-Muster zeigen. Deshalb kannst du jede erkannte Position im Tab **Positionen** prüfen und korrigieren (inkl. Roh-OCR-Vorschau).
- **Lokaler Offline-Modus:** Das Scannen lässt sich komplett offline ohne Server-Login testen.

## 3. Unterstützte Broker

Dank der modularen Parser-Architektur (`BrokerParser` + `BrokerRegistry`) bringt die App ab Werk **5 Modi** mit:

1. **Revolut** — Bruchstücke und Währungen (z. B. `0.54321 AAPL`, `1.25 pcs NVDA`, `$189.40`).
2. **Trading 212** — `shares`-/Anteile-Layouts und Durchschnittskurs (`Avg $214.48`).
3. **XTB (xStation)** — Suffix-Normalisierung (`AAPL.US` → `AAPL`, `CDR.PL` → `CDR`, `SAP.DE` → `SAP`), Volumen und Eröffnungskurs.
4. **Saxo Bank (SaxoInvestor / SaxoTraderGO)** — Börsencode mit Doppelpunkt (`AAPL:xnas`, `SAP:xetr`, `CDR:xwar`, `NOVOb:xcse`), Labels `Qty` / `Liczba` / `Open` sowie `USD`, `EUR`, `PLN`, `GBP`, `DKK`, `SEK`, `NOK`, `CHF`.
5. **Universal (Fallback)** — Heuristik für weitere Broker (DEGIRO, Trade Republic, eToro, IBKR, mBank, DM BOŚ).

Ein weiterer Broker erfordert nur eine kleine Kotlin-Parser-Datei und einen Eintrag in `BrokerRegistry` (das Backend unterstützt bereits **34 Broker**).

## 4. Bereit für den zentralen Hub API v1 Server

Die Architektur erlaubt es, eine zentrale **Stock Market Tracker**-Instanz als **Hub-Server** zu betreiben, der Kurse, C++20-Muster und künftige News-Feeds an alle Begleit-Apps liefert. In **Stock Scanner** genügt es, im Tab **Hub / Profil** eine einzige Server-URL anzupassen — etwa von einer LAN-Adresse (`http://192.168.x.x:5050`) auf eine künftige Domain `https://...`.

Verwendete Endpunkte:
- `GET /api/v1/hub/info` — Client-Autokonfiguration, API-Version und `news_feed`-Status.
- `GET /api/v1/hub/brokers` — Liste der 34 unterstützten Broker.
- `POST /api/auth/login` — Profil-Login (Auswahl über Name/E-Mail oder Slot `1–10` + PIN).
- `POST /api/investor/positions/batch` — Sammelspeicherung mit Ticker-, Suffix- und ISIN-Abgleich.

## 5. Schritt-für-Schritt-Start

1. **APK installieren** (Android 8.0 / API 26+; getestet auf Samsung Galaxy S20 FE und Nothing Phone (2a)) und Kameraberechtigung erteilen.
2. **Mit Server verbinden (optional):** Im Tab **Hub / Profil** die Server-URL eingeben und **Verbinden / Aktualisieren** tippen.
3. **Anmelden:** Profil per Name/E-Mail oder Slot (`1–10`) wählen und PIN (4–12 Ziffern) eingeben oder **Kamerascanner testen (lokaler Modus)** wählen.
4. **Scannen:** Im Tab **Scanner** den Broker wählen, auf das zweite Telefon zielen (Taschenlampe hilft) und **Scannen** tippen. Mehrere Seiten können nacheinander gescannt werden — Duplikate (`Ticker + Broker`) werden automatisch zusammengeführt. Screenshots aus der Galerie lassen sich über **Screenshot** laden.
5. **Prüfen & speichern:** Nach jedem Scan zeigt die App einen **farbcodierten Bericht pro Position** (grün = hinzugefügt, bernsteinfarben = Duplikat / Warnung / 0 Treffer inkl. 3 OCR-Zeilen, rot = Fehler). Im Tab **Positionen** gibt es ein **Scan- & Speicherprotokoll** mit Zeitstempel und Serverstatus, automatische **Ticker-Duplikaterkennung** inkl. **Duplikate entfernen** sowie die Login-Statusleiste. Werte bei Bedarf korrigieren (Komma `,` und Punkt `.` werden akzeptiert) und **In DB speichern** tippen (beim ersten Speichern den Bildungshinweis bestätigen). **Datenschutz:** Liste und Protokoll bleiben ausschließlich lokal im App-Speicher — nichts landet auf GitHub oder in Server-Logs.

## 6. Testmatrix (Windows · Samsung · Nothing · GitHub CI)

| Plattform / Gerät | Umgebung | Testumfang | Status | Hinweise |
| --- | --- | --- | :---: | --- |
| **Windows (Host-PC)** | Windows · Python 3.13 · MySQL 8 | Hub API v1 Backend (`/api/v1/hub/*`, `/api/investor/positions/batch`), `smoke_test.py` | ✅ OK | Automatische Umstellung manueller Positionen auf Live-Yahoo-Daten |
| **Samsung Galaxy S20 FE** (`SM-G781B`) | Android 13 (API 33) | Build & Install APK (`8321e66`), Kamera-OCR, Login & Bestätigungskarten | ✅ OK | Stabiles Scannen und Speichern |
| **Nothing Phone (2a)** (`A142`) | Android (ADB `00060141T001506`) | Build & Install APK (`e0b4ffa`) + `:stockscanner:testDebugUnitTest` (14/14) | ✅ OK | Name/E-Mail-Login, Sync gespeicherter Positionen, Komma & Punkt |
| **GitHub Actions CI** | Ubuntu Latest · `mysql:8.0` | Backend-Integrationstests (`stock-market-tracker`) | ✅ OK | Läuft bei jedem Push/PR |

## 7. Fertige Pakete & APK erhalten

Die GitHub-Repositories **enthalten keine** privaten `.env`-Dateien, Passwörter, Datenbanken oder vorkompilierten Binärdateien (`.exe` / `.apk`).

- **Für ein fertiges Serverpaket oder die Datei `StockScanner.apk` wende dich bitte direkt an den Projektautor (`ostrowto`).**
- Entwickler können den vollständigen Quellcode beider Repositories (**MIT**-Lizenz) herunterladen und selbst in Android Studio sowie über `start.bat` / Docker bauen.

## 8. Haftungsausschluss

Beide Projekte dienen ausschließlich **Bildungszwecken und dem privaten Portfolio-Tracking**. Sie stellen keine Anlage- oder Finanzberatung dar und sind keine offiziellen Produkte der genannten Broker (Revolut, Trading 212, XTB, Saxo Bank werden rein informativ erwähnt).

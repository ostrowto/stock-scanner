# Stock Scanner (Android) — Guide & Stock Market Tracker Integration

> 🌍 **Languages:** **English** *(Primary)* · [Polski (README.pl.md)](README.pl.md) · [Deutsch (README.de.md)](README.de.md)
>
> **Related projects:**
> - Main platform (backend, charts, C++20 engines, Hub API v1): **[ostrowto/stock-market-tracker](https://github.com/ostrowto/stock-market-tracker)**
> - Android mobile app (CameraX + ML Kit OCR): **[ostrowto/stock-scanner](https://github.com/ostrowto/stock-scanner)**
> - In-app preview & API contract: `/investor/scanner` (accessible from `/investor`)

## 1. What does this app do?

Manually retyping stock positions from a broker's mobile app (ticker, fractional share count, average cost, currency) is slow and error-prone. **Stock Scanner** solves this in one step: **open your portfolio on one phone, point a second phone's camera at the screen, and import the positions into your Stock Market Tracker profile in seconds**.

Each user profile (slots **1–10**, PIN-protected) can quickly build its own holdings list — without sharing banking passwords, without broker API keys, and without tedious manual typing.

## 2. Privacy & Security

- **100% on-device OCR:** the app uses **CameraX** and **Google ML Kit Text Recognition v2 (Latin)** directly on your Android device. No photos or camera frames **ever leave your phone or get uploaded to the cloud or server**.
- **Only verified JSON is sent:** the server receives strictly the positions you approve (`symbol`, `broker`, `shares`, `avg_cost`, `currency`).
- **Review before saving:** phone screens can have glare or moiré patterns, so every position can be checked and edited in the **Positions** tab before saving (including a raw OCR preview).
- **Offline local mode:** scanning can be tested completely offline without signing in to a server.

## 3. Supported Brokers

Thanks to a pluggable parser architecture (`BrokerParser` + `BrokerRegistry`), the app ships with **5 built-in modes**:

1. **Revolut** — fractional shares and currencies (e.g., `0.54321 AAPL`, `1.25 pcs NVDA`, `$189.40`).
2. **Trading 212** — `shares` / `udziałów` layouts and average price (`Avg $214.48`).
3. **XTB (xStation)** — suffix normalization (`AAPL.US` → `AAPL`, `CDR.PL` → `CDR`, `SAP.DE` → `SAP`), volume, and open price.
4. **Saxo Bank (SaxoInvestor / SaxoTraderGO)** — colon-delimited exchange codes (`AAPL:xnas`, `SAP:xetr`, `CDR:xwar`, `NOVOb:xcse`), `Qty` / `Liczba` / `Open` labels, and `USD`, `EUR`, `PLN`, `GBP`, `DKK`, `SEK`, `NOK`, `CHF` currencies.
5. **Universal (fallback)** — heuristic parser for other brokers (DEGIRO, Trade Republic, eToro, IBKR, mBank, DM BOŚ).

Adding another broker only requires a small Kotlin parser file and a registration entry in `BrokerRegistry` (the backend already supports **34 brokers**).

## 4. Central Hub API v1 Readiness

The architecture allows a single main **Stock Market Tracker** instance to act as a **central hub server** feeding quotes, C++20 patterns, and future news feeds to all companion apps. In **Stock Scanner**, simply change the server URL field in the **Hub / Profile** tab — for example from a local LAN address (`http://192.168.x.x:5050`) to your future `https://...` domain.

Endpoints used:
- `GET /api/v1/hub/info` — client auto-configuration, API version, and `news_feed` status.
- `GET /api/v1/hub/brokers` — list of 34 supported brokers.
- `POST /api/auth/login` — profile login (slot `1–10` + PIN, or name/email lookup).
- `POST /api/investor/positions/batch` — batch save with ticker, suffix, and ISIN matching.

## 5. Step-by-Step Quick Start

1. **Install the APK** (Android 8.0 / API 26+; verified on Samsung Galaxy S20 FE and Nothing Phone (2a)) and grant Camera permission.
2. **Connect to a server (optional):** in the **Hub / Profile** tab, enter your server URL and tap **Connect / Refresh**.
3. **Sign in:** choose your profile by name/email or slot (`1–10`) and enter your PIN (4–12 digits), or tap **Test Camera Scanner (Local Mode)**.
4. **Scan:** in the **Scanner** tab, pick your broker, aim at the second phone (the flashlight toggle helps), and tap **Scan**. You can scroll and scan multiple screens — duplicates (`ticker + broker`) merge automatically. You can also import a gallery screenshot using the **Screenshot** button.
5. **Review & save:** after each scan, the app shows a **color-coded report for every parsed position** (green = added, amber = duplicate / warning / 0 positions with a 3-line OCR snippet, red = error). In the **Positions** tab you'll find a **Scan & Save Log** with timestamps and server statuses, automatic **ticker duplicate detection** with a **Remove duplicates** button, and a login status bar. Fix any values (both comma `,` and dot `.` decimals are accepted) and tap **Save to DB** (on first save, accept the educational disclaimer). **Privacy:** your scanned list and log live strictly in local app memory — nothing is uploaded to GitHub or server logs.

## 6. Test Matrix (Windows · Samsung · Nothing · GitHub CI)

| Platform / Device | Environment | Test Scope | Status | Notes |
| --- | --- | --- | :---: | --- |
| **Windows (host PC)** | Windows · Python 3.13 · MySQL 8 | Hub API v1 backend (`/api/v1/hub/*`, `/api/investor/positions/batch`), `smoke_test.py` | ✅ OK | Auto-upgrades manual positions to live Yahoo feeds |
| **Samsung Galaxy S20 FE** (`SM-G781B`) | Android 13 (API 33) | Build & install APK (`8321e66`), camera OCR, login & confirmation cards | ✅ OK | Stable scanning and DB save |
| **Nothing Phone (2a)** (`A142`) | Android (ADB `00060141T001506`) | Build & install APK (`e0b4ffa`) + `:stockscanner:testDebugUnitTest` (14/14) | ✅ OK | Name/email login, saved position sync, comma & dot decimals |
| **GitHub Actions CI** | Ubuntu Latest · `mysql:8.0` | Backend integration tests (`stock-market-tracker`) | ✅ OK | Runs on every push/PR |

## 7. Getting Ready-to-Install Packages & APK

GitHub repositories **do not contain** private `.env` files, passwords, databases, or prebuilt binaries (`.exe` / `.apk`).

- **To request a ready-to-install server bundle or `StockScanner.apk`, contact the project author (`ostrowto`) directly.**
- Developers can clone the full source code of both repositories (**MIT** license) and build locally in Android Studio and via `start.bat` / Docker.

## 8. Disclaimer

Both projects are strictly for **educational purposes and personal portfolio tracking**. They do not constitute financial or investment advice and are not official products of the brokers listed above (Revolut, Trading 212, XTB, and Saxo Bank are mentioned for informational purposes only).

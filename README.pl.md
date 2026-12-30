# Stock Scanner (Android) — instrukcja i integracja ze Stock Market Tracker

> 🌍 **Języki:** [English (README.md)](README.md) · **Polski** · [Deutsch (README.de.md)](README.de.md)
>
> **Powiązane projekty:**
> - Aplikacja główna (backend, wykresy, C++20, Hub API v1): **[ostrowto/stock-market-tracker](https://github.com/ostrowto/stock-market-tracker)**
> - Aplikacja mobilna Android (CameraX + ML Kit OCR): **[ostrowto/stock-scanner](https://github.com/ostrowto/stock-scanner)**
> - Podgląd i kontrakt API w aplikacji webowej: `/investor/scanner` (wejście z `/investor`)

## 1. Po co jest ta aplikacja?

Ręczne przepisywanie pozycji giełdowych z telefonu brokera (ticker, ułamkowa liczba akcji, średnia cena, waluta) jest wolne i podatne na błędy. **Stock Scanner** rozwiązuje ten problem jednym ruchem: **otwierasz portfel na pierwszym telefonie, skanujesz ekran kamerą drugiego telefonu i w kilka sekund przenosisz pozycje do swojego profilu w Stock Market Tracker**.

Każdy użytkownik systemu (sloty **1–10** chronione PIN-em) może szybko zbudować własną listę akcji i udziałów — bez podpinania haseł bankowych, bez kluczy API brokerów i bez żmudnego wpisywania ręcznego.

## 2. Prywatność i bezpieczeństwo

- **OCR w 100% lokalny (on-device):** aplikacja korzysta z **CameraX** i **Google ML Kit Text Recognition v2 (Latin)** bezpośrednio na urządzeniu. Żadne zdjęcia ani klatki z kamery **nie trafiają do chmury ani na serwer**.
- **Wysyłka tylko gotowych danych:** na serwer trafia wyłącznie JSON z zatwierdzonymi pozycjami (`symbol`, `broker`, `shares`, `avg_cost`, `currency`).
- **Weryfikacja przed zapisem:** ekrany telefonów miewają odblaski i morę, dlatego przed wysłaniem do bazy każdą pozycję widzisz i możesz poprawić w zakładce **Pozycje** (dostępny jest też podgląd surowego OCR).
- **Tryb lokalny:** skanowanie można przetestować całkowicie offline, bez logowania do serwera.

## 3. Obsługiwani brokerzy

Dzięki architekturze wtyczkowej (`BrokerParser` + `BrokerRegistry`) aplikacja obsługuje na start **5 trybów**:

1. **Revolut** — ułamkowe akcje i waluty (np. `0.54321 AAPL`, `1.25 szt. NVDA`, `$189.40`).
2. **Trading 212** — układy `shares` / `udziałów` i średnia cena (`Avg $214.48`).
3. **XTB (xStation)** — normalizacja sufiksów (`AAPL.US` → `AAPL`, `CDR.PL` → `CDR`, `SAP.DE` → `SAP`), wolumen i cena otwarcia.
4. **Saxo Bank (SaxoInvestor / SaxoTraderGO)** — format z kodem giełdy po dwukropku (`AAPL:xnas`, `SAP:xetr`, `CDR:xwar`, `NOVOb:xcse`), etykiety `Qty` / `Liczba` / `Open` i waluty `USD`, `EUR`, `PLN`, `GBP`, `DKK`, `SEK`, `NOK`, `CHF`.
5. **Uniwersalny (fallback)** — heurystyka dla innych brokerów (DEGIRO, Trade Republic, eToro, IBKR, mBank, DM BOŚ).

Dołożenie kolejnego brokera to tylko jeden mały plik parsera w Kotlinie i wpis w `BrokerRegistry` (backend obsługuje już **34 brokerów**).

## 4. Gotowość pod centralny serwer Hub API v1

Architektura zakłada, że jedna główna instancja **Stock Market Tracker** może docelowo działać jako **publiczny centralny serwer** karmiący danymi, formacjami C++20 i przyszłym strumieniem newsów wszystkie aplikacje klienckie. W **Stock Scannerze** wystarczy zmienić jedno pole adresu serwera w zakładce **Hub / Profil** — np. z testowego LAN (`http://192.168.x.x:5050`) na przyszłą domenę `https://...`.

Wykorzystywane endpointy:
- `GET /api/v1/hub/info` — autokonfiguracja klienta, wersja API i status `news_feed`.
- `GET /api/v1/hub/brokers` — lista 34 brokerów.
- `POST /api/auth/login` — logowanie profilem (wybór po nazwie/e-mailu lub slocie `1–10` + PIN).
- `POST /api/investor/positions/batch` — zbiorczy zapis z dopasowaniem tickerów, sufiksów i ISIN.

## 5. Jak uruchomić krok po kroku?

1. **Zainstaluj APK** (Android 8.0 / API 26+; sprawdzone na Samsung Galaxy S20 FE i Nothing Phone (2a)) i przyznaj uprawnienie do kamery.
2. **Połącz z serwerem (opcjonalnie):** w zakładce **Hub / Profil** wpisz adres serwera i naciśnij **Połącz / Odśwież**.
3. **Zaloguj się:** wybierz profil po nazwie/e-mailu lub slocie (`1–10`) i podaj PIN (4–12 cyfr) albo kliknij **Przetestuj skaner kamerą (tryb lokalny)**.
4. **Skanuj:** w zakładce **Skaner** wybierz brokera, wyceluj w drugi telefon (pomaga latarka) i kliknij **Skanuj**. Możesz przewijać listę i doskanować kolejne ekrany — duplikaty (`ticker + broker`) łączą się automatycznie. Screenshot z galerii wczytasz przyciskiem **Zrzut**.
5. **Sprawdź i zapisz:** po każdym skanie aplikacja wyświetla **kolorowy raport każdej odczytanej pozycji** (zielony = dodano, bursztynowy = duplikat / ostrzeżenie / 0 pozycji z podglądem 3 linii OCR, czerwony = błąd). W zakładce **Pozycje** znajdziesz **Dziennik skanowania i zapisu** z godziną i statusem każdej pozycji z serwera, automatyczne **wykrywanie duplikatów tickerów** z przyciskiem **Usuń duplikaty** oraz pasek logowania. Popraw ewentualne liczby (akceptuje przecinek `,` i kropkę `.`) i kliknij **Zapisz do bazy** (przy pierwszym zapisie zaakceptuj zastrzeżenie edukacyjne). **Prywatność:** zeskanowana lista i dziennik działają wyłącznie lokalnie w pamięci aplikacji — nic nie trafia na GitHuba ani do logów.

## 6. Tabela testów (Windows · Samsung · Nothing · GitHub CI)

| Platforma / Urządzenie | Środowisko | Zakres testów | Status | Uwagi |
| --- | --- | --- | :---: | --- |
| **Windows (host PC)** | Windows · Python 3.13 · MySQL 8 | Backend Hub API v1 (`/api/v1/hub/*`, `/api/investor/positions/batch`), `smoke_test.py` | ✅ OK | Automatyczna aktualizacja pozycji do live Yahoo |
| **Samsung Galaxy S20 FE** (`SM-G781B`) | Android 13 (API 33) | Build & install APK (`8321e66`), OCR kamerą, logowanie i karty potwierdzenia | ✅ OK | Stabilne skanowanie i zapis |
| **Nothing Phone (2a)** (`A142`) | Android (ADB `00060141T001506`) | Build & install APK (`e0b4ffa`) + `:stockscanner:testDebugUnitTest` (14/14) | ✅ OK | Logowanie po nazwie/e-mailu, sync zapisanych pozycji, przecinek i kropka |
| **GitHub Actions CI** | Ubuntu Latest · `mysql:8.0` | Testy integracyjne backendu (`stock-market-tracker`) | ✅ OK | Uruchamiane przy każdym push/PR |

## 7. Jak zdobyć gotowe paczki i APK?

Repozytoria GitHub **nie zawierają** prywatnych plików `.env`, haseł, baz danych ani gotowych binarek (`.exe` / `.apk`).

- **Aby otrzymać gotową paczkę testową serwera lub plik `StockScanner.apk`, napisz bezpośrednio do autora projektu (`ostrowto`).**
- Programiści mogą pobrać pełny kod źródłowy obu repozytoriów (licencja **MIT**) i zbudować aplikacje samodzielnie w Android Studio oraz przez `start.bat` / Docker.

## 8. Zastrzeżenie

Oba projekty służą wyłącznie celom **edukacyjnym i prywatnemu śledzeniu portfela**. Nie stanowią doradztwa inwestycyjnego ani oficjalnego produktu wymienionych brokerów (nazwy Revolut, Trading 212, XTB, Saxo Bank użyto wyłącznie informacyjnie).

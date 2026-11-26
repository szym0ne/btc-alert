# BTC Alert (Android)

Aplikacja śledzi cenę Bitcoina i wysyła powiadomienie, gdy cena spadnie do
ustawionego minimum lub wzrośnie do maksimum. Dostępna po polsku i po angielsku.

## Wersje

Aktualna wersja: **1.0** (26.11.2026). Historia zmian: [CHANGELOG.md](CHANGELOG.md).

- Kod każdej wersji jest oznaczony w Git tagiem, np. `v1.0`.
  Podgląd wersji 1.0: `git checkout v1.0`. Zmiany od wersji 1.0 na osobnej gałęzi:
  `git switch -c poprawki-1.0 v1.0`.
- Pliki APK wydanych wersji są w folderze `releases/`, np. `BTC-Alert-v1.0.apk`, razem
  z kopią kodu (`BTC-Alert-v1.0-source.zip`).
- Każda kolejna wersja dostaje wyższy `versionCode` i `versionName` w `app/build.gradle.kts`
  (następna: 2 i 1.1). Zainstalowaną wersję widać w telefonie w Ustawieniach → Aplikacje → BTC Alert.

## Tryby sprawdzania ceny

Użytkownik wybiera częstotliwość w ustawieniu „Sprawdzanie ceny”:

| Tryb | Jak działa | Bateria | Opóźnienie alertu |
|---|---|---|---|
| **Na żywo (WebSocket)** – domyślny | Stałe połączenie z Binance, cena ok. co 1 s. | większe zużycie | ok. 1 s |
| **Co minutę, co 5, 10, 30 minut, co godzinę, co 2, 4, 8 godzin, raz na dobę** | Alarm budzi aplikację, jedno zapytanie REST, aplikacja znowu usypia. | mniejsze zużycie | do wybranego interwału |

Tryby okresowe korzystają z `AlarmManager` (alarmy „WAKEUP”, działają też w trybie Doze).
Zwykłe timery w aplikacji zatrzymują się, gdy telefon głęboko śpi, więc nie nadają się do tego.
Dokładne alarmy wymagają uprawnienia **„Alarmy i przypomnienia”**. Od Androida 14 jest ono
domyślnie wyłączone, dlatego włącza się je w kreatorze. Bez niego aplikacja używa alarmów
niedokładnych i Android może opóźniać sprawdzenia.

## Stałe powiadomienie „BTC Alert aktywny”

Gdy monitoring jest włączony, w każdym trybie widać ciche powiadomienie, bez dźwięku i wibracji:

```
BTC Alert aktywny
BTC: 385 412,35 PLN · Na żywo (ok. co 1 s)
min 350 000,00 PLN · max 400 000,00 PLN
```

```
BTC Alert aktywny
BTC: 385 412,35 PLN · Co 5 minut
Ostatnie sprawdzenie 14:05 · następne ok. 14:10
min 350 000,00 PLN · max 400 000,00 PLN
```

- W trybie na żywo należy do usługi działającej w tle i odświeża się co ok. 15 s. W trybach
  okresowych to zwykłe powiadomienie, odświeżane po każdym sprawdzeniu.
- Przycisk „Zatrzymaj” wyłącza monitoring w każdym trybie, a powiadomienie wtedy znika.
- Od Androida 14 każde powiadomienie da się przesunąć. Dopóki monitoring działa, aplikacja
  od razu pokazuje je ponownie.
- Po restarcie telefonu pojawia się znowu razem ze wznowieniem monitoringu.

Powiadomienie można wyłączyć przełącznikiem „Stałe powiadomienie” na ekranie głównym:
- **Tryby okresowe:** powiadomienia nie ma wcale.
- **Tryb na żywo:** Android wymaga powiadomienia od usługi, która stale działa w tle, i nie
  pozwala aplikacji samej go ukryć ani zminimalizować. Gdy ustawienie jest wyłączone,
  powiadomienie po przesunięciu już nie wraca. Zminimalizować je można w ustawieniach
  powiadomień Androida (przycisk „Ustawienia powiadomienia”).
- Alerty o cenie działają tak samo niezależnie od tego ustawienia.

## Źródła ceny

1. **Binance WebSocket** (tryb na żywo): jedno połączenie, dwa strumienie naraz,
   `btcusdt@miniTicker` (cena w USD) i `btceur@miniTicker` (cena w EUR).
2. **Binance REST** (tryby okresowe i zapas, gdy WebSocket jest rozłączony): jedno zapytanie
   o obie pary, `GET /api/v3/ticker/price?symbols=["BTCUSDT","BTCEUR"]`. Po błędzie aplikacja
   próbuje serwera `data-api.binance.vision`, który udostępnia tylko dane rynkowe, a potem
   samej pary BTC/USDT.
3. **CoinGecko** (ostatnia deska ratunku): cena w USD i EUR.

Binance podaje cenę w dolarach w parze **BTC/USDT**. USDT to stablecoin powiązany z dolarem
(≈ 1 USD), dlatego aplikacja traktuje tę cenę jako cenę w USD.

## Waluty: USD, EUR i PLN

| Waluta | Skąd cena |
|---|---|
| USD | Binance BTC/USDT (zapas: CoinGecko BTC/USD) |
| EUR | Binance BTC/EUR, bez przeliczania (zapas: CoinGecko, a gdy i tego brak – przeliczenie z USD po kursie NBP) |
| PLN | Zawsze przeliczenie z USD po kursie NBP |

Pod ceną w karcie „Aktualna cena” widać, skąd pochodzi:

```
Źródło: Binance BTC/USDT (REST) · 14:05:12
```

```
Na podstawie BTC/USDT z Binance WebSocket · 14:05:12
przeliczone po kursie NBP (2026-11-25): 1 USD = 3,6512 PLN
```

### Przeliczanie przez kurs NBP

Cena w PLN (i w EUR tylko w zapasie) jest obliczana z ceny w USD po **średnim kursie NBP (tabela A)**:

```
cena_PLN = cena_USD × kurs_USD/PLN
cena_EUR = cena_USD × kurs_USD/PLN ÷ kurs_EUR/PLN
```

- Źródło: darmowe API Narodowego Banku Polskiego, bez klucza:
  `https://api.nbp.pl/api/exchangerates/tables/A/?format=json`
  (pole `rates[].mid` dla kodów `USD` i `EUR`, data tabeli w `effectiveDate`).
- NBP publikuje tabelę A **w dni robocze, ok. 12:00**. W weekendy i święta API zwraca
  ostatnią opublikowaną tabelę, więc używany jest kurs z ostatniego dnia roboczego.
- Aplikacja pobiera kurs **najwyżej raz na godzinę** i zapamiętuje go. Gdy NBP jest chwilowo
  niedostępne, używa ostatniego zapamiętanego kursu.
- Jeśli kursu nie ma wcale (pierwsze uruchomienie bez dostępu do NBP), cena w PLN/EUR nie jest
  wyświetlana, a alerty dla PLN/EUR są wstrzymane do czasu pobrania kursu. Aplikacja nie
  porównuje progów w PLN z ceną w USD.
- Przy cenie przeliczonej widać użyty kurs i datę tabeli. Dla EUR jest to kurs krzyżowy
  z tabeli NBP (USD/PLN ÷ EUR/PLN), np. `1 USD = 0,9123 EUR`.
- Kliknięcie waluty (USD / EUR / PLN) od razu zmienia „Aktualną cenę”, jeszcze przed
  zapisaniem. Progi alertów przechodzą na nową walutę dopiero po „Zapisz”.
- Kurs średni NBP to kurs referencyjny, a nie kurs, po którym realnie wymienisz pieniądze.
  Cena w PLN jest więc przybliżeniem ceny rynkowej.

## Ponowne łączenie (tryb na żywo)

Logika jest w `BinanceLiveFeed.kt`:

| Sytuacja | Reakcja |
|---|---|
| **Zmiana sieci** (Wi-Fi ↔ LTE) | System zgłasza nową sieć domyślną (`NetworkCallback.onAvailable`), więc aplikacja łączy się od razu. |
| **Brak zasięgu** (np. winda) | `onLost`: aplikacja przestaje próbować i czeka. Gdy sieć wróci, łączy się od razu. |
| **„Martwe” połączenie** (brak danych przez 30 s) | Strażnik danych zamyka połączenie i łączy ponownie. |
| **Błąd / rozłączenie przez serwer** | Ponowna próba z rosnącym opóźnieniem: 1 s, 2 s, 4 s … maks. 60 s, z losowym rozrzutem. Kolejne próby trafiają na zmianę do serwera głównego i zapasowego. |
| **Limit 24 h Binance** | Binance zamyka każde połączenie po 24 h. Aplikacja łączy się ponownie sama po 23 h 50 min. Jeśli Binance rozłączy wcześniej, działa zwykła ścieżka ponownego łączenia. |
| **WebSocket nie działa dłużej niż 10 s** | Zapasowo cena co 30 s przez REST, więc alerty działają dalej. |
| **Telefon głęboko śpi / system zamknął usługę** | Alarm-strażnik co 15 min sprawdza stan, wznawia usługę albo przynajmniej sprawdza cenę przez REST. |

Licznik prób zeruje się dopiero po otrzymaniu pierwszych danych, a nie po samym otwarciu połączenia.
Dzięki temu aplikacja nie wpadnie w pętlę szybkich ponownych połączeń. Binance ogranicza
liczbę nowych połączeń do 300 na 5 minut z jednego IP.

## Alerty

- Alert wysyłany jest raz po przekroczeniu progu. Ponownie „uzbraja się”, gdy cena wróci do
  zakresu o co najmniej 0,5%, albo po zapisaniu nowych progów. Dzięki temu wahania ceny wokół
  progu nie powodują serii powiadomień.
- Po otwarciu aplikacji pola min i max służą tylko do podglądu. Kursor i klawiatura
  pojawiają się po kliknięciu w pole i znikają po „Zapisz”, „Gotowe” na klawiaturze albo
  dotknięciu poza polem.
- W polach z kwotą separatory tysięcy pojawiają się same w trakcie pisania: po polsku
  `1 000 000` i `96 412,50`, po angielsku `1,000,000` i `96,412.50`. Zapisywana jest sama
  liczba, a wklejona kwota z innymi separatorami (np. `96,412.50`) też zostanie rozpoznana.

## Wygląd

Ustawienie „Wygląd”: Systemowy (jak w telefonie, domyślnie), Jasny albo Ciemny. Na Androidzie
12+ tryb jest ustawiany w systemie dla tej aplikacji, a na starszych aplikacja ustawia go sama.
Dzięki temu okno już przy otwieraniu ma właściwe tło, bez białego błysku.

## Języki

- Polski (`res/values-pl/strings.xml`) i angielski (`res/values/strings.xml`, domyślny).
- Język wybiera się w pierwszym kroku kreatora, a później w ustawieniu „Język” na ekranie
  głównym: Polski, English albo Systemowy. Systemowy oznacza język telefonu, jeśli to polski
  lub angielski, a w przeciwnym razie angielski.
- Android 13+: wybór działa przez systemowy mechanizm języka aplikacji. Ten sam wybór jest w
  Ustawieniach → Aplikacje → BTC Alert → Język.

## Kreator uprawnień (pierwsze uruchomienie)

Kolejno: język → powitanie → powiadomienia → działanie w tle bez ograniczeń → alarmy
i przypomnienia (tylko gdy system wymaga zgody) → ustawienie producenta telefonu (tylko marki
niżej). Jeśli czegoś brakuje, ekran główny pokazuje ostrzeżenie z przyciskiem „Napraw”.

Ustawienia producentów, bez których system zamyka aplikacje w tle:

| Marka | Ustawienie | Instrukcja |
|---|---|---|
| Xiaomi, Redmi, POCO | Autostart | [dontkillmyapp.com/xiaomi](https://dontkillmyapp.com/xiaomi) |
| Huawei, Honor | Uruchamianie aplikacji | [dontkillmyapp.com/huawei](https://dontkillmyapp.com/huawei) |
| Oppo, Realme, OnePlus | Autostart | [oppo](https://dontkillmyapp.com/oppo), [realme](https://dontkillmyapp.com/realme), [oneplus](https://dontkillmyapp.com/oneplus) |
| Vivo | Autostart w tle | [dontkillmyapp.com/vivo](https://dontkillmyapp.com/vivo) |
| Samsung | Aplikacje nigdy nieusypiane | [dontkillmyapp.com/samsung](https://dontkillmyapp.com/samsung) |

Przycisk „Otwórz ustawienia” próbuje otworzyć właściwy ekran. Ścieżki do tych ekranów są
nieoficjalne i różnią się między wersjami systemu, więc gdy się nie uda, otwiera się ekran
informacji o aplikacji. Nie zostały sprawdzone na prawdziwych telefonach tych marek. Aplikacja
nie może sprawdzić, czy ustawienie jest włączone, dlatego użytkownik zaznacza to sam.

## Uruchomienie

### Gotowy plik APK

`BTC-Alert-debug.apk` w tym folderze to zbudowana wersja testowa (debug):
1. Skopiuj plik na telefon, np. przez kabel USB, Google Drive albo e-mail do siebie.
2. Otwórz go na telefonie i zezwól na instalację z tego źródła („Instaluj nieznane aplikacje”).
3. Przy pierwszym uruchomieniu przejdź przez kreator uprawnień.

Wersja debug jest podpisana kluczem testowym z `%USERPROFILE%\.android\debug.keystore`.
Kolejne wersje zbudowane na tym komputerze (także w Android Studio) zainstalują się jako
aktualizacja. Wersja zbudowana na innym komputerze wymaga najpierw odinstalowania poprzedniej.

### Android Studio

1. Zainstaluj [Android Studio](https://developer.android.com/studio).
2. File → Open → wskaż ten folder. Android Studio pobierze Gradle i zależności.
3. Podłącz telefon z włączonym debugowaniem USB i kliknij ▶ Run.
   Plik APK: Build → Build App Bundle(s) / APK(s) → Build APK(s).

### Wiersz poleceń

Potrzebne są JDK 17 i Android SDK (platforma `android-35`). Ścieżki ustawiasz w zmiennych
`JAVA_HOME` i `ANDROID_HOME` albo w pliku `local.properties` (`sdk.dir=...`).

```powershell
.\gradlew.bat assembleDebug
```

APK trafi do `app\build\outputs\apk\debug\app-debug.apk`. Kontrola jakości: `.\gradlew.bat lintDebug`,
testy (pola z kwotą, wybór ceny i przeliczanie NBP): `.\gradlew.bat testDebugUnitTest`.

## Struktura

| Plik | Rola |
|---|---|
| `MainActivity.kt` | Aktywność: język, kreator albo ekran główny |
| `MainScreen.kt` | Ekran główny, wybór częstotliwości i języka |
| `OnboardingScreen.kt` | Kreator uprawnień |
| `LanguagePicker.kt` | Lista wyboru języka (kreator i ekran główny) |
| `AmountInput.kt` | Pola z kwotą: separatory tysięcy w trakcie pisania |
| `MonitorController.kt` | Włączanie / wyłączanie / przełączanie trybów |
| `PriceMonitorService.kt` | Usługa trybu na żywo (WebSocket + zapas REST + zmiany sieci) |
| `BinanceLiveFeed.kt` | Połączenie WebSocket i logika ponownego łączenia |
| `AlarmScheduler.kt`, `AlarmReceiver.kt` | Alarmy: okresowe sprawdzenia, strażnik, odświeżenie |
| `PriceSources.kt` | Zapytania REST (Binance BTC/USDT i BTC/EUR, CoinGecko), źródła ceny |
| `NbpRates.kt` | Kurs NBP i przeliczanie USD → PLN (oraz EUR w zapasie) |
| `PriceProcessor.kt` | Przeliczenie, zapis stanu, sprawdzanie progów alertów |
| `PriceState.kt` | Stan pokazywany na ekranie i w powiadomieniu |
| `Notifications.kt` | Kanały, stałe powiadomienie i alerty |
| `PermissionHelper.kt` | Uprawnienia, rozpoznawanie marki telefonu i otwieranie ustawień |
| `AppLanguage.kt` | Wybór języka aplikacji |
| `Theme.kt` | Tryb jasny / ciemny i kolory |
| `Prefs.kt` | Zapis ustawień |
| `BootReceiver.kt` | Wznowienie po restarcie telefonu / aktualizacji aplikacji |
| `Http.kt`, `Format.kt`, `CheckInterval.kt` | Klient HTTP, formatowanie liczb i dat, lista interwałów |

## Dokumentacja zewnętrzna

- [Binance – WebSocket Streams](https://developers.binance.com/docs/binance-spot-api-docs/web-socket-streams)
- [NBP – API kursów walut](https://api.nbp.pl/)

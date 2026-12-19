# BTC Alert – kursy EBC i ekran wykresu (specyfikacja)

Stan na 19.12.2026. Poprawiona wersja szkicu z czatu, po sprawdzeniu z kodem 1.1.14 i z API na żywo. Makieta: [makieta-wykresu.png](makieta-wykresu.png); czym różni się od tego tekstu, opisuje sekcja „Makieta”.

## Cel i zasady

Dwie części, wydane razem jako jedna seria wersji testowych (beta):

1. **Kursy EBC zamiast NBP** w całej aplikacji: cena bieżąca, alerty, powiadomienia.
2. **Ekran wykresu:** liniowy wykres ceny BTC w walucie z karty ceny, dla okresu z przycisków albo z kalendarza.

**Zasada nadrzędna:** trzonem aplikacji są niezawodne powiadomienia i rzetelne przeliczanie cen. Dlatego:

- część 1 zmienia tylko źródło kursów i ich zapis; reguły alertów, harmonogram sprawdzeń, usługa i powiadomienia zostają bez zmian,
- wykres to osobna aktywność z własnym kodem sieciowym i nie dotyka ścieżki alertów; w istniejącym kodzie zmienia tylko miejsca z sekcji „Zmiany w istniejącym kodzie” (lista zamknięta),
- bez nowych ustawień i bez nowych zależności; kod i komentarze po angielsku; build release z R8 bez zmian w `proguard-rules.pro` (jeśli okażą się potrzebne – uzasadnić).

**Poza zakresem:**

- wykres świecowy, wolumen, wskaźniki, zoom i przewijanie gestami,
- historia sprzed 17.08.2017 i dane Bitstamp (sekcja „Źródła i licencje”),
- pary walutowe Binance na wykresie, z wyjątkiem BTC/ARS,
- zapis danych wykresu na dysku, pobieranie w tle, zmiany w `PriceMonitorService`,
- osobny przełącznik waluty na wykresie.

## Część 1: kursy EBC zamiast NBP

### Zapytanie

Jedno zapytanie o wszystkie waluty aplikacji oprócz EUR (waluta bazowa) i ARS (EBC nie publikuje ARS od 30.10.2020). Listę walut budować z `Currencies`, nie wpisywać na sztywno:

```
https://data-api.ecb.europa.eu/service/data/EXR/D.USD+JPY+GBP+CHF+CNY+CAD+AUD+MXN+BRL+PLN+CZK+TRY.EUR.SP00.A?lastNObservations=1&format=csvdata&detail=dataonly
```

- **Nagłówek `Accept: text/csv`.** `Http.get` zawsze wysyła `Accept: application/json`, a wtedy EBC zwraca SDMX-JSON mimo `format=csvdata` (sprawdzone 18.12.2026). `Http.get` dostaje parametr `accept` z wartością domyślną `application/json`, więc obecne wywołania się nie zmieniają.
- **Odpowiedź:** CSV z końcami wierszy CRLF, nagłówek `KEY,FREQ,CURRENCY,CURRENCY_DENOM,EXR_TYPE,EXR_SUFFIX,TIME_PERIOD,OBS_VALUE`. Kolumny szukać po nazwach (`CURRENCY`, `TIME_PERIOD`, `OBS_VALUE`). Wiersze dzielić funkcją `lines()`. `split("\n")` zostawia `\r` na końcu każdej linii, więc ostatnia kolumna nagłówka nazywa się „OBS_VALUE\r” i nie zostaje znaleziona – każda odpowiedź byłaby odrzucona (sprawdzone celowym błędem 18.12; liczba z `\r` na końcu akurat się odczytuje). Kod ma dwie ochrony: `lines()` i obcinanie pól (`trim`). Odpowiedź bez nagłówka CSV to błąd.
- **Odświeżanie jak dziś:** najwyżej raz na godzinę; przy błędzie zostaje poprzedni kurs, żeby awaria EBC nie blokowała alertów. Kolejność w `PriceProcessor.checkOnce` bez zmian: kurs przed ceną, w tym samym limicie 25 s (EBC odpowiada w 0,2–0,5 s, podobnie jak NBP). Błąd odświeżenia trafia do logu (`Log.w`), żeby odczyt przez adb go pokazał – dziś `NbpRates` połyka go bez śladu.
- **Waluta, której brakuje w odpowiedzi,** zachowuje poprzedni kurs: nowe kursy scalać z zapisanymi, nie zastępować całości.
- **Data kursu** = `TIME_PERIOD`. EBC publikuje kursy ok. 16:00 czasu środkowoeuropejskiego w dni robocze TARGET (bez 1.01, Wielkiego Piątku, Poniedziałku Wielkanocnego, 1.05, 25 i 26.12). Rano najświeższy jest więc kurs z poprzedniego dnia roboczego, tak jak dziś z NBP przed południem.
- **Nieaktualny kurs** (dodane 19.12.2026): gdy kurs jest starszy niż 7 dni mimo próby odświeżenia, pod linią z kursem na karcie ceny stoi czerwony napis „Kurs nieaktualny – nie udało się pobrać nowszego” (`main_fx_stale`, 12 języków). Przeliczanie, alerty i powiadomienia się nie zmieniają. Najdłuższa zwykła przerwa EBC to 5 dni (Wielkanoc, Boże Narodzenie), więc napis oznacza trwały problem, np. zmianę adresu API. Kurs zapamiętany dawno temu (aplikacja długo nieużywana) pokazuje go dopiero po nieudanej próbie odświeżenia, żeby napis nie mignął zaraz po otwarciu aplikacji (`Rates.triedAt`, `FxRates.isStale`).

### Wzór

Kurs EBC to liczba jednostek waluty za 1 EUR:

`cena_X = cena_USD ÷ USD_za_EUR × X_za_EUR`, a dla EUR `X_za_EUR = 1`.

Przykład z 18.12.2026: 45 589,64 USD ÷ 1,0704 × 4,4383 ≈ 189 033 PLN (1 USD = 4,1464 PLN; NBP tego dnia 4,1458).

Reguła wyboru ceny bez zmian (`PriceState.priceIn`): para bezpośrednia, jeśli nie jest starsza o ponad 15 min od ceny USD, inaczej przeliczenie kursem; ARS tylko z pary. Ten sam wzór liczy ceny na wykresie (część 2).

### Zapis i migracja

- Kursy EBC pod **nowym kluczem** w `Prefs` (np. `fx_rates_ecb_json`): `{"base":"EUR","date":"2026-12-18","fetchedAt":…,"rates":{"USD":1.0704,"PLN":4.4383,…}}`.
- Stare zapisy NBP (`fx_rates_json` i format 1.0: `fx_usd_pln`, `fx_eur_pln`, `fx_date`) zostają nietknięte; nowa wersja tylko je czyta przy migracji. Dzięki temu powrót do 1.1.14 bez odinstalowania (adb, kompilacje debug) nie odczyta kursów EBC jako kursów NBP.
- Migracja raz, gdy nowego klucza jeszcze nie ma. NBP podaje złotówki za 1 jednostkę waluty (także JPY), więc `X_za_EUR = EUR/PLN ÷ X/PLN` i `PLN_za_EUR = EUR/PLN`. Format 1.0 ma tylko USD/PLN i EUR/PLN, więc daje kursy USD i PLN. Bez kursu USD lub EUR w starym zapisie migracji nie ma.
- Po migracji data jak w starym zapisie i `fetchedAt = 0`: pierwsze sprawdzenie po aktualizacji od razu pobiera kursy EBC. Migracja służy tylko temu, żeby tuż po aktualizacji bez internetu alerty w PLN i innych walutach działały dalej.

### Teksty i dokumentacja

- `NbpRates.kt` → `FxRates.kt`; `AppCurrency.nbpFallback` → `fxFallback`, `needsNbp` → `needsFx`.
- Teksty w 12 językach: `main_fx_converted` i `error_no_fx` (NBP → EBC), `currency_source_nbp` → `currency_source_ecb`. PL: „przeliczone po kursie EBC (%1$s): 1 USD = %2$s %3$s”, „kurs EBC”, „Brak kursu EBC – nie można przeliczyć ceny na %1$s”.
- **CoinGecko:** gdy cena na karcie pochodzi z CoinGecko, linia źródła dostaje dopisek „Powered by CoinGecko”. Wymaga tego regulamin API CoinGecko; dotyczy już wersji 1.1.14.
- Wzmianki o NBP i host `api.nbp.pl` → `data-api.ecb.europa.eu` w `README.md`, `README.pl.md`, `docs/pl/README.md`, opisie fastlane `pl-PL` i komentarzach w kodzie (`MainScreen.kt`, `app/build.gradle.kts`).
- Changelog: ceny w walutach innych niż USD są przeliczane kursem EBC i mogą się różnić od kursu NBP o ułamek procenta (18.12.2026: +0,01% dla USD/PLN).

### Zabezpieczenia przed kodem (zrobione 18.12.2026)

Najpierw wzorce i testy, dopiero potem kod aplikacji. Testy nie trafiają do APK – mogą tylko zatrzymać złą kompilację.

- **Wzorce** w `app/src/test/resources/fx/`, zapisane 18.12.2026 bajt w bajt:
  - odpowiedź EBC na zapytanie aplikacji z `Accept: text/csv` (linie kończą się CRLF),
  - ta sama odpowiedź przy `Accept: application/json` (SDMX-JSON – to dostałby dzisiejszy `Http.get`),
  - tabela NBP 246/A/NBP/2026.

  `.gitattributes` oznacza je `-text`. Git w tym repozytorium zamienia końce linii (`* text=auto`, `core.autocrlf=true`), więc bez tego test CRLF przestałby cokolwiek sprawdzać.
- **`RatesFixtures`:** liczby z tych plików i ceny, które 1.1.14 pokazuje dla BTC = 45 589,64 USD (`PRICES_1_1_14`).
- **`NbpBaselineTest`** (przechodzi na 1.1.14) sprawdza trzy rzeczy:
  - kod 1.1.14 liczy dokładnie `PRICES_1_1_14`,
  - liczby w `RatesFixtures` zgadzają się z plikami,
  - plik EBC ma CRLF.

  Testy używające `NbpRates` znikną razem z nim; `PRICES_1_1_14` zostaje jako wzorzec.
- **`EcbRatesTest`** nie kompiluje się, dopóki nie ma `FxRates` – to jego stan „czerwony”. Ma grupę testów na każdy błąd:
  1. nagłówek: udawany EBC oddaje JSON przy `application/json`, jak prawdziwy; adres zapytania musi być taki jak we wzorcu,
  2. końce linii: prawdziwa odpowiedź z CRLF, ta sama z LF, kolumny w innej kolejności; JSON, HTML, sam nagłówek i odpowiedź bez USD to błąd,
  3. wzór: ceny w 12 walutach różnią się od `PRICES_1_1_14` najwyżej o 1% (18.12 różnica wynosiła najwyżej 0,29%). Do tego ceny w PLN, EUR i JPY muszą się dokładnie zgadzać z policzonymi ręcznie ze wzoru EBC,
  4. migracja: ceny po przeniesieniu kursów NBP są identyczne z 1.1.14 (do 10⁻⁹), także z formatu 1.0; bez USD lub EUR migracji nie ma.
- **`EcbLiveTest`:** prawdziwy EBC przez prawdziwy `Http.get`. To jedyne miejsce, którego udawany serwer nie sprawdzi. Uruchamiany tylko na żądanie (`BTC_ALERT_LIVE=1`), przed każdą kompilacją testową. Polecenie dostaje `--rerun`, bo inaczej Gradle może uznać testy za aktualne i nic nie uruchomić. W wyniku sprawdzam, że ten test się wykonał, a nie został pominięty.
- **Błąd 5** (starsza wersja czyta kursy EBC jako NBP):
  - nowy klucz w `Prefs`, a stary zapis bez funkcji zapisu – kompilator nie pozwoli go nadpisać,
  - pole `perEur` zamiast `mids`: każde stare miejsce liczące wzorem NBP przestaje się kompilować, zamiast liczyć źle.

**Interfejs ustalony przez testy:** `FxRates.Rates(perEur, date, fetchedAt)`, `latestUrl()`, `parseLatest(text, fetchedAt)` (zła odpowiedź → `IllegalArgumentException`), `fetchLatest(get, now)`, `merge(old, fresh)`, `fromNbp(mids, date)`, `convert(usd, currency, rates)` i `usdRate(currency, rates)`. `priceIn` przyjmuje `FxRates.Rates`.

**Kod części 1 (18.12.2026):**

- `FxRates.kt` zastąpił `NbpRates.kt`.
- `PriceDisplayTest` i `AmountInputTest` przeszły na kursy EBC, a `NbpBaselineTest` liczy `PRICES_1_1_14` niezmienioną kopią wzoru 1.1.14.
- Przechodzą wszystkie 93 testy, także 13 testów `EcbRatesTest` (za pierwszym razem) i `EcbLiveTest` z prawdziwym EBC.

Każdy znany błąd wprowadziłem raz celowo i osobno, a potem cofnąłem:

| Celowy błąd | Wynik |
| --- | --- |
| `Accept: application/json` zamiast `text/csv` | nie przechodzi `asksTheEcbForCsv` („Not an ECB CSV answer”) |
| `Http.get` pomija parametr `accept` | nie przechodzi `EcbLiveTest` z prawdziwym EBC (ten sam komunikat) |
| `split("\n")` zamiast `lines()` | wszystkie przechodzą – `trim` i tak usuwa CR (druga ochrona) |
| `split("\n")` i bez `trim` | nie przechodzą 4 testy: nagłówek kończy się „OBS_VALUE\r” |
| odwrócony wzór | nie przechodzą 4 testy (EUR 48 799 zamiast 42 502) |
| wzór bez dzielenia przez kurs USD | nie przechodzą 4 testy (EUR 45 590, o 7% za dużo) |
| odwrócona migracja | nie przechodzą oba testy migracji |
| nowe kursy zastępują stare zamiast scalać | nie przechodzi `currencyMissingFromTheAnswerKeepsItsOldRate` |

Test na żywo: zmienna `BTC_ALERT_LIVE` dociera do testów, a `--rerun` wymusza wykonanie; bez zmiennej test jest pominięty.

**Ostrzeżenie o nieaktualnym kursie (19.12.2026):** dwa testy w `EcbRatesTest`:

- `rateOlderThanAWeekIsOutdated`: najdłuższe zwykłe przerwy EBC (po 5 dni), granica 7 i 8 dni, cofnięty zegar telefonu, nieczytelna data,
- `oldRateIsOutdatedOnlyAfterAnAttemptToRefreshIt`: kurs sprzed miesiąca przed próbą odświeżenia, po nieudanej próbie, po odpowiedzi EBC ze starym kursem i po nowym kursie.

Siedem celowych błędów testy złapały wszystkie: próg 4, 6 i 8 dni, bieżąca godzina albo czas udanego pobrania zamiast czasu próby, odwrócona różnica dni, nieczytelna data uznana za starą.

Dalej obowiązuje: bez zaliczonych testów nie ma APK, a testy jednostkowe idą w tym samym poleceniu co kompilacja.

## Część 2: ekran wykresu

### Wejście i nawigacja

- **Przycisk „Wykres”** w nowym wierszu na dole karty ceny (`PriceCard`), po prawej. „Odśwież teraz” stoi w tym samym wierszu po lewej, gdy jest widoczny. W trybie na żywo go nie ma, a „Wykres” jest zawsze.
- **`ChartActivity`:** osobna aktywność (`exported="false"`, rodzic `MainActivity`). Ekran główny zostaje pod spodem razem z niezapisanymi zmianami.
- `attachBaseContext` jak w `MainActivity` (`AppTheme.wrap(AppLanguage.wrap(base))`). Bez tego na Androidzie 8–12 wykres byłby w języku i motywie systemu.
- **Bez `configChanges`** w manifeście: obrót odtwarza tylko `ChartActivity`. Okres, zakres i pełny ekran są w `rememberSaveable`, dane w cache w pamięci procesu, więc po obrocie nic się nie pobiera ponownie.
- Waluta przychodzi w `Intent` z karty ceny, także niezapisana.
- Powrót: strzałka ← albo systemowe „wstecz”; w pełnym ekranie pierwsze „wstecz” zamyka pełny ekran.
- `Notifications.openAppIntent` dostaje `FLAG_ACTIVITY_CLEAR_TOP`: dotknięcie powiadomienia podczas oglądania wykresu zamyka wykres i wraca do istniejącego ekranu głównego, bez drugiej kopii.
- Powrót z wykresu działa jak powrót do aplikacji z każdego innego miejsca (`onResume` → odświeżenie przy otwarciu, najwyżej raz na minutę). To istniejące zachowanie, bez zmian.

### Waluta i progi

- Wykres pokazuje walutę z karty ceny; osobnego przełącznika nie ma.
- Linie progów (Min, Max) są tylko wtedy, gdy waluta wykresu jest zapisaną walutą alertów. Zawsze pokazują zapisane wartości (`Prefs.minPrice`, `maxPrice`), nie wpisane bez „Zapisz”: linia nie może pokazywać alertu, który nie działa. Nieustawiony próg nie ma linii.
- Waluta wykresu inna niż zapisana: wykres normalnie, bez linii, a pod wykresem jeden wiersz, np. „Alerty są ustawione w PLN – ich progi widać na wykresie w PLN”. Tę samą zasadę walut stosuje dziś karta ceny (`AlertLogic.cardZone`). Pozioma linia przeliczona dzisiejszym kursem byłaby błędna dla przeszłości, bo próg w PLN wyrażony w EUR zmienia się razem z kursem.

### Źródło danych

| Waluta | Świece | Przeliczenie |
| --- | --- | --- |
| USD | Binance `BTCUSDT` | brak |
| ARS | Binance `BTCARS` (od 21.06.2023) | brak (EBC nie ma ARS) |
| pozostałe 12 | Binance `BTCUSDT` | historyczne kursy EBC |

- Jedna ścieżka dla wszystkich walut i okresów zamiast par Binance:
  - pary startowały w różnych latach (BTC/JPY dopiero w 2024),
  - bywają zawieszane, a wtedy zwracają stare świece bez błędu (BTC/GBP, BTC/PLN – sprawdzone 18.12.2026),
  - cena z pary różni się od przeliczenia o 0,2–0,9%, więc przy parach ta sama chwila miałaby inną cenę zależnie od okresu.
- Skutek: dla EUR, JPY, MXN, BRL i TRY ostatni punkt wykresu może się różnić od ceny na karcie o ułamek procenta. O tyle samo przecięcie linii progu może się minąć z chwilą alertu. Karta i alerty dalej używają par, a linia źródła pod wykresem mówi, skąd są liczby.
- Hosty Binance jak w `PriceSources` (`api.binance.com`, potem `data-api.binance.vision`). Do następnego hosta przechodzić przy wyjątku sieciowym lub kodzie innym niż 200, z wyjątkiem 429 i 418.
- Okres kończący się teraz, a ostatnia świeca zamknięta ponad dobę temu: para jest zawieszona, co traktujemy jak błąd źródła. Dla ARS nie ma zapasu: „Wykres niedostępny dla ARS”.
- Pierwsza świeca późniejsza niż początek okresu (ARS): wykres od pierwszego punktu i dopisek „Dane od {data}”, z datą z odpowiedzi, nie wpisaną na sztywno. Przyciski okresów nie są wyszarzane.
- Luk (przerwa dłuższa niż 3 interwały) nie łączyć linią.

### Zapytanie i punkty

```
{host}/api/v3/klines?symbol={SYMBOL}&interval={INTERVAL}&limit={N}
```

- Dla okresów z przycisków wystarczy `limit`: najnowsze N świec, z których ostatnia jeszcze trwa. Dla własnego zakresu `startTime`, `endTime` i `limit=1000`.
- Z każdej świecy brać indeksy 2 (high), 3 (low), 4 (close) i 6 (closeTime).
- **Punkt linii = koniec świecy i cena zamknięcia:** czas = `closeTime + 1 ms`, ale nie później niż teraz, więc ostatni punkt to „teraz” i bieżąca cena. Przy czasie otwarcia świeca tygodniowa byłaby przesunięta o 6 dni, a dymek pokazywałby poniedziałek dla ceny z niedzieli.
- Nowy kod: `HistorySources.kt` (pobieranie) oraz czyste funkcje parsowania i obliczeń (`ChartMath.kt`), objęte testami.

### Okresy

Rząd `FilterChip` przewijany poziomo; domyślnie 7 dni, ostatni wybrany okres zapamiętany w `Prefs` (`chart_period`).

| Okres | Interwał | `limit` |
| --- | --- | --- |
| 24 h | `5m` | 288 |
| 7 dni | `30m` | 336 |
| 30 dni | `2h` | 360 |
| 90 dni | `6h` | 360 |
| 1 rok | `1d` | 365 |
| 5 lat | `3d` | 609 |
| Wszystko | `1w` | 1000 (zwraca wszystkie, ok. 488 świec od 14.08.2017) |

**Własny zakres:** przycisk „Zakres…” w górnym pasku, po prawej. Po wyborze pokazuje zakres, np. „3.03–17.05.2025”, a żaden przycisk okresu nie jest zaznaczony.

- `DateRangePicker` z Material3 (w BOM 2024.12.01 wymaga `@OptIn(ExperimentalMaterial3Api::class)`),
- daty od–do włącznie, od 00:00 pierwszego dnia do 23:59:59 ostatniego (albo do teraz),
- przyszłe daty zablokowane; najwcześniejsza data to 17.08.2017 (dla ARS pierwsza świeca BTC/ARS),
- interwał = najmniejszy z `5m, 15m, 30m, 1h, 2h, 4h, 6h, 12h, 1d, 3d, 1w`, przy którym świec jest najwyżej 1000 (`pickInterval`),
- zakresu nie zapamiętywać.

Własny zakres robić na końcu; jeśli reszta się przeciągnie, może przejść do następnej wersji.

### Przeliczanie kursami EBC

**Kursy:** seria `D.USD+{X}.EUR.SP00.A`, dla EUR sama `D.USD.EUR.SP00.A`. Format CSV i parser są te same co w części 1:

```
https://data-api.ecb.europa.eu/service/data/EXR/D.USD+PLN.EUR.SP00.A?startPeriod=2025-01-01&endPeriod=2025-12-31&format=csvdata&detail=dataonly
```

- Pobierać **latami kalendarzowymi, równolegle**: wszystkie lata od początku okresu minus 7 dni do dziś. Pomiar z 18.12.2026: lata 2017–2026 jednym zapytaniem to 12–13 s, gdy serwer EBC nie miał ich w pamięci podręcznej; 10 zapytań rocznych równolegle zajęło 3–4,5 s. Stałe adresy lat częściej trafiają też w pamięć podręczną serwera.
- Cache w pamięci procesu: lata zakończone do końca procesu, bieżący rok przez godzinę.

**Kurs w chwili punktu:**

- dla każdego dnia, w którym są oba kursy: `USD→X = X_za_EUR ÷ USD_za_EUR` (dla EUR `1 ÷ USD_za_EUR`),
- kurs z dnia D należy do chwili D, 14:10 czasu Frankfurtu (`Europe/Berlin`): EBC ustala kursy ok. 14:10, a publikuje ok. 16:00,
- między dwoma kolejnymi kursami interpolacja liniowa, która przeskakuje weekendy i święta TARGET; po ostatnim znanym kursie i przed pierwszym kurs stały,
- punkt w walucie X: `close × USD→X(t)`; high i low tym samym kursem.

Dlaczego interpolacja, a nie kurs z danego dnia: przy kursie stałym przez dobę wykres 24 h ma skok o północy. Dzienna zmiana kursu (0,2–0,6%) to 10–30% wysokości osi, czyli pozorny ruch BTC.

### Oś Y, siatka, najniższa i najwyższa cena

- **Zakres osi:**
  1. od najniższego do najwyższego punktu linii,
  2. jeśli ta rozpiętość jest mniejsza niż 2% średniej ceny okresu, poszerzyć ją symetrycznie do 2% (wartość do dostrojenia w testach) – spokojny dzień nie może wyglądać jak krach,
  3. dodać 5% rozpiętości na górze i na dole.
- **Siatka:** 3–5 linii na okrągłych kwotach (krok 1, 2, 2,5 lub 5 × 10ⁿ). Etykiety po prawej, skrócone według języka aplikacji (`android.icu.text.CompactDecimalFormat`, styl SHORT: „100 tys.”, „100K”, „10万”). Cyfr ma być tyle, żeby sąsiednie etykiety się różniły.
- **Linie progów:**
  - Max zielona, Min czerwona; ciągłe, 1,5 dp, ok. 50% przezroczystości, pod linią ceny,
  - etykieta „Max 80 000” / „Min 50 000” nad linią przy lewej krawędzi, w kolorze linii; słowo, nie tylko kolor,
  - próg poza zakresem osi: oś się nie rozciąga, a etykieta stoi przy górnej lub dolnej krawędzi ze strzałką ↑ / ↓.
- **Najniższa i najwyższa cena w okresie** (pod wykresem, z datą): z pól low i high świec po przeliczeniu, nie z cen zamknięcia, bo na dłuższych okresach prawdziwe skrajne ceny bywają kilka procent dalej. Dane z CoinGecko nie mają świec, więc wtedy skrajne ceny bierzemy z punktów.

### Oś X i daty

- Etykiety na pełnych godzinach, dniach, miesiącach lub latach, w strefie czasowej telefonu; 4–5 na szerokość wykresu, bez nachodzenia.
- Format ze szkieletów przez `DateFormat.getBestDateTimePattern(locale, …)`, jak w `formatTime` w `Format.kt`. Kolejność, zegar 12/24 h i odmiana miesięcy idą wtedy za językiem aplikacji; stałe wzorce (`HH:mm`, `d MMM`) psują zegar 12-godzinny i daty po japońsku.

| Długość okresu | Szkielet | PL | EN |
| --- | --- | --- | --- |
| do 2 dni | `jm` | 14:00 | 2:00 PM |
| do 6 miesięcy | `MMMd` | 18 gru | Dec 18 |
| do 2 lat | `MMM`, w styczniu `yMMM` | gru, sty 2026 | Dec, Jan 2026 |
| dłużej | `y` | 2026 | 2026 |

- Dymek: data i godzina punktu (szkielet `MMMdjm`, a dla okresów dłuższych niż rok `yMMMd`) i pełna cena (`formatPrice`).

### Ekran

Od góry:

1. Górny pasek: ←, „BTC/{WALUTA}”, po prawej „Zakres…”.
2. Nagłówek: cena z ostatniego punktu wykresu (nie z karty) i zmiana względem pierwszego punktu, kwotowo i w %, ze znakiem. Kolor: zielony przy wzroście, `colorScheme.error` przy spadku. Przy dotyku nagłówek pokazuje wskazany punkt.
3. Rząd okresów.
4. Wykres na pełną szerokość. Obszar danych ma proporcję 2:1 (`Modifier.aspectRatio(2f)`, etykiety osi poza nim), więc ten sam ruch ceny wygląda tak samo na telefonach o różnej szerokości. W rogu przycisk „Pełny ekran” z rysowaną ikoną (nie ma jej w `material-icons-core`).
5. Pod wykresem: najniższa i najwyższa cena w okresie, w razie potrzeby wiersz o progach w innej walucie i dopisek „Dane od…”, na końcu linia źródła.

**Linia źródła:**

- USD: „Binance BTC/USDT · interwał 1 d”,
- inne waluty: „Binance BTC/USDT, przeliczone kursem referencyjnym EBC · interwał 1 d”,
- ARS: „Binance BTC/ARS · interwał 1 d”,
- zapas: „CoinGecko (Binance niedostępny) · Powered by CoinGecko”.

**Rysowanie:** linia ceny jako `Path`, 2 dp, w `colorScheme.primary`, pod nią delikatny gradient do przezroczystości. Siatka i etykiety w kolorach z `MaterialTheme.colorScheme`, żeby działał tryb ciemny. Bez bibliotek wykresów i bez `material-icons-extended`.

**Dotyk:** przytrzymanie i przesuwanie palcem (`detectDragGesturesAfterLongPress`) oraz zwykłe dotknięcie pokazują pionową linię przy najbliższym punkcie i dymek. Puszczenie palca chowa dymek.

**Pełny ekran:**

- przycisk na wykresie ustawia `requestedOrientation = SCREEN_ORIENTATION_SENSOR_LANDSCAPE` i ukrywa paski systemowe (`WindowInsetsControllerCompat`, pokazywanie gestem); nagłówek i rząd okresów są nałożone u góry,
- wyjście przyciskiem lub „wstecz” przywraca `SCREEN_ORIENTATION_UNSPECIFIED` i paski,
- przy wejściu na ekran wykresu orientacja nie jest wymuszana,
- tablety (najkrótszy bok ≥ 600 dp) po przejściu na `targetSdk 36` ignorują wymuszoną orientację; pełny ekran działa wtedy w bieżącej.

**Dostępność:** `contentDescription` z podsumowaniem, np. „Cena BTC w PLN, ostatnie 7 dni: od 380 000 do 412 000, zmiana +3,2%”.

### Sieć, błędy, cache

- **Osobny klient** dla wykresu: `Http.client.newBuilder()` z dłuższymi limitami (np. 30 s na zapytanie) i osobna funkcja, która zwraca kod HTTP i nagłówki (dla `Retry-After`). `Http.get` i jego limity zostają bez zmian, bo korzystają z nich alerty.
- **Zapas – CoinGecko:**
  - zapytanie `/api/v3/coins/bitcoin/market_chart/range?vs_currency=usd&from=…&to=…` (dla ARS `vs_currency=ars`), bez klucza; klucz Demo API byłby publiczny w kodzie open source,
  - tylko okresy do 365 dni, bo starsze dane wymagają płatnego klucza (HTTP 401),
  - dokładność dobiera CoinGecko: do 90 dni punkty co godzinę (także dla 24 h), dłużej co dzień,
  - najwyżej 1 zapytanie na 30 s, bez automatycznego ponawiania; limit kilku zapytań na minutę wykres dzieli z ceną dla alertów.
- **HTTP 429 lub 418** (Binance, CoinGecko): nie ponawiać od razu. Pokazać komunikat i zablokować ponowienie na czas z `Retry-After`. Na sieci komórkowej wiele telefonów może dzielić jeden adres IP.
- **Stany ekranu** (żaden nie blokuje powrotu):

  | Stan | Co widać |
  | --- | --- |
  | ładowanie | pasek postępu; poprzedni wykres wyszarzony |
  | dane | wykres i nagłówek |
  | brak danych | „Brak danych dla tego okresu” |
  | błąd | krótki komunikat i „Spróbuj ponownie” |

  - brak internetu rozpoznawać jak w `PriceSources` (`NoInternetException`): „Brak internetu – nie udało się pobrać wykresu”,
  - brak kursów EBC przy działającym Binance: „Nie udało się pobrać kursów EBC”, bez wykresu w złej walucie.
- Zmiana okresu anuluje trwające pobieranie (anulowanie korutyny przerywa zapytanie), żeby stara odpowiedź nie nadpisała nowej.
- **Cache w pamięci procesu:**
  - klucz: symbol, interwał i zakres; ok. 20 wpisów, najstarsze usuwane pierwsze; nic na dysku,
  - ważność: 1 minuta dla okresów kończących się „teraz”; zakresy w całości z przeszłości nie wygasają,
  - przy powrocie do `ChartActivity` (`onResume`) ponowne pobranie, jeśli wpis wygasł; poza tym bez automatycznego odświeżania.

## Zmiany w istniejącym kodzie (lista zamknięta)

| Plik | Zmiana |
| --- | --- |
| `Http.kt` | parametr `accept` z wartością domyślną jak dziś |
| `NbpRates.kt` → `FxRates.kt` | EBC, nowy zapis, migracja, błąd w logu |
| `Currencies.kt` | nowe nazwy `fxFallback`, `needsFx` |
| `Prefs.kt` | nowy klucz kursów (stare tylko do odczytu), `chart_period` |
| `PriceState.kt`, `PriceProcessor.kt`, `PriceMonitorService.kt` | przepięcie na `FxRates`, bez zmian logiki |
| `MainScreen.kt` | `SourceLines` (EBC, „Powered by CoinGecko”, napis o nieaktualnym kursie), wiersz z przyciskiem „Wykres” w `PriceCard` |
| `Notifications.kt` | `FLAG_ACTIVITY_CLEAR_TOP` w `openAppIntent` |
| `PriceSources.kt` | komentarz NBP → EBC (część 1); lista hostów Binance `internal` zamiast `private`, bez zmiany zawartości (część 2) |
| `app/build.gradle.kts` | komentarz NBP → EBC (część 1) |
| `AndroidManifest.xml` | nowa `ChartActivity`; `MainActivity` bez zmian |
| `res/values*/strings.xml` | nowe i zmienione teksty w 12 językach |
| `.gitattributes` | wzorce testów (`app/src/test/resources`) bez zamiany końców linii – zrobione 18.12 |

Reszta to nowe pliki (`ChartActivity.kt`, `ChartScreen.kt`, `HistorySources.kt`, `ChartMath.kt`, testy). Każda inna zmiana w istniejących plikach wymaga uzasadnienia.

## Tłumaczenia

Każdy nowy tekst jako zasób w `values/strings.xml` (angielski) i w 11 pozostałych językach: `pl`, `cs`, `de`, `es`, `fr`, `it`, `ja`, `pt`, `tr`, `uk`, `zh`. Żadnych tekstów w kodzie; daty i liczby w języku aplikacji (`AppLanguage`).

## Wersje, testy, wydanie

**Kolejność pracy:** najpierw część 1 z testami jednostkowymi, potem wykres; dwa osobne commity. Obie części idą do jednej serii kompilacji testowych: 1.2 (`versionCode` 17), potem 1.2.1, 1.2.2… Każda kompilacja testowa ma własny numer.

**Testy jednostkowe** (JUnit, tylko czyste funkcje):

- `NbpBaselineTest`, `EcbRatesTest` i `EcbLiveTest` – opisane w części 1 („Zabezpieczenia przed kodem”),
- `KlinesParseTest` – indeksy 2, 3, 4 i 6, pusta tablica, zły JSON,
- `ChartMathTest`:
  - kurs w chwili punktu: dzień roboczy, weekend, przed pierwszym i po ostatnim kursie,
  - czas punktu: koniec świecy, a ostatni punkt to teraz,
  - oś Y (margines 5%, minimum 2%) i okrągłe linie siatki,
  - linie progów: ta sama i inna waluta, próg poza osią,
  - `pickInterval` – zawsze najwyżej 1000 świec.

**Test nocny** (najważniejszy dla części 1, 4 urządzenia):

- aktualizacja z 1.1.14 bez czyszczenia danych (migracja); na jednym urządzeniu w trybie samolotowym przy pierwszym sprawdzeniu po aktualizacji,
- waluty alertów: co najmniej PLN, EUR i USD; jedno urządzenie bez stałego powiadomienia,
- rano przez adb:
  - wszystkie sprawdzenia,
  - ceny w PLN zgodne z BTC/USDT × kurs EBC,
  - data kursu w podpisie zmienia się po 16:00 na bieżący dzień roboczy – to wykrywa błąd nagłówka `Accept`. W dni bez kursów EBC (25–26.12, 1.01) data słusznie stoi.

**Testy wykresu** (w dzień):

- każdy okres w USD, PLN, EUR i ARS; tryb jasny i ciemny; języki pl, en i ja,
- 2–3 punkty w PLN sprawdzone ręcznie z kursem EBC z ich dnia,
- obrót i pełny ekran (także przy wyłączonym autoobracaniu); wyjście z pełnego ekranu bez ponownego pobierania,
- waluta zmieniona na karcie bez „Zapisz”:
  - wykres w tej walucie, bez linii progów, z wierszem o walucie alertów,
  - po powrocie niezapisane zmiany na ekranie głównym zostały,
- dotknięcie powiadomienia podczas oglądania wykresu otwiera ekran główny bez drugiej kopii („wstecz” z ekranu głównego zamyka aplikację),
- tryb samolotowy: komunikat i działające „Spróbuj ponownie”,
- APK release większy o mniej niż 100 KB,
- Android 8–12 (język i motyw `ChartActivity`): żadne urządzenie testowe go nie ma, więc ewentualnie jedno sprawdzenie na emulatorze.

**Wydanie:**

- po testach jako „beta”: na GitHubie wydanie oznaczone „Pre-release”, a 1.1.14 zostaje „Latest”, dopóki beta się nie sprawdzi,
- aplikacja pokazuje zwykły numer wersji,
- do F-Droid (luty) idzie wersja stabilna,
- wpisy w `CHANGELOG.md`, `docs/pl/CHANGELOG.md` i changelogach fastlane (`<versionCode>.txt`); wzmianka o wykresie w README i opisie fastlane.

## Kryteria akceptacji

Część 1:

- [ ] Ceny w PLN, GBP i CZK zgadzają się z ręcznym przeliczeniem kursami EBC z danego dnia.
- [ ] Po aktualizacji z 1.1.14 w trybie samolotowym alerty w PLN działają na przeliczonym zapisie NBP; po powrocie internetu pierwsze sprawdzenie pobiera kurs EBC.
- [ ] Data kursu w podpisie zmienia się w każdy dzień roboczy.
- [ ] Kurs starszy niż tydzień mimo prób odświeżenia ma czerwony napis pod linią z kursem, a po udanym pobraniu napis znika.
- [ ] Poza changelogiem nie ma wzmianki o NBP w żadnym języku ani README.
- [ ] Przy cenie z CoinGecko widać „Powered by CoinGecko”.

Część 2:

- [ ] Wykres otwiera się z karty ceny i wraca strzałką i gestem „wstecz”; niezapisane zmiany na ekranie głównym zostają.
- [ ] Każdy okres to jedno zapytanie do Binance, plus kursy EBC dla walut innych niż USD i ARS.
- [ ] Wykres w PLN z ostatniego roku używa kursów EBC z dni punktów (2–3 daty sprawdzone ręcznie).
- [ ] Wykres 24 h nie ma skoku o północy.
- [ ] Linie progów są tylko w zapisanej walucie alertów, a w innej walucie jest wiersz z wyjaśnieniem.
- [ ] Próg poza osią ma strzałkę przy krawędzi.
- [ ] Dotyk pokazuje datę i cenę najbliższego punktu.
- [ ] Obrót i pełny ekran nie gubią okresu i nie pobierają danych ponownie; pełny ekran działa przy wyłączonym autoobracaniu.
- [ ] Tryb samolotowy daje czytelny komunikat i działające „Spróbuj ponownie”.
- [ ] Dotknięcie powiadomienia podczas oglądania wykresu wraca do ekranu głównego bez drugiej kopii.
- [ ] Wykres ma te same proporcje na telefonach o różnej szerokości; dzień z wahaniem poniżej 1% nie wypełnia całej wysokości.
- [ ] Wykres w ARS zaczyna się od pierwszej świecy BTC/ARS, z dopiskiem „Dane od…”.

Całość:

- [ ] `PriceMonitorService`, alerty i powiadomienia działają bez zmian, a wszystkie testy przechodzą.
- [ ] Nie ma nowych zależności, a APK release rośnie o mniej niż 100 KB.

## Makieta

[makieta-wykresu.png](makieta-wykresu.png) pokazuje układ: okres 1 rok, USD, progi Max 80 000 i Min 50 000, przebieg ceny zmyślony. Różnice względem tego tekstu:

- dochodzi przycisk „5 lat”, a „Zakres…” jest w górnym pasku,
- tytuł „BTC/USD” zamiast „Wykres BTC/USD”, żeby zostało miejsce na „Zakres…”,
- oś X według tabeli z sekcji „Oś X i daty”: zamiast „gru '25” będzie „gru”, „sty 2026”,
- linia ceny w kolorze aplikacji (`colorScheme.primary`), nie niebieska,
- najniższa i najwyższa cena pochodzą z low i high świec.

## Źródła i licencje

- **Binance:** publiczne API danych rynkowych (świece BTC/USDT i BTC/ARS), jak dziś dla ceny bieżącej.
- **EBC:** dane wolno wykorzystywać bezpłatnie, z podaniem EBC jako źródła ([zasady](https://www.ecb.europa.eu/services/disclaimer/html/index.en.html)); spełniają to podpisy „kurs EBC”.
- **CoinGecko:** wymagany dopisek „Powered by CoinGecko”; danych nie przechowywać dłużej niż dobę ([warunki API](https://www.coingecko.com/en/api_terms)).
- **Bitstamp – nie używamy.** Bez osobnej umowy ich warunki zabraniają pobierania, zapisywania i wyświetlania danych rynkowych Bitstamp oraz łączenia ich z danymi innych giełd ([Bitstamp Ltd](https://www.bitstamp.net/legal/terms-of-use/ltd/), [Bitstamp Europe S.A.](https://www.bitstamp.net/legal/terms-of-use/sa/), [API](https://www.bitstamp.net/api/)). Na liniowej osi historia 2011–2017 i tak byłaby płaską kreską (ceny poniżej 1% wysokości), więc „Wszystko” zaczyna się 17.08.2017.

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

Jedno zapytanie o plik EBC z najnowszymi kursami wszystkich walut (ok. 1,5 KB, bez klucza):

```
https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml
```

- **Plik, nie API** (zmiana z 19.12.2026). Pierwsza wersja (commit 917c752) pytała API danych EBC, `data-api.ecb.europa.eu`. Test na żywo pokazał, że API często odpowiada za wolno:

  | Pytanie o najnowsze kursy, 19.12.2026, 13:25–13:41 | Czas odpowiedzi |
  | --- | --- |
  | API danych EBC | 0,2 / 3,2 / 3,6 / 8,2 / 27,3 s; dwa razy brak odpowiedzi przez ponad 40 i 50 s |
  | plik | 0,20–0,28 s, 6 razy na 6 |

  `Http.get` czeka najwyżej 10 s, a sprawdzenie ceny zaczyna się od kursu. Przy wolnym API każde sprawdzenie w przeliczanej walucie trwałoby więc do 10 s dłużej i liczyło starym kursem, a nowa instalacja nie pokazałaby ceny np. w PLN. Kursy są te same: zgadza się wszystkie 503 dni z lat 2025–2026.
- **Odpowiedź:** XML z jednym dniem, `<Cube time='2026-12-18'>`, a w nim `<Cube currency='PLN' rate='4.4383'/>` dla każdej waluty. Kod szuka tylko tych trzech atrybutów; apostrofy i cudzysłowy działają tak samo, bo EBC używa w swoich plikach obu.
- Z pliku brane są waluty aplikacji, lista z `Currencies`, nie wpisana na sztywno. EUR to waluta bazowa, a ARS nie ma (EBC nie publikuje go od 30.10.2020).
- Odpowiedź bez poprawnego kursu USD, np. strona błędu, to błąd, a nie nowe kursy.
- `Http.get` dostaje parametr `accept` z wartością domyślną `application/json`, więc obecne wywołania się nie zmieniają; o kursy pyta z `text/xml`.
- **Odświeżanie jak dziś:** najwyżej raz na godzinę; przy błędzie zostaje poprzedni kurs, żeby awaria EBC nie blokowała alertów. Kolejność w `PriceProcessor.checkOnce` bez zmian: kurs przed ceną, w tym samym limicie 25 s. Błąd odświeżenia trafia do logu (`Log.w`), żeby odczyt przez adb go pokazał – `NbpRates` połykał go bez śladu.
- **Waluta, której brakuje w odpowiedzi,** zachowuje poprzedni kurs: nowe kursy scalać z zapisanymi, nie zastępować całości.
- **Data kursu** to `time` z pliku. EBC publikuje kursy ok. 16:00 czasu środkowoeuropejskiego w dni robocze TARGET (bez 1.01, Wielkiego Piątku, Poniedziałku Wielkanocnego, 1.05, 25 i 26.12). Rano najświeższy jest więc kurs z poprzedniego dnia roboczego, tak jak z NBP przed południem.
- **Nieaktualny kurs** (dodane 19.12.2026): gdy kurs jest starszy niż 7 dni mimo próby odświeżenia, pod linią z kursem na karcie ceny stoi czerwony napis „Kurs nieaktualny – nie udało się pobrać nowszego” (`main_fx_stale`, 12 języków). Przeliczanie, alerty i powiadomienia się nie zmieniają. Najdłuższa zwykła przerwa EBC to 5 dni (Wielkanoc, Boże Narodzenie), więc napis oznacza trwały problem, np. zmianę adresu pliku. Kurs zapamiętany dawno temu (aplikacja długo nieużywana) pokazuje go dopiero po nieudanej próbie odświeżenia, żeby napis nie mignął zaraz po otwarciu aplikacji (`Rates.triedAt`, `FxRates.isStale`).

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
- Wzmianki o NBP i host `api.nbp.pl` → `www.ecb.europa.eu` w `README.md`, `README.pl.md`, `docs/pl/README.md`, opisie fastlane `pl-PL` i komentarzach w kodzie (`MainScreen.kt`, `app/build.gradle.kts`).
- Changelog: ceny w walutach innych niż USD są przeliczane kursem EBC i mogą się różnić od kursu NBP o ułamek procenta (18.12.2026: +0,01% dla USD/PLN).

### Zabezpieczenia przed kodem

Najpierw wzorce i testy, dopiero potem kod aplikacji: 18.12.2026, a przy zmianie API na plik jeszcze raz 19.12.2026. Testy nie trafiają do APK – mogą tylko zatrzymać złą kompilację.

- **Wzorce** w `app/src/test/resources/fx/`, zapisane bajt w bajt: plik EBC z kursami z 18.12.2026 i tabela NBP 246/A/NBP/2026 z tego samego dnia. `.gitattributes` oznacza je `-text`, bo Git w tym repozytorium zamienia końce linii (`* text=auto`, `core.autocrlf=true`).
- **`RatesFixtures`:** liczby z tych plików i ceny, które 1.1.14 pokazuje dla BTC = 45 589,64 USD (`PRICES_1_1_14`).
- **`NbpBaselineTest`:** liczby w `RatesFixtures` zgadzają się z plikami, a `PRICES_1_1_14` z wynikiem niezmienionej kopii wzoru 1.1.14. Przed zmianą kodu te ceny policzył kod samej wersji 1.1.14.
- **`EcbRatesTest`** ma grupę testów na każdy błąd:
  1. zapytanie: adres pliku taki jak we wzorcu, a kurs dostaje każda waluta aplikacji oprócz EUR i ARS,
  2. odczyt pliku: apostrofy i cudzysłowy, różne końce linii, kilka dni w jednym pliku (liczy się najnowszy). Strona HTML, JSON, kursy bez daty, brak USD albo kurs „N/A”, 0 lub „1,0704” to błąd,
  3. wzór: ceny w 12 walutach różnią się od `PRICES_1_1_14` najwyżej o 1% (18.12 różnica wynosiła najwyżej 0,29%). Do tego ceny w PLN, EUR i JPY muszą się dokładnie zgadzać z policzonymi ręcznie ze wzoru EBC,
  4. migracja: ceny po przeniesieniu kursów NBP są identyczne z 1.1.14 (do 10⁻⁹), także z formatu 1.0; bez USD lub EUR migracji nie ma,
  5. nieaktualny kurs: najdłuższe zwykłe przerwy EBC (po 5 dni), granica 7 i 8 dni, cofnięty zegar telefonu, nieczytelna data; kurs sprzed miesiąca przed próbą odświeżenia, po nieudanej próbie, po odpowiedzi ze starym kursem i po nowym kursie.
- **`EcbLiveTest`:** prawdziwy EBC przez prawdziwy `Http.get`; odpowiedź musi przyjść w ciągu 3 s, bo czeka na nią każde sprawdzenie ceny. To jedyne miejsce, którego udawany serwer nie sprawdzi. Uruchamiany tylko na żądanie (`BTC_ALERT_LIVE=1`), przed każdą kompilacją testową. Polecenie dostaje `--rerun`, bo inaczej Gradle może uznać testy za aktualne i nic nie uruchomić. W wyniku sprawdzam, że ten test się wykonał, a nie został pominięty.
- **Starsza wersja nie może odczytać kursów EBC jako NBP:**
  - nowy klucz w `Prefs`, a stary zapis bez funkcji zapisu – kompilator nie pozwoli go nadpisać,
  - pole `perEur` zamiast `mids`: każde stare miejsce liczące wzorem NBP przestaje się kompilować, zamiast liczyć źle.

**Interfejs ustalony przez testy:** `FxRates.Rates(perEur, date, fetchedAt, triedAt)`, `parseLatest(text, fetchedAt)` (zła odpowiedź → `IllegalArgumentException`), `fetchLatest(get, now)`, `merge(old, fresh)`, `fromNbp(mids, date)`, `convert(usd, currency, rates)`, `usdRate(currency, rates)` i `isStale(rates)`. `priceIn` przyjmuje `FxRates.Rates`.

Każdy znany błąd wprowadziłem raz celowo i osobno, na kopii projektu. Testy złapały wszystkie:

| Celowy błąd | Co go złapało |
| --- | --- |
| `Http.get` pomija parametr `accept` (wersja z API) | `EcbLiveTest` z prawdziwym EBC |
| adres API zamiast adresu pliku | `asksForTheDailyFile` |
| odczyt tylko apostrofów | `quotesAndLineBreaksDoNotMatter` |
| z kilku dni najstarszy kurs albo najstarsza data | `ofSeveralDaysTheNewestCounts` (data dopiero po zaostrzeniu testu) |
| brak kursu USD, kurs 0 albo kursy bez daty uznane za dobre | `wrongAnswersAreErrorsNotNewRates` |
| waluty spoza aplikacji w kursach | 4 testy, m.in. `everyAppCurrencyExceptEurAndArsHasARate` |
| odwrócony wzór | 8 testów (EUR 48 799 zamiast 42 502) |
| wzór bez dzielenia przez kurs USD | 4 testy (EUR 45 590, o 7% za dużo) |
| odwrócona migracja | oba testy migracji |
| nowe kursy zastępują stare zamiast scalać | `currencyMissingFromTheAnswerKeepsItsOldRate` |
| nieaktualny kurs: próg 4, 6 lub 8 dni, bieżąca godzina albo czas udanego pobrania zamiast czasu próby, odwrócona różnica dni, nieczytelna data uznana za starą | `rateOlderThanAWeekIsOutdated` i `oldRateIsOutdatedOnlyAfterAnAttemptToRefreshIt` |

Dalej obowiązuje: bez zaliczonych testów nie ma APK, a testy jednostkowe idą w tym samym poleceniu co kompilacja.

## Część 2: ekran wykresu

Stan: kod napisany 19.12.2026, sprawdzony testami i na prawdziwych serwerach, jeszcze nie na telefonie. Sekcje poniżej opisują to, co powstało; czym różni się od pierwszego planu, zbiera sekcja „Zmiany względem planu”.

### Wejście i nawigacja

- **Przycisk „Wykres”** w nowym wierszu na dole karty ceny (`PriceCard`), po prawej. „Odśwież teraz” stoi w tym samym wierszu po lewej, gdy jest widoczny. W trybie na żywo go nie ma, a „Wykres” jest zawsze. Przy dużej czcionce przyciski stają jeden pod drugim.
- **`ChartActivity`:** osobna aktywność (`exported="false"`, rodzic `MainActivity`). Ekran główny zostaje pod spodem razem z niezapisanymi zmianami.
- `attachBaseContext` jak w `MainActivity` (`AppTheme.wrap(AppLanguage.wrap(base))`). Bez tego na Androidzie 8–12 wykres byłby w języku i motywie systemu.
- **Bez `configChanges`** w manifeście: obrót odtwarza tylko `ChartActivity`. Okres, dane i trwające pobieranie trzyma `ChartModel` (`ViewModel`), więc obrót niczego nie przerywa ani nie pobiera ponownie. Okres jest też w `onSaveInstanceState`, na wypadek gdy Android zamknie aplikację w tle.
- Waluta przychodzi w `Intent` z karty ceny, także niezapisana.
- Powrót: strzałka ← albo systemowe „wstecz”; w pełnym ekranie pierwsze „wstecz” zamyka pełny ekran.
- **Dotknięcie powiadomienia** podczas oglądania wykresu zamyka wykres i wraca do istniejącego ekranu głównego, bez drugiej kopii: `Notifications.openAppIntent` ma `FLAG_ACTIVITY_CLEAR_TOP`. Numer `RC_OPEN` zmienił się z 0 na 3, bo `FLAG_UPDATE_CURRENT` podmienia w istniejącym `PendingIntent` tylko dodatki, a nie flagi. Z numerem 0 nowa flaga nie zadziałałaby na telefonie, który pamięta `PendingIntent` z wersji 1.1.14.
- Powrót z wykresu działa jak powrót do aplikacji z każdego innego miejsca (`onResume` → odświeżenie przy otwarciu, najwyżej raz na minutę). To istniejące zachowanie, bez zmian.

### Waluta i progi

- Wykres pokazuje walutę z karty ceny; osobnego przełącznika nie ma.
- Linie progów (min, max) są tylko wtedy, gdy waluta wykresu jest zapisaną walutą alertów, a **monitorowanie jest włączone**. Zawsze pokazują zapisane wartości (`Prefs.minPrice`, `maxPrice`), nie wpisane bez „Zapisz”. Powód jest jeden: linia nie może pokazywać alertu, który nie działa. „Zatrzymaj” w powiadomieniu usuwa linie od razu. Nieustawiony próg nie ma linii.
- Waluta wykresu inna niż zapisana: wykres normalnie, bez linii, a pod wykresem jeden wiersz, np. „Alerty są ustawione w PLN – ich progi widać na wykresie w PLN”. Tę samą zasadę stosuje dziś karta ceny (`AlertLogic.cardZone`). Pozioma linia przeliczona dzisiejszym kursem byłaby błędna dla przeszłości, bo próg w PLN wyrażony w EUR zmienia się razem z kursem.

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
- Hosty Binance jak w `PriceSources` (`api.binance.com`, potem `data-api.binance.vision`). Następny host przy każdym błędzie oprócz 429 i 418.
- **Para bez bieżących cen:** okres kończy się teraz, a ostatnia świeca zamknęła się ponad dobę temu (para zawieszona), albo Binance odpowiada HTTP 400 „Invalid symbol” (para wycofana). To błąd źródła. Dla ARS nie ma zapasu: „Wykres niedostępny dla ARS”.
- Pierwsza świeca późniejsza niż początek okresu (ARS): wykres od pierwszego punktu i dopisek „Dane od {data}”, z dniem, w którym zaczęła się ta świeca. Przyciski okresów nie są wyszarzane. Późniejsza o ponad dwie świece, bo nowa może się zacząć w trakcie pobierania, a zegar telefonu trochę się spóźniać.
- Luk (przerwa dłuższa niż 3 interwały) nie łączyć linią.

### Zapytanie i punkty

```
{host}/api/v3/klines?symbol={SYMBOL}&interval={INTERVAL}&limit={N}
```

- Dla okresów z przycisków wystarczy `limit`: najnowsze N świec, z których ostatnia jeszcze trwa. Dla własnego zakresu `startTime`, `endTime` i `limit=1000`.
- Z każdej świecy brane są indeksy 0 (openTime), 2 (high), 3 (low), 4 (close) i 6 (closeTime).
- **Punkt linii = koniec świecy i cena zamknięcia:** czas = `closeTime + 1 ms`, ale nie później niż teraz, więc ostatni punkt to „teraz” i bieżąca cena. Przy czasie otwarcia świeca tygodniowa byłaby przesunięta o 6 dni, a dymek pokazywałby poniedziałek dla ceny z niedzieli.
- `HistorySources.kt` pobiera i pamięta, a `ChartMath.kt` to czyste funkcje odczytu i obliczeń, objęte testami. Odpowiedzi czyta własny, krótki kod, bo `org.json` Androida nie działa w testach jednostkowych. Odpowiedź ucięta albo inna niż świece to błąd.

### Okresy

Rząd `FilterChip` przewijany poziomo; domyślnie 7 dni, ostatni wybrany okres zapamiętany w `Prefs` (`chart_period`). Rząd zaczyna się obok wybranego przycisku, a dotknięty przycisk ucięty na krawędzi wjeżdża cały na ekran.

| Okres | Interwał | `limit` |
| --- | --- | --- |
| 24 h | `5m` | 288 |
| 7 dni | `30m` | 336 |
| 30 dni | `2h` | 360 |
| 90 dni | `6h` | 360 |
| 1 rok | `1d` | 365 |
| 5 lat | `3d` | 609 |
| Wszystko | `1w` | 1000 (zwraca wszystkie, ok. 488 świec od 14.08.2017) |

**Własny zakres:** przycisk „Zakres…” w górnym pasku, po prawej. Po wyborze pokazuje zakres, np. „03.03–17.05.2025”, a żaden przycisk okresu nie jest zaznaczony.

- `DateRangePicker` z Material3 (w BOM 2024.12.01 wymaga `@OptIn(ExperimentalMaterial3Api::class)`); wybrany tylko jeden dzień to wykres tego dnia,
- daty od–do włącznie, od 00:00 pierwszego dnia do 23:59:59 ostatniego (albo do teraz), w strefie telefonu,
- przyszłe daty zablokowane; najwcześniejsza data to 17.08.2017, a dla ARS 21.06.2023 – pierwszy dzień BTC/ARS,
- interwał = najmniejszy z `5m, 15m, 30m, 1h, 2h, 4h, 6h, 12h, 1d, 3d, 1w`, przy którym świec jest najwyżej 1000 (`pickInterval`),
- zakres nie jest zapamiętywany po zamknięciu wykresu.

### Przeliczanie kursami EBC

**Kursy** z wszystkich dni od 1999 r. są w jednym pliku EBC, spakowanej tabeli `Date,USD,JPY,…` z najnowszym dniem na początku:

```
https://www.ecb.europa.eu/stats/eurofxref/eurofxref-hist.zip
```

- **Czytany jest tylko początek pliku**, do dnia potrzebnego na wykresie; dalej pobieranie się przerywa. Z 630 KB potrzeba 3 KB dla tygodnia, 24 KB dla roku, 116 KB dla 5 lat i 218 KB od 2017 r. Inna kolejność dni niż od najnowszego to błąd, bo czytanie skończyłoby się za wcześnie bez śladu.
- Dlaczego nie API, z którym można poprosić o konkretne lata: 19.12.2026 jeden rok przychodził po 11–31 s, a raz nie przyszedł przez 40 s. Pierwszy test wykresu na prawdziwych serwerach nie przeszedł właśnie przez to. Cały plik przychodzi w 0,7 s.
- Kursy od początku okresu minus 7 dni: w dni wolne ich nie ma, więc wykres może zaczynać się kursem sprzed weekendu lub świąt.
- W pamięci procesu przez godzinę, osobno dla waluty; kursy dłuższego okresu służą też krótszym. Niepełnej odpowiedzi aplikacja nie zapamiętuje, żeby „Spróbuj ponownie” mogło pomóc.

**Kurs w chwili punktu:**

- dla każdego dnia, w którym są oba kursy: `USD→X = X_za_EUR ÷ USD_za_EUR` (dla EUR `1 ÷ USD_za_EUR`),
- kurs z dnia D należy do chwili D, 14:10 czasu Frankfurtu (`Europe/Berlin`): EBC ustala kursy ok. 14:10, a publikuje ok. 16:00,
- między dwoma kolejnymi kursami interpolacja liniowa, która przeskakuje weekendy i święta TARGET; po ostatnim znanym kursie i przed pierwszym kurs stały,
- przerwa w kursach dłuższa niż 7 dni to błąd: lepszy brak wykresu niż wykres z cenami przeliczonymi złym kursem,
- punkt w walucie X: `close × USD→X(t)`; high i low tym samym kursem.

Dlaczego interpolacja, a nie kurs z danego dnia: przy kursie stałym przez dobę wykres 24 h ma skok o północy. Dzienna zmiana kursu (0,2–0,6%) to 10–30% wysokości osi, czyli pozorny ruch BTC.

### Oś Y, siatka, najniższa i najwyższa cena

- **Zakres osi:**
  1. od najniższego do najwyższego punktu linii,
  2. jeśli ta rozpiętość jest mniejsza niż 2% średniej ceny okresu, poszerzona symetrycznie do 2% (wartość do dostrojenia w testach) – spokojny dzień nie może wyglądać jak krach,
  3. plus 5% rozpiętości na górze i na dole; nigdy poniżej zera.
- **Siatka:** 3–5 linii na okrągłych kwotach (krok 1, 2, 2,5 lub 5 × 10ⁿ). Etykiety po prawej: skrócone według języka aplikacji (`CompactDecimalFormat`, styl SHORT: „82,5 mln”, „100K”, „19.6万”), ale tylko gdy są wyraźnie krótsze od pełnych. „45 000” czyta się łatwiej niż „45 tys.”, a zajmuje tyle samo miejsca. Cyfr jest tyle, żeby sąsiednie etykiety się różniły.
- **Linie progów:**
  - max zielona, min czerwona; ciągłe, 1,5 dp, ok. 50% przezroczystości, pod linią ceny,
  - etykieta „max 80 000” nad swoją linią, „min 50 000” pod swoją, przy lewej krawędzi, w kolorze linii – przy bliskich progach się nie zderzą; słowo, nie tylko kolor,
  - próg poza zakresem osi: oś się nie rozciąga, a etykieta stoi przy górnej lub dolnej krawędzi ze strzałką ↑ / ↓.
- **Najniższa i najwyższa cena w okresie** (pod wykresem, z datą): z pól low i high świec po przeliczeniu, nie z cen zamknięcia, bo na dłuższych okresach prawdziwe skrajne ceny bywają kilka procent dalej. O chwili wiadomo tylko tyle, ile mówi świeca: dla najkrótszych jest godzina, dla dłuższych dzień albo dni („14–16 lut”). Dane z CoinGecko nie mają świec, więc wtedy skrajne ceny bierzemy z punktów.

### Oś X i daty

- Etykiety na pełnych godzinach, dniach, miesiącach lub latach, w strefie czasowej telefonu; najwyżej 5. Gdy się nie mieszczą (duża czcionka), rysowana jest co druga lub co trzecia.
- Format ze szkieletów przez `DateFormat.getBestDateTimePattern(locale, …)`, jak w `formatTime` w `Format.kt`. Kolejność, zegar 12/24 h i odmiana miesięcy idą wtedy za językiem aplikacji; stałe wzorce (`HH:mm`, `d MMM`) psują zegar 12-godzinny i daty po japońsku.

| Długość okresu | Szkielet | PL | EN |
| --- | --- | --- | --- |
| do 2 dni | `jm` | 14:00 | 2:00 PM |
| do 6 miesięcy | `MMMd` | 18 gru | Dec 18 |
| do 2 lat | `MMM`, w styczniu `yMMM` | gru, sty 2026 | Dec, Jan 2026 |
| dłużej | `y` | 2026 | 2026 |

- **Dymek:** data i godzina punktu (szkielet `MMMdjm`, w innym roku z rokiem, a dla świec od 3 dni `yMMMd`) i pełna cena (`formatPrice`). Punkt to koniec świecy, a Binance liczy doby w UTC, więc przy okresie „1 rok” dymek pokazuje w Polsce godzinę 01:00 (latem 02:00).
- Nazwy okresów i zakresy dat składa ICU Androida (`DateIntervalFormat`, `MeasureFormat`). Aplikacja używa tych klas tylko na wykresie, dlatego błąd którejkolwiek daje prostszy napis i wpis w logu zamiast zamknięcia aplikacji.

### Ekran

Od góry:

1. Górny pasek: ←, „BTC/{WALUTA}”, po prawej „Zakres…”.
2. Nagłówek: cena z ostatniego punktu wykresu (nie z karty) i zmiana względem pierwszego punktu, kwotowo i w %, ze znakiem. Kolor: zielony przy wzroście, `colorScheme.error` przy spadku. Przy dotyku nagłówek pokazuje wskazany punkt i nie zmienia wysokości, żeby wykres nie skakał pod palcem.
3. Rząd okresów.
4. Wykres na pełną szerokość. Obszar danych ma proporcję 2:1 (etykiety osi poza nim), więc ten sam ruch ceny wygląda tak samo na telefonach o różnej szerokości; najwyżej 60% wysokości ekranu, gdy telefon leży poziomo. Przycisk „Pełny ekran” (rysowana ikona, nie ma jej w `material-icons-core`) stoi w rogu między osiami, gdzie nie zasłania ani linii, ani etykiet.
5. Pod wykresem: najniższa i najwyższa cena w okresie, w razie potrzeby wiersz o progach w innej walucie i dopisek „Dane od…”, na końcu linia źródła.

**Linia źródła** kończy się godziną ostatniej ceny, bo wykres nie odświeża się w trakcie oglądania (zakres z przeszłości godziny nie ma):

- USD: „Binance BTC/USDT · interwał 1 doba · 12:54:58”,
- inne waluty: „Binance BTC/USDT, przeliczone kursem referencyjnym EBC · interwał 1 doba · 12:54:58”,
- ARS: „Binance BTC/ARS · interwał 1 tydz. · 12:54:58”,
- zapas: „CoinGecko (Binance niedostępny) · Powered by CoinGecko · 12:00:00”.

**Rysowanie:** linia ceny jako `Path`, 2 dp, w `colorScheme.primary`, pod nią delikatny gradient do przezroczystości. Siatka i etykiety w kolorach z `MaterialTheme.colorScheme`, żeby działał tryb ciemny. Bez bibliotek wykresów i bez `material-icons-extended`.

**Dotyk:** dotknięcie pokazuje pionową linię przy najbliższym punkcie i dymek na 3 sekundy; po przytrzymaniu linia idzie za palcem, a puszczenie ją chowa. Przesunięcie palca od razu w górę lub w dół przewija ekran jak zwykle. Przygaszony wykres (ładowanie, błąd) nie reaguje.

**Pełny ekran:**

- przycisk na wykresie ustawia `requestedOrientation = SCREEN_ORIENTATION_SENSOR_LANDSCAPE` i ukrywa paski systemowe (`WindowInsetsControllerCompat`, pokazywanie gestem); nagłówek i okresy stoją w jednym wierszu nad wykresem, który zajmuje resztę ekranu,
- wyjście przyciskiem lub „wstecz” przywraca `SCREEN_ORIENTATION_UNSPECIFIED` i paski,
- przy wejściu na ekran wykresu orientacja nie jest wymuszana,
- tablety (najkrótszy bok ≥ 600 dp) po przejściu na `targetSdk 36` ignorują wymuszoną orientację; pełny ekran działa wtedy w bieżącej.

**Dostępność:** `contentDescription` z podsumowaniem, np. „Cena BTC w PLN, 7 dni: od 380 000 do 412 000, zmiana +3,2%”.

### Sieć, błędy, cache

- **Osobny klient** dla wykresu: własny `OkHttpClient` (połączenie 10 s, odczyt 20 s, całość 30 s), nie `Http.client.newBuilder()`, bo ten dzieliłby z alertami kolejkę zapytań. Własna funkcja zwraca kod HTTP i `Retry-After`. `Http.get` i jego limity zostają bez zmian, bo korzystają z nich alerty.
- Połączenie zerwane w połowie odpowiedzi też kończy się błędem. OkHttp tylko zapisałby taki wyjątek w logu, a wykres ładowałby się bez końca.
- **Zapas – CoinGecko**, tylko dla BTC/USDT:
  - zapytanie `/api/v3/coins/bitcoin/market_chart/range?vs_currency=usd&from=…&to=…`, bez klucza; klucz Demo API byłby publiczny w kodzie open source,
  - nie dla ARS: CoinGecko liczy peso innym kursem (19.12.2026 o 7% niżej niż BTC/ARS na Binance), więc linia progu leżałaby w złym miejscu,
  - tylko okresy do 365 dni, bo starsze dane wymagają płatnego klucza (HTTP 401). „5 lat”, „Wszystko” i dni sprzed ponad roku kończą się wtedy komunikatem „Nie udało się pobrać wykresu”, bo roczny wykres pod przyciskiem „5 lat” wprowadzałby w błąd,
  - dokładność dobiera CoinGecko: do 90 dni punkty co godzinę (także dla 24 h), dłużej co dzień,
  - najwyżej 1 zapytanie na 30 s, bez automatycznego ponawiania; limit kilku zapytań na minutę wykres dzieli z ceną dla alertów.
- **HTTP 429 lub 418** (Binance, CoinGecko): bez ponawiania i bez pytania innego serwera. Komunikat podaje godzinę, a „Spróbuj ponownie” jest do niej nieaktywne; czas z `Retry-After`, bez niego minuta. Na sieci komórkowej wiele telefonów może dzielić jeden adres IP.
- **Stany ekranu** (żaden nie blokuje powrotu):

  | Stan | Co widać |
  | --- | --- |
  | ładowanie dłuższe niż 0,15 s | pasek postępu; poprzedni wykres przygaszony |
  | dane | wykres i nagłówek |
  | brak danych | „Brak danych dla tego okresu” |
  | błąd | krótki komunikat i „Spróbuj ponownie”; starszy wykres tego samego okresu zostaje przygaszony |

  Komunikaty błędów:

  | Przyczyna | Komunikat |
  | --- | --- |
  | brak internetu (`NoInternetException`, jak w `PriceSources`) | „Brak internetu – nie udało się pobrać wykresu” |
  | Binance działa, a kursów EBC nie ma | „Brak kursu EBC – nie można przeliczyć ceny na PLN” |
  | para bez bieżących cen | „Wykres niedostępny dla ARS” |
  | za dużo zapytań | „Za dużo zapytań – spróbuj ponownie po 14:05:12” |
  | inny błąd serwera | „Nie udało się pobrać wykresu (HTTP 500)” |

  Szczegóły trafiają do logu (znacznik `Chart`, widoczny przez adb).
- Zmiana okresu anuluje trwające pobieranie (anulowanie korutyny przerywa zapytanie), żeby stara odpowiedź nie nadpisała nowej.
- **Pamięć procesu**, nic na dysku:
  - ceny: klucz to symbol, interwał i zakres; 20 wpisów, najdawniej użyte usuwane pierwsze,
  - ważność: 1 minuta dla okresów kończących się „teraz”; zakresy w całości z przeszłości nie wygasają,
  - przy powrocie do `ChartActivity` (`onStart`) ponowne pobranie, jeśli dane wygasły; poza tym bez automatycznego odświeżania.

### Zmiany względem planu

| Plan z 18.12.2026 | Jak jest i dlaczego |
| --- | --- |
| kursy z API EBC, latami, równolegle | jeden plik z historią, czytany od najnowszego dnia; API odpowiadało po 11–31 s albo wcale |
| CoinGecko także dla ARS | bez zapasu dla ARS, bo cena różni się o 7% |
| linie progów zawsze w zapisanej walucie | tylko gdy monitorowanie jest włączone |
| klient z `Http.client.newBuilder()` | osobny, żeby nie dzielić kolejki zapytań z alertami |
| okres i pełny ekran w `rememberSaveable` | okres i dane w `ViewModel`, który przeżywa obrót; w `rememberSaveable` został pełny ekran i otwarty kalendarz |
| przycisk pełnego ekranu na wykresie, nagłówek nałożony na wykres | przycisk w rogu między osiami, nagłówek nad wykresem – nic nie zasłania linii |
| etykiety osi zawsze skrócone | skrócone tylko wtedy, gdy oszczędzają miejsce |
| obie etykiety progów nad linią | min pod swoją linią |
| samo `FLAG_ACTIVITY_CLEAR_TOP` | razem z nowym numerem `RC_OPEN` |

Przyjęte 19.12.2026: linie progów tylko przy włączonym monitorowaniu, brak zapasu dla ARS i większy APK.

### Rozmiar APK

Założenie „mniej niż 100 KB więcej” nie jest spełnione, ale przyrost o 267 KB jest przyjęty. Pomiar wersji release z 19.12.2026:

| Wersja | Rozmiar | Przyrost |
| --- | --- | --- |
| bez wykresu | 1440 KB | – |
| **z wykresem** | **1707 KB** | **+267 KB** |
| z wykresem, bez kalendarza | 1594 KB | +154 KB |
| z wykresem, napisy bibliotek tylko w językach aplikacji | 1520 KB | +80 KB |

- Kalendarz z Material3 to 113 KB, głównie napisy w ponad 70 językach. Resztę zajmuje kod wykresu, części Compose, których aplikacja dotąd nie używała, i nowe teksty w 12 językach.
- Ostatni wariant to jeden wiersz w `app/build.gradle.kts` (`resourceConfigurations`). Zmienia jednak całą aplikację. Gdy pierwszego języka telefonu aplikacja nie ma, mogłaby pokazać się w następnym z listy telefonu zamiast po angielsku. Dlatego zostaje bez zmian.

## Stare błędy w pobieraniu ceny

Były już w 1.1.14, a wyszły na jaw 19.12.2026 przy pracy nad wykresem. Poprawki są w osobnych commitach:

- **Zerwane połączenie** (`Http.get`): gdy połączenie zerwało się albo zamilkło w połowie odpowiedzi, zapytanie nigdy się nie kończyło. Sprawdzanie okresowe traciło wtedy po 25 s całe sprawdzenie, a w trybie „Na żywo” kursy walut mogły przestać się odświeżać aż do restartu aplikacji albo zapisania ustawień. Teraz takie zapytanie kończy się błędem: cenę podaje następny serwer, a kursy pobiera następna próba.
- **ARS z CoinGecko** (`PriceSources.fetchRest`): gdy Binance nie działał, cena w ARS pochodziła z CoinGecko, który liczy peso innym kursem (19.12.2026: 75 916 957 zamiast 81 801 396 ARS, o 7% mniej), i mogła wywołać fałszywy alert min. Teraz aplikacja bierze cenę w ARS tylko z Binance. Gdy jej nie dostanie, przez 15 minut używa ostatniej, a potem pokazuje „Brak aktualnej ceny w ARS” i ponawia sprawdzenie jak po każdym błędzie. W EUR, JPY, MXN, BRL i TRY cena z CoinGecko różniła się najwyżej o 0,8%, więc zapas zostaje.

## Zmiany w istniejącym kodzie (lista zamknięta)

| Plik | Zmiana |
| --- | --- |
| `Http.kt` | parametr `accept` z wartością domyślną jak dziś; zerwane połączenie to błąd („Stare błędy w pobieraniu ceny”) |
| `NbpRates.kt` → `FxRates.kt` | EBC, nowy zapis, migracja, błąd w logu |
| `Currencies.kt` | nowe nazwy `fxFallback`, `needsFx`; `fxFallback` mówi też, czy wolno wziąć cenę z CoinGecko |
| `Prefs.kt` | nowy klucz kursów (stare tylko do odczytu), `chart_period` |
| `PriceState.kt`, `PriceProcessor.kt`, `PriceMonitorService.kt` | przepięcie na `FxRates`, bez zmian logiki |
| `MainScreen.kt` | `SourceLines` (EBC, „Powered by CoinGecko”, napis o nieaktualnym kursie), wiersz z przyciskiem „Wykres” w `PriceCard` |
| `Notifications.kt` | `FLAG_ACTIVITY_CLEAR_TOP` w `openAppIntent` i nowy numer `RC_OPEN` |
| `PriceSources.kt` | komentarz NBP → EBC (część 1); lista hostów Binance `internal` zamiast `private`, bez zmiany zawartości (część 2); CoinGecko bez ARS i parametr `get` dla testów („Stare błędy w pobieraniu ceny”) |
| `app/build.gradle.kts` | komentarz NBP → EBC (część 1) |
| `AndroidManifest.xml` | nowa `ChartActivity`; `MainActivity` bez zmian |
| `res/values*/strings.xml` | nowe i zmienione teksty w 12 językach |
| `.gitattributes` | wzorce testów (`app/src/test/resources`) bez zamiany końców linii – zrobione 18.12 |

Reszta to nowe pliki: `ChartActivity.kt` (aktywność i `ChartModel`), `ChartScreen.kt`, `ChartFormat.kt` (kwoty i daty na wykresie), `ChartMath.kt`, `HistorySources.kt`, trzy ikony (`ic_back`, `ic_fullscreen`, `ic_fullscreen_exit`) i testy. Każda inna zmiana w istniejących plikach wymaga uzasadnienia.

## Tłumaczenia

Każdy nowy tekst jako zasób w `values/strings.xml` (angielski) i w 11 pozostałych językach: `pl`, `cs`, `de`, `es`, `fr`, `it`, `ja`, `pt`, `tr`, `uk`, `zh`. Żadnych tekstów w kodzie; daty i liczby w języku aplikacji (`AppLanguage`).

## Wersje, testy, wydanie

**Kolejność pracy:** najpierw część 1 z testami jednostkowymi, potem wykres, w osobnych commitach. Obie części idą do jednej serii kompilacji testowych: 1.2 (`versionCode` 17), potem 1.2.1, 1.2.2… Każda kompilacja testowa ma własny numer.

**Testy jednostkowe** (JUnit, przy każdej kompilacji; prawdziwe odpowiedzi serwerów zapisane bajt w bajt w `app/src/test/resources`):

- `NbpBaselineTest` i `EcbRatesTest` – opisane w części 1 („Zabezpieczenia przed kodem”),
- `HttpTest` – kod sieciowy alertów i kursów, z serwerem na tym samym komputerze: treść i kod odpowiedzi, połączenie zerwane w połowie, anulowanie, limity czasu,
- `PriceSourcesTest` – o co i w jakiej kolejności pyta sprawdzanie ceny w każdej walucie, ARS nigdy z CoinGecko; jaki błąd widać, gdy zawiodą wszystkie serwery,
- `KlinesParseTest` – indeksy świecy, ostatni punkt to teraz, zegar telefonu spóźniony lub spieszący o godzinę, brak świec, odpowiedź ucięta albo inna niż świece; punkty z CoinGecko,
- `EcbHistoryTest` – plik z historią kursów: te same kursy co w pliku dziennym, czytany tylko potrzebny początek, dni bez kursu, inna kolejność dni, plik ucięty albo inny,
- `ChartMathTest`:
  - kurs w chwili punktu: dzień roboczy, weekend i święta, przed pierwszym i po ostatnim kursie, brak skoku o północy, dziura w kursach; ceny w PLN zgodne z policzonymi ręcznie,
  - oś Y (margines 5%, minimum 2%) i okrągłe linie siatki,
  - linie progów: ta sama i inna waluta, wyłączone monitorowanie, próg poza osią,
  - etykiety czasu, także w dniu zmiany czasu; `pickInterval` – zawsze najwyżej 1000 świec; luki; najbliższy punkt,
- `HistorySourcesTest` – udawany internet: o co wykres pyta dla każdego okresu i waluty, drugi serwer Binance, HTTP 429 i `Retry-After`, CoinGecko, para zawieszona i wycofana, brak internetu, brak kursów EBC, co i jak długo jest w pamięci, zmiana okresu w trakcie pobierania, połączenie zerwane w połowie odpowiedzi.

**Testy na prawdziwych serwerach** (`EcbLiveTest` i `ChartLiveTest`, na żądanie, przed każdą kompilacją testową): każda waluta, każdy okres i dni z przeszłości, a do tego CoinGecko w zastępstwie Binance.

**Test nocny** (najważniejszy dla części 1, 4 urządzenia):

- aktualizacja z 1.1.14 bez czyszczenia danych (migracja); na jednym urządzeniu w trybie samolotowym przy pierwszym sprawdzeniu po aktualizacji,
- waluty alertów: co najmniej PLN, EUR i USD; jedno urządzenie bez stałego powiadomienia,
- rano przez adb:
  - wszystkie sprawdzenia,
  - ceny w PLN zgodne z BTC/USDT × kurs EBC,
  - data kursu w podpisie zmienia się po 16:00 na bieżący dzień roboczy, czyli kursy się odświeżają. W dni bez kursów EBC (25–26.12, 1.01) data słusznie stoi.

**Testy wykresu** (w dzień):

- każdy okres w USD, PLN, EUR i ARS; tryb jasny i ciemny; języki pl, en i ja,
- 2–3 punkty w PLN sprawdzone ręcznie z kursem EBC z ich dnia,
- obrót i pełny ekran (także przy wyłączonym autoobracaniu); wyjście z pełnego ekranu bez ponownego pobierania,
- waluta zmieniona na karcie bez „Zapisz”:
  - wykres w tej walucie, bez linii progów, z wierszem o walucie alertów,
  - po powrocie niezapisane zmiany na ekranie głównym zostały,
- dotknięcie powiadomienia podczas oglądania wykresu otwiera ekran główny bez drugiej kopii („wstecz” z ekranu głównego zamyka aplikację),
- tryb samolotowy: komunikat i działające „Spróbuj ponownie”,
- APK release większy najwyżej o ok. 270 KB niż bez wykresu (zob. „Rozmiar APK”),
- Android 8–12 (język i motyw `ChartActivity`): żadne urządzenie testowe go nie ma. Ekran i wszystkie napisy na Androidzie 8 są sprawdzone tylko na komputerze, w bibliotece testowej Robolectric.

**Wydanie:**

- po testach jako „beta”: na GitHubie wydanie oznaczone „Pre-release”, a 1.1.14 zostaje „Latest”, dopóki beta się nie sprawdzi,
- aplikacja pokazuje zwykły numer wersji,
- do F-Droid (luty) idzie wersja stabilna,
- wpisy w `CHANGELOG.md`, `docs/pl/CHANGELOG.md` i changelogach fastlane (`<versionCode>.txt`); wzmianka o wykresie i nowy rozmiar APK w README, wykres w opisie fastlane.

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
- [ ] Każdy okres to jedno zapytanie do Binance, a dla walut innych niż USD i ARS najwyżej raz na godzinę plik EBC.
- [ ] Wykres w PLN z ostatniego roku używa kursów EBC z dni punktów (2–3 daty sprawdzone ręcznie).
- [ ] Wykres 24 h nie ma skoku o północy.
- [ ] Linie progów są tylko w zapisanej walucie alertów i przy włączonym monitorowaniu, a w innej walucie jest wiersz z wyjaśnieniem.
- [ ] Próg poza osią ma strzałkę przy krawędzi.
- [ ] Dotyk pokazuje datę i cenę najbliższego punktu.
- [ ] Obrót i pełny ekran nie gubią okresu i nie pobierają danych ponownie; pełny ekran działa przy wyłączonym autoobracaniu.
- [ ] Tryb samolotowy daje czytelny komunikat i działające „Spróbuj ponownie”.
- [ ] Dotknięcie powiadomienia podczas oglądania wykresu wraca do ekranu głównego bez drugiej kopii.
- [ ] Wykres ma te same proporcje na telefonach o różnej szerokości; dzień z wahaniem poniżej 1% nie wypełnia całej wysokości.
- [ ] Wykres w ARS zaczyna się od pierwszej świecy BTC/ARS, z dopiskiem „Dane od…”.

Całość:

- [ ] `PriceMonitorService`, alerty i powiadomienia działają bez zmian (poza sekcją „Stare błędy w pobieraniu ceny”), a wszystkie testy przechodzą.
- [ ] Nie ma nowych zależności, a APK release rośnie najwyżej o ok. 270 KB (zob. „Rozmiar APK”).

## Makieta

[makieta-wykresu.png](makieta-wykresu.png) pokazuje układ: okres 1 rok, USD, progi Max 80 000 i Min 50 000, przebieg ceny zmyślony. Różnice względem tego tekstu:

- dochodzi przycisk „5 lat”, „Zakres…” jest w górnym pasku, a „Pełny ekran” w rogu między osiami,
- tytuł „BTC/USD” zamiast „Wykres BTC/USD”, żeby zostało miejsce na „Zakres…”,
- oś X według tabeli z sekcji „Oś X i daty”: zamiast „gru '25” będzie „gru”, „sty 2026”,
- linia ceny w kolorze aplikacji (`colorScheme.primary`), nie niebieska,
- najniższa i najwyższa cena pochodzą z low i high świec.

## Źródła i licencje

- **Binance:** publiczne API danych rynkowych (świece BTC/USDT i BTC/ARS), jak dziś dla ceny bieżącej.
- **EBC:** dane wolno wykorzystywać bezpłatnie, z podaniem EBC jako źródła ([zasady](https://www.ecb.europa.eu/services/disclaimer/html/index.en.html)); spełniają to podpisy „kurs EBC”.
- **CoinGecko:** wymagany dopisek „Powered by CoinGecko”; danych nie przechowywać dłużej niż dobę ([warunki API](https://www.coingecko.com/en/api_terms)).
- **Bitstamp – nie używamy.** Bez osobnej umowy ich warunki zabraniają pobierania, zapisywania i wyświetlania danych rynkowych Bitstamp oraz łączenia ich z danymi innych giełd ([Bitstamp Ltd](https://www.bitstamp.net/legal/terms-of-use/ltd/), [Bitstamp Europe S.A.](https://www.bitstamp.net/legal/terms-of-use/sa/), [API](https://www.bitstamp.net/api/)). Na liniowej osi historia 2011–2017 i tak byłaby płaską kreską (ceny poniżej 1% wysokości), więc „Wszystko” zaczyna się 17.08.2017.

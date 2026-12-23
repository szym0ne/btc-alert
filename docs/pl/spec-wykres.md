# BTC Alert – kursy EBC i ekran wykresu (specyfikacja)

Stan na 23.12.2026: wydanie 1.2.9, razem z poprawkami z wersji testowych 1.2.1–1.2.9, i wersje testowe 1.2.10 (dni z kalendarza zostają przez godzinę, data w telefonie cofnięta po pomyłce) i 1.2.11 (przycisk „Zakres…” na szarym tle, z ikoną kalendarza). Poprawiona wersja szkicu z czatu, po sprawdzeniu z kodem 1.1.14 i z API na żywo. Makieta: [makieta-wykresu.png](makieta-wykresu.png); czym różni się od tego tekstu, opisuje sekcja „Makieta”.

## Cel i zasady

Dwie części, wydane razem po jednej serii wersji testowych (1.2, 1.2.1…):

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
- **Odświeżanie jak dziś:** najwyżej raz na godzinę (od 1.2.6 zamiast tego raz na dzień roboczy, przy pierwszym sprawdzeniu po 16:00 czasu we Frankfurcie, a bez kursu z tego dnia znowu – zob. „Wersje, testy, wydanie”); przy błędzie zostaje poprzedni kurs, żeby awaria EBC nie blokowała alertów. Kolejność w `PriceProcessor.checkOnce` bez zmian: kurs przed ceną, w tym samym limicie 25 s. Błąd odświeżenia trafia do logu (`Log.w`), żeby odczyt przez adb go pokazał – `NbpRates` połykał go bez śladu.
- **Waluta, której brakuje w odpowiedzi,** zachowuje poprzedni kurs: nowe kursy scalać z zapisanymi, nie zastępować całości. Od 1.2.1 zachowuje też jego datę (`Rates.older`, `dateOf`), więc po tygodniu ma czerwony napis z następnego punktu. W 1.2 stary kurs dostawał nową datę.
- **Data kursu** to `time` z pliku. EBC publikuje kursy ok. 16:00 czasu środkowoeuropejskiego w dni robocze TARGET (bez 1.01, Wielkiego Piątku, Poniedziałku Wielkanocnego, 1.05, 25 i 26.12). Rano najświeższy jest więc kurs z poprzedniego dnia roboczego, tak jak z NBP przed południem.
- **Nieaktualny kurs** (dodane 19.12.2026): gdy kurs jest starszy niż 7 dni mimo próby odświeżenia, pod linią z kursem na karcie ceny stoi czerwony napis „Kurs nieaktualny – nie udało się pobrać nowszego” (`main_fx_stale`, 12 języków). Przeliczanie, alerty i powiadomienia się nie zmieniają. Najdłuższa zwykła przerwa EBC to 5 dni (Wielkanoc, Boże Narodzenie), więc napis oznacza trwały problem, np. zmianę adresu pliku. Kurs zapamiętany dawno temu (aplikacja długo nieużywana) pokazuje go dopiero po nieudanej próbie odświeżenia, żeby napis nie mignął zaraz po otwarciu aplikacji (`Rates.triedAt`, `FxRates.isStale`).

### Certyfikat EBC na starszych telefonach (1.2.1)

W 1.2 telefony z Androidem 8–14 nie łączyły się z EBC. Wyszło to na Redmi 7 (Android 14) 19.12.2026: cena w PLN po ostatnim kursie NBP, a na wykresie „Brak kursu EBC”. Nowa instalacja nie miałaby ceny w żadnej walucie poza USD i ARS.

- Certyfikat strony EBC wystawia „Sectigo Public Server Authentication Root E46”, który Android ma na liście zaufanych dopiero od wersji 15. API EBC ma tego samego wystawcę, więc by nie pomogło.
- Aplikacja ma w `res/raw` certyfikaty E46 i R46 (R46 na wypadek, gdyby EBC przeszło na klucz RSA), a `res/xml/network_security_config.xml` pozwala im ufać tylko dla `ecb.europa.eu` z poddomenami, obok listy systemu. Inne serwery sprawdza, jak dotąd, sam system. `.gitattributes` oznacza te pliki `-text`.
- Binance i CoinGecko mają wystawców, których zna już Android 8.
- Certyfikat strony EBC jest ważny do 15.02.2027. Przed wydaniem po tej dacie trzeba sprawdzić, czy nowy ma tego samego wystawcę.
- `CertificatesTest` pilnuje odcisków obu certyfikatów i tego, że ufa im tylko EBC. Na żądanie łączy się z każdym serwerem aplikacji z listą certyfikatów Androida 8, takim TLS jak na Androidzie 8–9 i 10–14. Ten test znalazłby błąd z 1.2 przed instalacją.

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
- Od 1.2.1 `main_fx_converted` mówi „wyliczone z kursów EBC (%1$s): …”, bo EBC podaje tylko kursy za 1 EUR, a USD/PLN liczy aplikacja (zasady EBC każą zaznaczyć własne wyliczenia). Dla kursów przeniesionych z 1.1.14 (`Rates.isNbp`) jest „przeliczone po kursie NBP (%1$s): …” (`main_fx_converted_nbp`), dopóki nie przyjdą pierwsze kursy EBC; w 1.2 stał tam „EBC” obok kursu NBP. Napisy w aplikacji mają być krótkie i bez nowych wierszy na karcie, a wyjaśnienia i linki są w README (decyzja użytkownika, 19.12.2026).
- Od 1.2.2 cały kurs, „1 USD = 4,1464 PLN”, składa kod (`SourceLines`) z twardymi spacjami, a teksty w 12 językach mają na niego jedno miejsce (`%2$s`). Za długi napis łamie się więc przed kursem, a nie w środku: na Poco „PLN” stało samo w drugim wierszu (uwaga użytkownika, 20.12.2026).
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

**Celowe błędy w 1.2.1 (20.12.2026).** 59 sztuk, każda osobno na kopii projektu, i wszystkie zostały wykryte:

- 28 przez zwykłe testy: certyfikaty i komu wolno im ufać, uprawnienie `WAKE_LOCK`, teksty, data i pochodzenie kursu, ostatni rok z CoinGecko. Jednego z nich testy na początku nie widziały (komunikat o ostatnim roku przy krótkim okresie, gdy zawiedzie też CoinGecko), więc doszedł brakujący przypadek w `otherReasonsForNoOlderPricesStay`,
- 1 na prawdziwych serwerach: bez certyfikatów Sectigo `theOldestPhonesTrustEveryServer` nie przechodzi, czyli wykryłby błąd z 1.2,
- 30 tylko w symulowanym Androidzie 8 i 14 (Robolectric, poza repozytorium): daty w kalendarzu i „OK”, obrót ekranu, napis i data na karcie, zapis dat kursów, blokada uśpienia od początku sprawdzenia do 5 s po alercie, także gdy skończy się jej limit, a przy przyciskach okresów: wszystkie widoczne w 12 językach, każdy wybiera swój okres, w pełnym ekranie jeden rząd i strzałka dokładnie tam, gdzie coś jest schowane. Pierwsza wersja strzałki przesuwała rząd o pół szerokości i w części języków pomijała jeden przycisk; wykrył to test, zanim powstał plik.

**Celowe błędy w 1.2.2 (20.12.2026).** 23 sztuki, wszystkie w symulowanym Androidzie i wszystkie wykryte: „Zakres…” bez kalendarza, bez dat albo wychodzący z pełnego ekranu, przyciski ruszające się pod palcem, za szeroka cena albo daty, napis „Wybierz daty” na niskim ekranie, kalendarz wyższy niż miejsce między paskami systemowymi, ceny z innych dni niż wybrane, kurs łamany w środku.

**Celowe błędy w 1.2.5 (21.12.2026).** 17 sztuk, wszystkie wykryte: 6 przez zwykłe testy (`ChartMathTest`: kreska przy niewłaściwym progu, w dymku kreski sąsiedniego punktu, min przed max albo tylko jedna z dwóch kresek) i 11 w symulowanym Androidzie: „Zapisz” bez usuwania alertów, usuwające tylko jeden, poza blokadą sprawdzania ceny, usuwające dopiero po zapisie progów albo bez zerowania alertów, przycisk z pominięciem `AlertChecker.save`; dymek bez dopisku, z dopiskiem przy każdym punkcie, z zamienionymi albo jednakowymi napisami „max”/„min” i z odwróconą kolejnością.

**Celowe błędy w 1.2.6 (21.12.2026).** 45 sztuk, wszystkie wykryte: 39 przez zwykłe testy i 6 w symulowanym Androidzie. Zwykłe testy: 27 w samej zasadzie (`EcbRatesTest`: start o 15:00 albo 17:00, start dopiero po 16:00, granica 17:00 przesunięta na 16:00 albo 18:00 albo liczona włącznie, bez weekendu, bez soboty albo bez niedzieli, przed 16:00 publikacja z tego dnia zamiast z poprzedniego, strefa telefonu, UTC albo stałe +01:00 zamiast czasu we Frankfurcie, bez odpowiedzi pytanie przy każdym sprawdzeniu, co godzinę albo z odstępem liczonym od pobrania, pobranie równo o 16:00 uznane za wcześniejsze, kurs z tego dnia uznany za stary albo bez sprawdzenia daty, bez północy, po 17:00 dalej co 5 minut albo już przed 17:00 co godzinę, odstęp bez kursu z tego dnia liczony od pobrania, dziwna data jako stara, 1 albo 10 minut zamiast 5, 30 minut zamiast godziny), 3 w przekazaniu do `isDue` z samą datą (bez próby, próba zamiast pobrania, domyślna próba 0) i 9 w wykresie (`HistorySourcesTest`: stary warunek godziny, bez zasady, bez cofniętego zegara, bez warunku okresu, odwrócona zasada, najstarszy dzień pliku zamiast najnowszego, chwila pobrania 0, próba 0, zasada liczona w chwili pobrania zamiast teraz). Symulacja (`RenderEcbTimeTest`, cały `refreshIfStale` z `Prefs` i udawanym serwerem EBC): zegar zamiast podanej chwili przy decyzji, przy pobraniu albo przy nieudanej próbie, warunek sprzed 1.2.6 (raz na godzinę), nieudana próba niezapisana i nowe kursy niezapamiętane.

**Celowe błędy w 1.2.7 (22.12.2026).** 52 sztuki, wszystkie wykryte. Zasada „nie starszy niż cena na karcie”, 22 sztuki. Zwykłe testy (`HistorySourcesTest`) 12: ta sama chwila uznana za starszą, odwrócone porównanie, bez doliczonej minuty, zasada także dla CoinGecko, tylko dla niego albo także dla dni z przeszłości, chwila z karty nieprzekazana, zawsze albo nigdy z pamięci, nowy wykres niezapamiętany, stary dalej po minucie, pytanie mimo limitu Binance. Symulacja (`RenderModelTest`, `RenderAgainTest` – całe ekrany według zgłoszenia) 10: ekran, model albo pobieranie bez chwili z karty, cena zawsze w USD, chwila ceny w USD przy innej walucie, obrót zmieniający chwilę, powrót bez zasady albo z odwróconą, drugie pobieranie w trakcie pierwszego, chwila z dotknięcia przycisku zamiast z otwarcia.

Ostatni wykres po błędzie i „Odśwież teraz” przy niezapisanej walucie (też 1.2.7), 30 sztuk. Zwykłe testy (`HistorySourcesTest`) 14: 23 albo 25 godzin zamiast 24, doba bez równości albo z minutą więcej, bez usuwania starych, tylko minuta, klucz bez waluty, bez okresu albo bez strefy, wykres niezapamiętany, zapamiętany tylko z Binance albo tylko pierwszy, starszy wykres oddany jako nowy, dni z przeszłości starzejące się jak inne. Symulacja 16: `RenderModelTest` – bez ostatniego wykresu, wykres innego okresu znika albo zastępuje właściwy, brak błędu albo okresu przy starym wykresie; `RenderOldChartTest` (całe ekrany bez internetu: ponowne otwarcie, pełny ekran, powrót, inny okres, internet z powrotem, po dobie) – wykres z innej waluty, godzina pierwszej ceny zamiast ostatniej; `RenderOldLookTest` (4 wielkości telefonu i języki, 3 wielkości czcionki, oba źródła) – godzina także poza pełnym ekranem, wcale, bez sprawdzenia miejsca, przy dniach z przeszłości; `RenderUnsavedTest` (wszystkie waluty z własną parą, przeliczane i zapisane; alert, następne sprawdzenie, brak internetu) – odświeżanie jak do 1.2.6, bez zwykłego sprawdzenia po błędzie, dwa sprawdzenia zamiast jednego, zapisana waluta zamiast wybranej, odwrócony warunek. Poza tym porównanie 288 ekranów z błędem i bez, przed zmianą i po niej: 282 identyczne co do piksela, a 6 to pełny ekran z dopisaną godziną.

**Celowe błędy w 1.2.8 (22.12.2026).** 20 sztuk, wszystkie w symulowanym Androidzie i wszystkie wykryte. `RenderTouchTest` i `RenderOldChartTest` (cały ekran bez internetu, pionowo i na pełnym ekranie) 6: blokada jak do 1.2.7, bez blokady podczas ładowania, blokada odwrócona, znak pod palcem zostający przy ładowaniu albo przy nowych cenach, znak znikający przy błędzie. `RenderOldTouchTest` (piksele: pionowo i na pełnym ekranie, jasny i ciemny wygląd) 14: nagłówek przygaszony pod palcem, nieprzygaszony wcale albo odwrotnie, dymek przygaszony, wykres albo opis pod nim w pełnym kolorze pod palcem, wykres nieprzygaszony wcale, przy ładowaniu albo po błędzie, wiersz źródła przygaszony po błędzie albo nieprzygaszony przy ładowaniu, najniższa i najwyższa cena w pełnym kolorze zawsze albo tylko po błędzie, oba stany zamienione. Przygaszenia nie pilnował wcześniej żaden test, więc doszedł osobny (`onlyAnOldChartIsDimmed`). Poza tym porównanie z 1.2.7 co do piksela: 288 ekranów bez palca (72 bez błędu i 216 po błędzie) i 96 z palcem na aktualnym wykresie. Bez błędu wszystkie identyczne; po błędzie różni się 30 i tylko w wierszu źródła, na pozostałych 186 go nie widać (pełny ekran, duża czcionka, wąski ekran).

**Celowe błędy w 1.2.9 (22.12.2026).** 42 sztuki. Zwykłe testy (`HistorySourcesTest`) 30: minuta albo 10 minut zamiast pięciu, 5 minut dla CoinGecko, limity zamienione, granice o milisekundę i doba bez równości, dni z przeszłości starzejące się jak inne, bez usuwania starych; bez wyjątku dla okresów, bez minuty różnicy albo z dwiema, najstarszy albo ostatni wykres zamiast najnowszego, liczone dni z przeszłości, CoinGecko albo inna waluta, bez ceny z karty albo wcześniejsza z dwóch chwil zamiast późniejszej; wykres z przyszłości uznany za nowy albo za najnowszy; ekran bez wieku, bez nowszej ceny albo bez innych okresów; brak internetu nazwany brakiem kursów EBC i odwrotnie. Symulacja 12: `RenderModelTest`, `RenderAgainTest` i `RenderOldChartTest` (całe ekrany: „Odśwież teraz” → wykres → po 2 i 4 minutach ten sam wykres, 24 h → 7 dni → 24 h bez cofania ceny, 24 h → 1 rok → brak internetu) – wykres zawsze albo nigdy aktualny, także po błędzie albo dla innego okresu, model albo pobieranie bez ceny z karty, chwila karty zmieniana przy zmianie okresu, drugie pobieranie w trakcie pierwszego, minuta, bez wyjątku, starszy okres usuwany z pamięci; `RenderOldLookTest` – godzina przy dniach z przeszłości. Trzech testy na początku nie widziały, więc doszły dwa przypadki: cofnięty zegar przy kilku okresach i EBC bez odpowiedzi tuż po 16:00, gdy ceny są jeszcze świeże. Jeden nic nie zmienia: ekran sprawdza okres wykresu, choć bez błędu i bez pobierania zawsze jest właściwy.

**Celowe błędy w 1.2.10 (22.12.2026).** 40 sztuk, wszystkie wykryte. Zwykłe testy 18: `EcbRatesTest` i `HistorySourcesTest` 8 (cofnięta data: próba albo pobranie z przyszłości liczone jak do 1.2.9, próba z tej samej chwili jako przyszła, ponowienie wcale, co godzinę albo bez przerwy, liczona tylko przyszłość, plik wykresu bez sprawdzania), `ChartMathTest` 6 (krótsza godzina, godzina włącznie, chwila z przyszłości, wykres otwarty na dniach mimo wybranego przycisku, dopiero od drugiego dnia z cenami albo mimo braku cen), `RefreshOnOpenTest` 4 (harmonogram jak dawniej, bez zapasu 2 minut z jednej albo drugiej strony, odwrotnie). Symulacja 22: `RenderKeptDaysTest` 12 (całe ekrany: dni niezapisane, zapisane dopiero w `onStop`, bez chwili wyjścia albo zawsze jako pokazane, bez godziny, otwarte w walucie bez cen, kalendarz pusty po powrocie, po przycisku albo po zamknięciu aplikacji przez system), `RenderDaysCasesTest` 8 (dni innej waluty w kalendarzu, jeden dzień jako błąd, kolejność niesprawdzana, sprawdzana przez bibliotekę jak do 1.2.9, bez komunikatu, z działającym „OK” albo rysowana w kalendarzu) i `RenderScheduleTest` 2 (start jak dawniej, nowy harmonogram przy każdym otwarciu).

**Celowe błędy w 1.2.11 (23.12.2026).** 21 sztuk, wszystkie w symulowanym Androidzie i wszystkie wykryte. `RenderRangeButtonTest` 20: przycisk bez tła albo z innym tłem niż karta ceny, wyższy niż okresy, z cyframi za zaokrąglonym rogiem; ikona szara, bez odstępu, także przy datach albo wcale; przycisk zaraz za tytułem zamiast po prawej, stykający się z tytułem albo za prawą krawędzią wykresu, nieschodzący pod tytuł, na innej wysokości niż tytuł (z obu stron), drugi wiersz dat nie na środku; na pełnym ekranie margines w środku 8 albo 12 dp zamiast 6, przycisk stykający się z ceną albo z okresami i 8 dp od ceny zamiast 4. `RenderRangeWordsTest` 1 (12 języków): data łamana w środku. Jednego z nich (przycisk wyżej niż tytuł) test na początku nie widział, bo przy czcionkach do ×2 przycisk nigdy nie jest niższy od tytułu; doszedł przypadek z ×2,5.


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

Przyciski `FilterChip`; domyślnie 7 dni, ostatni wybrany okres zapamiętany w `Prefs` (`chart_period`).

- **Zwykły ekran (od 1.2.1):** przyciski, które się nie mieszczą, przechodzą do następnego rzędu (`FlowRow`, jak waluty na ekranie głównym). Na większości telefonów są dwa rzędy, przy wąskim ekranie albo dużej czcionce trzy lub cztery, a na tablecie i w poziomie zwykle jeden. W 1.2 był jeden rząd przewijany palcem, ale nic tego nie pokazywało: na Poco kończył się równo na „1 rok”, jakby dłuższych okresów nie było (uwaga użytkownika, 20.12.2026).
- **Pełny ekran:** zawsze jeden rząd przewijany poziomo, bo wysokość jest dla wykresu. Zaczyna się obok wybranego przycisku. Od 1.2.2 stoi przy prawej krawędzi, więc gdy mieszczą się wszystkie okresy, nie rusza ich ani cena pod palcem, ani wybór dni.
- **Strzałki w pełnym ekranie (od 1.2.1):** gdy część przycisków jest schowana, po tej stronie jest strzałka na zanikającym końcu rzędu (`MoreArrow`, 44 dp). W 1.2 schowanych przycisków nic nie zapowiadało (wybór użytkownika, 20.12.2026). Od 1.2.2 na Poco, Pixelu i Padzie przy zwykłej czcionce mieszczą się wszystkie, także obok dat z jednego roku. Strzałka zostaje na węższych telefonach (Redmi 7), a na Poco i Pixelu przy datach z dwóch różnych lat.
  - dotknięcie przesuwa rząd tak, że pierwszy schowany przycisk staje obok drugiej strzałki, więc żaden nie zostaje pominięty; po polsku na telefonach użytkownika wystarcza jedno dotknięcie,
  - przeciągnięcie palcem działa też od strzałki, a dotknięty przycisk, który był częściowo pod nią, wjeżdża cały na ekran,
  - TalkBack nie widzi strzałek, bo sam przesuwa rząd przy przechodzeniu między przyciskami.

| Okres | Interwał | `limit` |
| --- | --- | --- |
| 24 h | `5m` | 288 |
| 7 dni | `30m` | 336 |
| 30 dni | `2h` | 360 |
| 90 dni | `6h` | 360 |
| 1 rok | `1d` | 365 |
| 5 lat | `3d` | 609 |
| Wszystko | `1w` | 1000 (zwraca wszystkie, ok. 488 świec od 14.08.2017) |

**Własny zakres:** przycisk „Zakres…” w górnym pasku, po prawej, a w pełnym ekranie (od 1.2.2, uwaga użytkownika z 20.12.2026) przed „24 h”. Po wyborze pokazuje zakres, np. „03.03–17.05.2025”, a żaden przycisk okresu nie jest zaznaczony.

- od 1.2.11 przycisk ma tło karty ceny (`CardDefaults`), a przed „Zakres…” ikonę kalendarza (`ic_calendar`; przy datach jej nie ma). Do 1.2.10 był to sam pomarańczowy napis i osoba szukająca wyboru dat go nie zauważyła (uwaga i wybór użytkownika z 23.12.2026). Wysokość 32 dp, jak przyciski okresów, prawa krawędź tam, gdzie kończy się wykres,
- od 1.2.11 górny pasek to `FlowRow`: gdy daty nie mieszczą się obok tytułu, przycisk stoi pod nim, a wiersz może się skończyć tylko po kresce między datami (`\u200B`). Wcześniej przy 360 dp i czcionce ×1,3 daty z dwóch lat łamały się w środku liczby,
- `DateRangePicker` z Material3 (w BOM 2024.12.01 wymaga `@OptIn(ExperimentalMaterial3Api::class)`); jeden dotknięty dzień to wykres tego dnia, a przy wpisywaniu potrzebne są oba pola,
- daty od–do włącznie, od 00:00 pierwszego dnia do 23:59:59 ostatniego (albo do teraz), w strefie telefonu,
- przyszłe daty zablokowane; najwcześniejsza data to 17.08.2017, a dla ARS 21.06.2023 – pierwszy dzień BTC/ARS. Gdy wykres na ekranie pochodzi z CoinGecko albo stoi na nim komunikat o ostatnim roku, najwcześniejsza jest dziś − 364 dni (`firstDate`, od 1.2.1),
- od 1.2.1 własny nagłówek „Od – Do” w jednym wierszu i krótkie „Od” i „Do” w polach, bo długie napisy biblioteki łamały się litera po literze, a pola miały różną wysokość. Przy niedozwolonej dacie stoi „Możliwe daty: 17.08.2017 – 20.12.2026” (`CalendarTexts`),
- od 1.2.1 ekran sam pamięta obie daty. Stan biblioteki nie przyjmuje „Do” bez „Od”, więc po poprawieniu wpisanego „Od” gubił „Do”, a przy błędnej dacie zostawiał poprzednią i „OK” rysował inne dni niż w polach,
- od 1.2.10 kolejność dat sprawdza ekran, dla obu naraz (`reversed` w `DaysDialog`), a „Nieprawidłowy zakres dat” stoi zamiast dat nad polami. Biblioteka sprawdza ją tylko w polu, w którym się pisze, więc gdy nowe „Od” było późniejsze niż stare „Do”, błąd zostawał także po poprawieniu „Do” i „OK” było nieaktywne. Odrzucała też „Od” równe „Do”, jeśli było wpisane jako drugie. Jej własny komunikat o kolejności jest teraz pusty (`CalendarTexts`), a pusty oznacza dla niej brak błędu. Po przejściu z pól do kalendarza przy złej kolejności zostaje samo „Od”,
- od 1.2.2 na ekranie niższym niż 480 dp, czyli na telefonie trzymanym poziomo, kalendarz nie ma napisu „Wybierz daty” i ma mniejszy margines u góry. Mieści się o tydzień więcej: 3 tygodnie na Poco (355 dp między paskami) i 2 na Redmi (ok. 312 dp),
- od 1.2.2 kalendarz jest najwyżej tak wysoki jak miejsce między paskami systemowymi (`heightBetweenBars`), bo przy nim paski są widoczne także nad pełnym ekranem. Biblioteka daje mu całe `screenHeightDp`, a od Androida 15 (`targetSdk 35`) ta wartość obejmuje paski. Na telefonie trzymanym poziomo okno było więc o 52 dp za wysokie i „Anuluj” i „OK” wypadały poza jego krawędź. Sprawdzone w symulacji, w której miejsce okna liczy prawdziwy kod Androida 15 (`WindowLayout`): okno 28–383 dp, przyciski do 395 dp, a po poprawce do 343 dp,
- interwał = najmniejszy z `5m, 15m, 30m, 1h, 2h, 4h, 6h, 12h, 1d, 3d, 1w`, przy którym świec jest najwyżej 1000 (`pickInterval`),
- od 1.2.10 dni zostają przez godzinę od wyjścia z wykresu (uwaga użytkownika z 22.12.2026; `PickedDays`, w ustawieniach `chart_days`, `chart_days_shown` i `chart_left_at`, więc także po zamknięciu aplikacji przez system). Wykres otwiera się wtedy na nich, a po wybraniu okresu z przycisku ma je jeszcze kalendarz. Daty stoją na przycisku tylko wtedy, gdy wykres je pokazuje; po „24 h” wraca „Zakres…” (decyzja użytkownika z 22.12.2026, bez szarych dat, które wyglądałyby jak opis innego wykresu). Nie na stałe, bo duża cena nad wykresem to przy dniach z przeszłości cena z ostatniego z nich, a nie bieżąca. Po godzinie jak dotąd: ostatni wybrany przycisk i pusty kalendarz. Zapis w `onPause`, bo `onStop` może przyjść dopiero po ponownym otwarciu wykresu. Pomijane: dni sprzed pierwszej ceny w walucie wykresu (ARS) i chwila wyjścia „z przyszłości” (data w telefonie cofnięta).

### Przeliczanie kursami EBC

**Kursy** z wszystkich dni od 1999 r. są w jednym pliku EBC, spakowanej tabeli `Date,USD,JPY,…` z najnowszym dniem na początku:

```
https://www.ecb.europa.eu/stats/eurofxref/eurofxref-hist.zip
```

- **Czytany jest tylko początek pliku**, do dnia potrzebnego na wykresie; dalej pobieranie się przerywa. Z 630 KB potrzeba 3 KB dla tygodnia, 24 KB dla roku, 116 KB dla 5 lat i 218 KB od 2017 r. Inna kolejność dni niż od najnowszego to błąd, bo czytanie skończyłoby się za wcześnie bez śladu.
- Dlaczego nie API, z którym można poprosić o konkretne lata: 19.12.2026 jeden rok przychodził po 11–31 s, a raz nie przyszedł przez 40 s. Pierwszy test wykresu na prawdziwych serwerach nie przeszedł właśnie przez to. Cały plik przychodzi w 0,7 s.
- Kursy od początku okresu minus 7 dni: w dni wolne ich nie ma, więc wykres może zaczynać się kursem sprzed weekendu lub świąt.
- W pamięci procesu, osobno dla waluty, według tej samej zasady co kursy alertów (`FxRates.isDue`; od 1.2.6, wcześniej przez godzinę): zwykle do 16:00 następnego dnia roboczego, a bez kursu z danego dnia znowu po 5 minutach do 17:00, potem po godzinie, do północy. Po cofnięciu zegara telefonu plik pobiera się od nowa, jak dotąd. Kursy dłuższego okresu służą też krótszym. Niepełnej odpowiedzi aplikacja nie zapamiętuje, żeby „Spróbuj ponownie” mogło pomóc.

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
  - od 1.2.4 (zgłoszenie i zgoda użytkownika z 20.12.2026: na telefonie w pionie przy BTC/ARS etykiety zasłaniały linię): etykieta, która zasłoniłaby tam linię ceny (z grubością kreski), pojedynczy punkt albo kreskę przy progu, licząc też 2 dp wokół etykiety, przesuwa się wzdłuż swojej linii, co piksel, tam, gdzie zasłania najmniej; przy remisie najbardziej w lewo. Na drugą stronę swojej linii (3 dp od niej) tylko wtedy, gdy tam zasłania mniej i nie sięga drugiego progu. Etykieta, która nic nie zasłania, stoi jak dotąd. Etykiety co najmniej 6 dp od siebie; gdy nie ma miejsca (wykres węższy od etykiety), wszystko jak dotąd (`ChartMath.labelBoxes`). Na cenach z 20.12: telefon w pionie 49% → 10% wykresów z zasłoniętym czymkolwiek, Pad w pełnym ekranie 12% → 0%,
  - próg poza zakresem osi: oś się dla niego nie rozciąga, a etykieta stoi przy górnej lub dolnej krawędzi ze strzałką ↑ / ↓.
- **Kreski przy progach** (od 1.2.3; pomysł i zgoda użytkownika z 20.12.2026):
  - powód: punkt linii to cena zamknięcia świecy, a przy „Wszystko” świeca obejmuje tydzień. 20.12.2026 linia „Wszystko” nie schodziła poniżej min 45 000, choć BTC był w grudniu dwa razy niżej (5.12: 40 833 USD), a „5 lat” pokazywało tylko drugi spadek,
  - kreska przy świecy, której low ≤ min (high ≥ max), gdy obie ceny na końcach odcinka linii przez tę świecę są po drugiej stronie progu. Równość liczy się jak przy alercie. Pierwszy punkt i pierwszy po luce nie mają odcinka, więc nie mają kreski (`ChartMath.touches`),
  - najgłębsza pierwsza; najwyżej jedna w promieniu 2% szerokości wykresu i żadnej w tym promieniu od miejsca, gdzie linia sama przecina próg. Cena krążąca wokół progu nie robi więc plam, a na krótkich okresach kresek prawie nie ma. Granica w dniach (np. kreski dopiero od 30 dni) nie działała: plamy były też na „30 dni” i „5 lat”, a na „24 h” kreska bywa potrzebna (20.12 o 15:00 cena zeszła do 45 900, linia tylko do 46 120),
  - wygląd: prostokąt od środka odcinka linii do ceny skrajnej, szeroki jak świeca, co najmniej 1,5 dp, w kolorze linii z 60% krycia, pod liniami progów i linią ceny (`drawTouches`),
  - oś obejmuje końce kresek, ale najwyżej o ćwierć rozpiętości linii poza nią (`ChartMath.axisPrices`); dłuższa kreska kończy się na krawędzi. Powód: pomyłkowa transakcja BTC/ARS po 299 299 299 z 7.07.2025,
  - tylko razem z liniami progów (zapisana waluta, włączone monitorowanie); CoinGecko nie ma świec, więc nie ma kresek,
  - pod palcem (od 1.2.5; pomysł i zgoda użytkownika z 21.12.2026): na świecy z kreską dymek ma pod ceną zamknięcia „max świecy: …” albo „min świecy: …”, czyli cenę skrajną, do której sięga kreska; przy obu kreskach najpierw max, jak na wykresie (`ChartMath.touchesAt`). Cena w nagłówku i pierwsza w dymku to dalej cena zamknięcia, bo z nich jest linia. Bez kreski dymek jest taki jak dotąd,
  - sprawdzone na prawdziwych cenach z 20.12.2026: przy 48 progach wokół ceny (±0,5–12%) i 17 długościach okresu (7 przycisków i 10 interwałów „Zakres…”) średnio poniżej jednej kreski na próg, najwyżej 4. Przy progach 45 000 / 49 000 zmienia się tylko „Wszystko”.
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

1. Górny pasek: ←, „BTC/{WALUTA}”, po prawej „Zakres…” na tle w kolorze karty ceny.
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

**Dotyk:** dotknięcie pokazuje pionową linię przy najbliższym punkcie i dymek na 3 sekundy; po przytrzymaniu linia idzie za palcem, a puszczenie ją chowa. Przesunięcie palca od razu w górę lub w dół przewija ekran jak zwykle. Podczas ładowania wykres nie reaguje, bo za chwilę się zmieni. Stary wykres po błędzie (np. bez internetu) od 1.2.8 reaguje jak zwykle; dymek i cena w nagłówku są wtedy w pełnym kolorze, a wykres zostaje przygaszony. Do 1.2.7 nie reagował, co przestało mieć sens, odkąd może zostać na dobę (zgłoszenie użytkownika z 22.12.2026). Dymek ma datę końca świecy i jej cenę zamknięcia, a od 1.2.5 na świecy z kreską także „max świecy” albo „min świecy” (zob. „Kreski przy progach”).

**Pełny ekran:**

- przycisk na wykresie ustawia `requestedOrientation = SCREEN_ORIENTATION_SENSOR_LANDSCAPE` i ukrywa paski systemowe (`WindowInsetsControllerCompat`, pokazywanie gestem); nagłówek, „Zakres…” i okresy stoją w jednym wierszu nad wykresem, który zajmuje resztę ekranu,
- od 1.2.2 nagłówek ma szerokość swojego tekstu, ale najwyżej jedną trzecią wiersza, i nie zwęża się (`upToThird`), bo na wąskim telefonie każda cena pod palcem przesuwałaby przyciski. Zmiana ceny nie ma tu słów „w okresie”. Daty zajmują najwyżej połowę reszty wiersza (`upToHalf`), żeby przy dużej czcionce zostało miejsce na okresy,
- od 1.2.11 przycisk z tłem ma tu 6 dp marginesu w środku z każdej strony, 4 dp odstępu od ceny i 8 dp od okresów (na zwykłym ekranie w środku 12 dp). Razem to 24 dp, tyle samo co przy zwykłym napisie do 1.2.10, bo na Poco (868 dp) przy datach z jednego roku i cenie w PLN wszystkie okresy mieszczą się z zapasem tylko 3 dp. Pierwsza wersja miała 32 dp i „Wszystko” chowało się pod strzałką; testy sprawdzały ceny w USD, krótsze o jedną cyfrę, więc doszły przypadki w PLN. Przy „Zakres…” ikona zajmuje 24 dp więcej: na Poco, Pixelu i Padzie mieszczą się wszystkie okresy, a na węższych telefonach strzałka zasłania więcej, np. na Redmi 7 (726 dp) z „5 lat” widać 20 dp zamiast 44,
- kalendarz otwiera się nad pełnym ekranem, a paski systemowe wracają na ten czas. Przy wpisywaniu dat klawiatura ściska wykres pod spodem nawet do zera; rysowanie sprawdzone przy każdej wysokości,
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
  - tylko okresy do 365 dni, bo starsze dane wymagają płatnego klucza (HTTP 401). „5 lat”, „Wszystko” i dni sprzed ponad roku kończą się wtedy komunikatem „Binance niedostępny – CoinGecko ma ceny tylko z ostatniego roku” (od 1.2.1, `ChartException.OnlyLastYear`), bo roczny wykres pod przyciskiem „5 lat” wprowadzałby w błąd,
  - dokładność dobiera CoinGecko: do 90 dni punkty co godzinę (także dla 24 h), dłużej co dzień,
  - najwyżej 1 zapytanie na 30 s, bez automatycznego ponawiania; limit kilku zapytań na minutę wykres dzieli z ceną dla alertów.
- **HTTP 429 lub 418** (Binance, CoinGecko): bez ponawiania i bez pytania innego serwera. Komunikat podaje godzinę, a „Spróbuj ponownie” jest do niej nieaktywne; czas z `Retry-After`, bez niego minuta. Na sieci komórkowej wiele telefonów może dzielić jeden adres IP.
- **Stany ekranu** (żaden nie blokuje powrotu):

  | Stan | Co widać |
  | --- | --- |
  | ładowanie dłuższe niż 0,15 s | pasek postępu; poprzedni wykres przygaszony i bez reakcji na palec |
  | dane | wykres i nagłówek |
  | brak danych | „Brak danych dla tego okresu” |
  | błąd | krótki komunikat i „Spróbuj ponownie”; ostatni wykres tego samego okresu zostaje przygaszony, od 1.2.7 także po ponownym otwarciu ekranu, najwyżej dobę od pobrania. Na pełnym ekranie pod komunikatem źródło i godzina ostatniej ceny, jeśli mieszczą się obok przycisku (poza pełnym ekranem są pod wykresem, od 1.2.8 w pełnym kolorze). Od 1.2.8 palec pokazuje ceny jak na aktualnym wykresie |

  Komunikaty błędów:

  | Przyczyna | Komunikat |
  | --- | --- |
  | brak internetu (`NoInternetException`, jak w `PriceSources`); od 1.2.9 także, gdy ceny są z pamięci, a adresu EBC nie da się odnaleźć | „Brak internetu – nie udało się pobrać wykresu” |
  | Binance działa, a kursów EBC nie ma | „Brak kursu EBC – nie można przeliczyć ceny na PLN” |
  | para bez bieżących cen | „Wykres niedostępny dla ARS” |
  | Binance nie odpowiada, a okres sięga dalej niż rok wstecz (nie ARS) | „Binance niedostępny – CoinGecko ma ceny tylko z ostatniego roku” |
  | za dużo zapytań | „Za dużo zapytań – spróbuj ponownie po 14:05:12” |
  | inny błąd serwera | „Nie udało się pobrać wykresu (HTTP 500)” |

  Szczegóły trafiają do logu (znacznik `Chart`, widoczny przez adb).
- Zmiana okresu anuluje trwające pobieranie (anulowanie korutyny przerywa zapytanie), żeby stara odpowiedź nie nadpisała nowej.
- **Pamięć procesu**, nic na dysku:
  - ceny: klucz to symbol, interwał i zakres; 20 wpisów, najdawniej użyte usuwane pierwsze,
  - ważność: 5 minut dla okresów kończących się „teraz” (`PriceHistory.expired`; do 1.2.8 minuta), a dla wykresu z CoinGecko minuta; zakresy w całości z przeszłości nie wygasają. Tyle trwa jedna świeca na wykresie 24 h: przy krótszym czasie cały wykres pobiera się dla jednego punktu, przy dłuższym zaczyna brakować świec. Wykres „z przyszłości” (po cofnięciu zegara telefonu) jest od razu nieważny,
  - od 1.2.7 okres kończący się „teraz” wygasa wcześniej, gdy cena na karcie jest nowsza niż wykres (`PriceHistory.olderThan`). Liczy się cena z karty z chwili otwarcia wykresu albo powrotu na jego ekran, więc w trybie „Na żywo” zmiana okresu nadal bierze z pamięci to, co pobrano po otwarciu. Wykres z CoinGecko ma zawsze pełną minutę (limit zapytań wspólny z alertami),
  - od 1.2.9 wygasa wcześniej także wtedy, gdy inny okres w tej samej walucie pokazał już cenę nowszą o ponad minutę (`HistorySources.seenAt`), bo po powrocie np. z 7 dni na 24 h cena nad wykresem cofałaby się nawet o kilka minut. Minuta różnicy zostaje, żeby szybkie przełączanie okresów nic nie pobierało. Nie liczą się dni z przeszłości, inna waluta ani wykres z CoinGecko: gdy Binance nie działa, wykres sprzed paru minut jest lepszy niż kolejne pytanie do CoinGecko. Dotyczy to też wykresu otwartego od nowa, który zaczyna od 24 h,
  - od 1.2.7 osobno ostatnie gotowe wykresy (klucz: waluta, okres, strefa czasowa; 20 wpisów), pokazywane tylko wtedy, gdy nowego nie da się pobrać (`HistorySources.last`). Najwyżej dobę od pobrania (`PriceHistory.tooOld`), bo dłużej nie wolno trzymać cen z CoinGecko; dni w całości z przeszłości się nie starzeją. Są już przeliczone, więc nie potrzebują kursów EBC, które mogły w tym czasie wygasnąć,
  - przy powrocie do `ChartActivity` (`onStart`) ponowne pobranie, jeśli dane wygasły; poza tym bez automatycznego odświeżania.

### Zmiany względem planu

| Plan z 18.12.2026 | Jak jest i dlaczego |
| --- | --- |
| kursy z API EBC, latami, równolegle | jeden plik z historią, czytany od najnowszego dnia; API odpowiadało po 11–31 s albo wcale |
| CoinGecko także dla ARS | bez zapasu dla ARS, bo cena różni się o 7% |
| linie progów zawsze w zapisanej walucie | tylko gdy monitorowanie jest włączone |
| klient z `Http.client.newBuilder()` | osobny, żeby nie dzielić kolejki zapytań z alertami |
| okres i pełny ekran w `rememberSaveable` | okres i dane w `ViewModel`, który przeżywa obrót; w `rememberSaveable` został pełny ekran i otwarty kalendarz; od 1.2.10 dni z kalendarza także w ustawieniach, na godzinę |
| przycisk pełnego ekranu na wykresie, nagłówek nałożony na wykres | przycisk w rogu między osiami, nagłówek nad wykresem – nic nie zasłania linii |
| etykiety osi zawsze skrócone | skrócone tylko wtedy, gdy oszczędzają miejsce |
| obie etykiety progów nad linią | min pod swoją linią |
| tylko linie progów | od 1.2.3 także kreski tam, gdzie cena doszła do progu, a linia tego nie pokazuje |
| etykiety progów zawsze przy lewej krawędzi | od 1.2.4 etykieta, która zasłoniłaby linię ceny, przesuwa się wzdłuż swojej linii |
| dymek: data i cena | od 1.2.5 na świecy z kreską także „max świecy” albo „min świecy” |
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
| `.gitattributes` | wzorce testów (`app/src/test/resources`) i certyfikaty (`res/raw`) bez zamiany końców linii |

Reszta to nowe pliki: `ChartActivity.kt` (aktywność i `ChartModel`), `ChartScreen.kt`, `ChartFormat.kt` (kwoty i daty na wykresie), `ChartMath.kt`, `HistorySources.kt`, pięć ikon (`ic_back`, `ic_fullscreen`, `ic_fullscreen_exit`, od 1.2.1 `ic_chevron`, od 1.2.11 `ic_calendar`) i testy. Każda inna zmiana w istniejących plikach wymaga uzasadnienia.

Doszło w 1.2.1, za zgodą użytkownika z 19 i 20.12.2026:

| Plik | Zmiana |
| --- | --- |
| `AndroidManifest.xml` | `networkSecurityConfig` (certyfikaty EBC) i uprawnienie `WAKE_LOCK` |
| `AlarmReceiver.kt` | własna blokada uśpienia na czas sprawdzenia i dźwięku; progi, harmonogram i „Na żywo” bez zmian |
| `FxRates.kt`, `Prefs.kt` | data osobno dla waluty, której zabrakło w odpowiedzi EBC (opcjonalne pole `older`; zapis z 1.2 czyta się dalej) |
| `MainScreen.kt` | napis EBC albo NBP przy kursie |

W 1.2.2 (zgoda użytkownika z 20.12.2026) poza plikami wykresu zmienił się tylko napis kursu w `MainScreen.kt` i dwa teksty w `res/values*/strings.xml`.

W 1.2.3 (zgoda użytkownika z 20.12.2026) zmieniły się tylko pliki wykresu (`ChartMath.kt`, `ChartScreen.kt`) i numer wersji w `app/build.gradle.kts`.

W 1.2.4 (zgoda użytkownika z 20.12.2026) tak samo: tylko pliki wykresu i numer wersji.

W 1.2.5 (zgoda użytkownika z 21.12.2026) poza plikami wykresu: `PriceProcessor.kt` – nowe `AlertChecker.save`, które pod blokadą sprawdzania ceny usuwa z listy oba alerty, zapisuje progi i zaczyna alerty od nowa; `MainScreen.kt` – „Zapisz” przez `AlertChecker.save` zamiast samego `resetAlerts`; dwa nowe teksty w `res/values*/strings.xml` i numer wersji. Powód: po nocy 20/21.12 na Redmi alert o minimum sprzed „Zapisz” wisiał do 04:02, choć jego progu już nie było. „Zatrzymaj monitoring” bez zmian.

W 1.2.6 (zgoda użytkownika z 21.12.2026, zasada uzgodniona tego samego dnia) w kodzie `FxRates.kt` i `HistorySources.kt`. W `FxRates.kt` nowe `isDue` – kiedy pytać EBC. Bez odpowiedzi od ostatniej 16:00 dnia roboczego (czas we Frankfurcie) – od razu, a gdy EBC nie odpowiada, co 5 minut, także po północy; z odpowiedzią bez kursu z tego dnia – do 17:00 co 5 minut, potem co godzinę, do północy; poza tym nic do następnej 16:00 dnia roboczego. Zamiast pytania raz na godzinę (ok. 24 dziennie) zwykle jedno. `refreshIfStale` dostało parametr `now` (podają go tylko testy), a nieudane pytanie zapisuje w `triedAt` chwilę pytania zamiast chwili błędu. Start o 16:00 bez zapasu, bo spóźniona publikacja to tylko kilka pytań więcej (pytanie użytkownika o 16:05 albo 16:10). Tryb „Na żywo” sprawdza to co 15 minut jak dotąd (w `PriceMonitorService.kt` zmienił się tylko komentarz). W `HistorySources.kt` (zgoda użytkownika z 21.12.2026 wieczorem) ta sama zasada dla pliku z historią kursów za wykresem zamiast godziny; `isDue` przyjmuje do tego samą datę i chwilę pobrania, a po cofnięciu zegara plik pobiera się od nowa, jak dotąd. Poza tym numer wersji i opisy.

W 1.2.7 (zgoda użytkownika z 22.12.2026) pliki wykresu, `MainScreen.kt` i numer wersji; kod sprawdzania w tle, przeliczania i alertów bez zmian. Trzy zmiany:

- Wykres nie starszy niż cena na karcie. W `HistorySources.kt` nowe `PriceHistory.olderThan` – czy cena na karcie jest nowsza niż wykres; `load` dostaje chwilę jej pobrania (`cardAt`). W `ChartActivity.kt` `ChartModel.onShown` bierze tę chwilę z `PriceState` (tylko odczyt), w walucie wykresu, przy otwarciu i po powrocie, ale nie przy obrocie ani zmianie okresu. Powód: po „Odśwież teraz”, wykresie, powrocie i drugim „Odśwież teraz” w ciągu minuty wykres miał jeszcze poprzednią cenę (zgłoszenie użytkownika z 22.12).
- Ostatni wykres, gdy nowego nie da się pobrać. W `HistorySources.kt` nowe `last` i `PriceHistory.tooOld` (najwyżej doba), `ChartModel` pokazuje ten wykres razem z błędem, a `ErrorLine` w `ChartScreen.kt` dopisuje na pełnym ekranie źródło i godzinę. Powód: bez internetu po minucie zostawał sam komunikat (pytanie użytkownika z 22.12).
- „Odśwież teraz” przy wybranej, ale niezapisanej walucie. W `MainScreen.kt` idzie przez `PriceProcessor.refreshForDisplay` (jak wybór waluty), a gdy to się nie uda, przez zwykłe `MonitorController.refreshNow`, które pokazuje błąd i planuje następną próbę. Powód: cena w walutach z własną parą zostawała ze starą godziną (znalezione 22.12, było tak od 1.0).

W 1.2.8 (zgoda użytkownika z 22.12.2026) tylko `ChartScreen.kt` i numer wersji: palec działa też na przygaszonym wykresie po błędzie (`selected` zależy od `state.loading`, a nie od każdego błędu), a znak pod palcem rysuje osobny `Canvas` nad wykresem, żeby przygaszenie go nie obejmowało. Druga zmiana (zgoda z tego samego dnia): wiersz źródła z godziną ostatniej ceny jest przygaszony tylko podczas ładowania, a po błędzie w pełnym kolorze, bo mówi, jak stary jest wykres.

W 1.2.9 (zgoda użytkownika z 22.12.2026) tylko pliki wykresu i numer wersji. W `HistorySources.kt` 5 minut zamiast minuty, `PriceHistory` z chwilą pobrania (`downloadedAt`) zamiast końca ważności, nowe `seenAt` (najnowsza cena widziana na karcie albo na innym okresie) i `isUpToDate`. Z tego ostatniego korzysta też `ChartModel` w `ChartActivity.kt`, więc wykres na ekranie i wykres z pamięci mają jedną zasadę i jeden zegar. Powód: po ponad minucie na ekranie głównym wykres pobierał się od nowa, choć karta miała tę samą cenę (pytanie użytkownika z 22.12). Przy okazji dwie rzeczy, które przy dłuższym czasie byłyby widoczne częściej: komunikat o braku internetu, gdy z pamięci są ceny, a brakuje kursów EBC, i cofnięty zegar telefonu.

W 1.2.10 (zgoda użytkownika z 22.12.2026) trzy zmiany:

- Dni z kalendarza przez godzinę – `ChartActivity.kt`, `ChartMath.kt` (`PickedDays`), `ChartScreen.kt`, `Prefs.kt`. Przy testach wyszła jeszcze kolejność dat wpisywanych w kalendarzu. Obie opisuje „Własny zakres”.
- Kurs EBC po cofnięciu daty w telefonie – `FxRates.isDue`, a przez nie także plik z historią w `HistorySources.kt`: pobranie albo próba „z przyszłości” się nie liczy. Data ustawiona przez pomyłkę miesiąc do przodu i pobrany wtedy kurs zatrzymywały wszystkie pytania do EBC aż do tamtego dnia (tak samo było z NBP w 1.1.14).
- Harmonogram po cofnięciu daty – `MonitorController.scheduleLost`: przy otwarciu aplikacji następne sprawdzenie dalsze niż interwał, z zapasem 2 minut, liczy się jak zgubione. Do 1.2.9 liczyło się tylko przeszłe. Gdy po cofnięciu daty przepadł też budzik, np. po „Wymuś zatrzymanie”, sprawdzanie stało aż do „Odśwież teraz”, „Zapisz”, ponownego uruchomienia telefonu albo tamtego dnia. Same budziki liczą czas od włączenia telefonu, więc zmiana daty ich nie przesuwa.

W 1.2.11 (zgoda użytkownika z 23.12.2026) tylko `ChartScreen.kt`, nowa ikona `ic_calendar.xml` i numer wersji: wygląd przycisku „Zakres…”. Opisuje go „Własny zakres”.

Blokada uśpienia nie ma związku z wykresem ani kursami. Nocny test 1.2 na Poco pokazał, że HyperOS wyłącza wspólną blokadę budzików, gdy czeka wśród nich budzik zamrożonej aplikacji, i dźwięk alertu spóźnia się nawet o minutę. Opis: [README.md](README.md), „HyperOS (Xiaomi, Poco) w nocy”.

## Tłumaczenia

Każdy nowy tekst jako zasób w `values/strings.xml` (angielski) i w 11 pozostałych językach: `pl`, `cs`, `de`, `es`, `fr`, `it`, `ja`, `pt`, `tr`, `uk`, `zh`. Żadnych tekstów w kodzie; daty i liczby w języku aplikacji (`AppLanguage`).

## Wersje, testy, wydanie

**Kolejność pracy:** najpierw część 1 z testami jednostkowymi, potem wykres, w osobnych commitach. Obie części idą do jednej serii kompilacji testowych: 1.2 (`versionCode` 17), potem 1.2.1, 1.2.2… Każda kompilacja testowa ma własny numer.

**Testy jednostkowe** (JUnit, przy każdej kompilacji; prawdziwe odpowiedzi serwerów zapisane bajt w bajt w `app/src/test/resources`):

- `NbpBaselineTest` i `EcbRatesTest` – opisane w części 1 („Zabezpieczenia przed kodem”); od 1.2.6 `EcbRatesTest` sprawdza też, kiedy pytać EBC: jedno pytanie na dzień roboczy, telefon wyłączony o 16:00, spóźnione EBC (co 5 minut do 17:00, potem co godzinę, do północy), brak odpowiedzi (co 5 minut także po północy), weekend, święto, czas letni, telefon w Nowym Jorku i Tokio, dziwna data, a od 1.2.10 data w telefonie cofnięta po pomyłce,
- `HttpTest` – kod sieciowy alertów i kursów, z serwerem na tym samym komputerze: treść i kod odpowiedzi, połączenie zerwane w połowie, anulowanie, limity czasu,
- `PriceSourcesTest` – o co i w jakiej kolejności pyta sprawdzanie ceny w każdej walucie, ARS nigdy z CoinGecko; jaki błąd widać, gdy zawiodą wszystkie serwery,
- `KlinesParseTest` – indeksy świecy, ostatni punkt to teraz, zegar telefonu spóźniony lub spieszący o godzinę, brak świec, odpowiedź ucięta albo inna niż świece; punkty z CoinGecko,
- `EcbHistoryTest` – plik z historią kursów: te same kursy co w pliku dziennym, czytany tylko potrzebny początek, dni bez kursu, inna kolejność dni, plik ucięty albo inny,
- `ChartMathTest`:
  - kurs w chwili punktu: dzień roboczy, weekend i święta, przed pierwszym i po ostatnim kursie, brak skoku o północy, dziura w kursach; ceny w PLN zgodne z policzonymi ręcznie,
  - oś Y (margines 5%, minimum 2%) i okrągłe linie siatki,
  - linie progów: ta sama i inna waluta, wyłączone monitorowanie, próg poza osią,
  - kreski przy progach (od 1.2.3): cena za progiem w środku świecy, równość, linia sama pokazująca próg, jedna kreska na miejsce, brak kreski przy przecięciu, pierwszy punkt i luka, tylko razem z liniami progów, oś najwyżej o ćwierć rozpiętości dalej; na prawdziwych cenach rok w USD i tygodnie BTC/ARS z pomyłkową transakcją (oczekiwane wyniki policzone osobnym skryptem),
  - etykiety progów (od 1.2.4): bez zmian, gdy nic nie zasłaniają; przesunięcie wzdłuż linii i najbardziej w lewo przy remisie; druga strona linii tylko, gdy zasłania tam mniej i nie sięga drugiego progu; etykiety nie nachodzą na siebie; kreski i pojedyncze punkty; etykiety przy krawędzi; wykres węższy od etykiety i bez wysokości,
  - kreski pod palcem (od 1.2.5): strona progu przy każdej kresce, które kreski ma wskazany punkt, max przed min przy obu na jednej świecy, punkt obok kreski bez dopisku,
  - dni z kalendarza (od 1.2.10): godzina od wyjścia co do milisekundy, chwila z przyszłości, dni sprzed pierwszej ceny w walucie, wykres opuszczony na przycisku,
  - etykiety czasu, także w dniu zmiany czasu; `pickInterval` – zawsze najwyżej 1000 świec; luki; najbliższy punkt,
- `HistorySourcesTest` – udawany internet: o co wykres pyta dla każdego okresu i waluty, drugi serwer Binance, HTTP 429 i `Retry-After`, CoinGecko, para zawieszona i wycofana, brak internetu, brak kursów EBC, co i jak długo jest w pamięci (od 1.2.6 plik EBC według zasady kursów alertów: do publikacji nowych kursów, wykres otwarty przed 16:00 z nowym kursem po 16:00, spóźnione EBC, cofnięty zegar; od 1.2.7 wykres starszy niż cena na karcie pobierany od nowa, poza CoinGecko, i ostatni wykres po błędzie: dobę od pobrania co do milisekundy, z Binance i CoinGecko, najnowszy, osobno dla waluty, okresu i strefy, z kursami ze swojej chwili; od 1.2.9 pięć minut co do milisekundy i minuta dla CoinGecko, okres starszy od innego o ponad minutę, dwa okresy bez internetu, jeden zegar dla ekranu i pamięci, brak internetu przy cenach z pamięci), zmiana okresu w trakcie pobierania, połączenie zerwane w połowie odpowiedzi.

- `CertificatesTest`, `ManifestTest`, `TranslationsTest` (od 1.2.1) – certyfikaty EBC, uprawnienie `WAKE_LOCK`, a w każdym z 12 języków te same wartości w tekstach, właściwe źródło kursu, sam kurs wstawiany w całości (od 1.2.2) i krótkie „Od” i „Do”.

**Testy na prawdziwych serwerach** (`EcbLiveTest`, `ChartLiveTest` i `CertificatesTest`, na żądanie, przed każdą kompilacją testową): każda waluta, każdy okres i dni z przeszłości, CoinGecko w zastępstwie Binance i certyfikat każdego serwera na starszych telefonach.

**Test nocny** (najważniejszy dla części 1, 4 urządzenia):

- aktualizacja z 1.1.14 bez czyszczenia danych (migracja); na jednym urządzeniu w trybie samolotowym przy pierwszym sprawdzeniu po aktualizacji,
- waluty alertów: co najmniej PLN, EUR i USD; jedno urządzenie bez stałego powiadomienia,
- rano przez adb:
  - wszystkie sprawdzenia,
  - ceny w PLN zgodne z BTC/USDT × kurs EBC,
  - data kursu w podpisie zmienia się po 16:00 na bieżący dzień roboczy (od 1.2.6 kilka minut po publikacji EBC), czyli kursy się odświeżają. W dni bez kursów EBC (25–26.12, 1.01) data słusznie stoi.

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

- jako zwykłe wydanie 1.2.9, bez bety (decyzja użytkownika z 22.12.2026, po testach na telefonach),
- aplikacja pokazuje zwykły numer wersji,
- do F-Droid (luty) idzie wersja stabilna,
- wpisy w `CHANGELOG.md`, `docs/pl/CHANGELOG.md` i changelogach fastlane (`<versionCode>.txt`); wzmianka o wykresie i nowy rozmiar APK w README, wykres w opisie fastlane.

## Kryteria akceptacji

Część 1:

- [ ] Ceny w PLN, GBP i CZK zgadzają się z ręcznym przeliczeniem kursami EBC z danego dnia.
- [ ] Po aktualizacji z 1.1.14 w trybie samolotowym alerty w PLN działają na przeliczonym zapisie NBP; po powrocie internetu pierwsze sprawdzenie pobiera kurs EBC.
- [ ] Data kursu w podpisie zmienia się w każdy dzień roboczy.
- [ ] W dzień roboczy kurs z tego dnia jest w aplikacji kilka minut po publikacji EBC (ok. 16:00), a nie dopiero ok. 17:00.
- [ ] Po kursie z danego dnia aplikacja nie pyta EBC do 16:00 następnego dnia roboczego (zwykle jedno pytanie dziennie).
- [ ] Kurs starszy niż tydzień mimo prób odświeżenia ma czerwony napis pod linią z kursem, a po udanym pobraniu napis znika.
- [ ] „NBP” jest tylko przy kursach zapisanych przez 1.1.14, do pierwszego pobrania kursów EBC, i w jednym punkcie README (wcześniej: nigdzie poza changelogiem; zmiana 19.12.2026).
- [ ] Kursy EBC pobierają się też na Androidzie 8–14 (Redmi 7).
- [ ] Przy cenie z CoinGecko widać „Powered by CoinGecko”.

Część 2:

- [ ] Wykres otwiera się z karty ceny i wraca strzałką i gestem „wstecz”; niezapisane zmiany na ekranie głównym zostają.
- [ ] Każdy okres to jedno zapytanie do Binance, a dla walut innych niż USD i ARS plik EBC według zasady kursów alertów (od 1.2.6 zwykle raz na dzień roboczy, wcześniej najwyżej raz na godzinę).
- [ ] Wykres otwarty przed 16:00 i znowu kilka minut po publikacji EBC liczy po nowym kursie (od 1.2.6).
- [ ] Wykres otwarty po „Odśwież teraz” nie ma ceny starszej niż karta, także gdy poprzednio był otwarty kilka sekund wcześniej (od 1.2.7).
- [ ] Wykres otwarty ponownie po ponad minucie, ale przed upływem 5 minut, jest od razu i z tą samą godziną, jeśli karta nie ma nowszej ceny (od 1.2.9).
- [ ] Po powrocie z innego okresu cena nad wykresem nie jest starsza o ponad minutę (od 1.2.9).
- [ ] Bez internetu wykres otwarty ponownie po ponad 5 minutach (do 1.2.8: po minucie) jest przygaszony, z komunikatem i godziną ostatniej ceny w pełnym kolorze; na pełnym ekranie i po powrocie tak samo (od 1.2.7, pod wykresem w pełnym kolorze od 1.2.8).
- [ ] Na tym przygaszonym wykresie palec pokazuje cenę i datę w pełnym kolorze, też na pełnym ekranie (od 1.2.8).
- [ ] „Odśwież teraz” przy wybranej, ale niezapisanej walucie EUR zmienia cenę i godzinę na karcie (od 1.2.7).
- [ ] Wykres w PLN z ostatniego roku używa kursów EBC z dni punktów (2–3 daty sprawdzone ręcznie).
- [ ] Wykres 24 h nie ma skoku o północy.
- [ ] Linie progów są tylko w zapisanej walucie alertów i przy włączonym monitorowaniu, a w innej walucie jest wiersz z wyjaśnieniem.
- [ ] Próg poza osią ma strzałkę przy krawędzi.
- [ ] Etykiety progów nie zasłaniają linii ceny tam, gdzie obok jest wolne miejsce (BTC/ARS w pionie na telefonie, „1 rok” i „Wszystko”).
- [ ] Gdy cena doszła do progu, a linia tego nie pokazuje (np. „Wszystko”), widać kreskę; przy cenie krążącej wokół progu („7 dni”) wykres wygląda jak bez kresek.
- [ ] Dotyk pokazuje datę i cenę najbliższego punktu.
- [ ] Na świecy z kreską dymek pokazuje też „max świecy” albo „min świecy”, przy obu najpierw max.
- [ ] „Zapisz” usuwa stare alerty z listy, a cena za nowym progiem daje od razu nowy alert z dźwiękiem.
- [ ] Obrót i pełny ekran nie gubią okresu i nie pobierają danych ponownie; pełny ekran działa przy wyłączonym autoobracaniu.
- [ ] Tryb samolotowy daje czytelny komunikat i działające „Spróbuj ponownie”.
- [ ] W kalendarzu „Od” i „Do” są równe i czytelne w każdym języku, a przy dacie spoza zakresu widać możliwe dni.
- [ ] Po wyjściu z wykresu i powrocie w ciągu godziny są te same dni, z datami u góry; po wybraniu przycisku ma je jeszcze kalendarz (od 1.2.10).
- [ ] W kalendarzu można wpisać dwie nowe daty w dowolnej kolejności, a „OK” działa, gdy obie są dobre (od 1.2.10).
- [ ] „Zakres…” i wybrane daty mają tło w kolorze karty ceny, w jasnym i ciemnym wyglądzie, także na pełnym ekranie (od 1.2.11).
- [ ] Dotknięcie powiadomienia podczas oglądania wykresu wraca do ekranu głównego bez drugiej kopii.
- [ ] Wykres ma te same proporcje na telefonach o różnej szerokości; dzień z wahaniem poniżej 1% nie wypełnia całej wysokości.
- [ ] Wykres w ARS zaczyna się od pierwszej świecy BTC/ARS, z dopiskiem „Dane od…”.

Całość:

- [ ] `PriceMonitorService`, alerty i powiadomienia działają bez zmian (poza sekcją „Stare błędy w pobieraniu ceny” i dźwiękiem na HyperOS), a wszystkie testy przechodzą.
- [ ] Dźwięk każdego alertu w nocy na Poco i Padzie przychodzi w ciągu 1 s.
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
- **EBC:** dane wolno wykorzystywać bezpłatnie, wiernie, z podaniem EBC jako źródła i zaznaczeniem własnych wyliczeń ([zasady](https://www.ecb.europa.eu/services/using-our-site/disclaimer/html/index.en.html)). W aplikacji: „wyliczone z kursów EBC” i „przeliczone kursem referencyjnym EBC”, w README wzór i link.
- **NBP:** tylko kursy zapisane przez 1.1.14 albo starszą; źródło podaje napis „przeliczone po kursie NBP” i link w README.
- **CoinGecko:** wymagany dopisek „Powered by CoinGecko”; danych nie przechowywać dłużej niż dobę ([warunki API](https://www.coingecko.com/en/api_terms)). Warunki dla użytkowników (czyje jest API, brak odpowiedzialności CoinGecko, niedokładność danych, zmienność kursu, prywatność) są w README w obu językach od 1.2.1, a od 1.2.9 także zdanie, że za udostępnianie danych CoinGecko w aplikacji odpowiada jej autor (punkt 7.1 d warunków, decyzja użytkownika z 22.12.2026).
- **Bitstamp – nie używamy.** Bez osobnej umowy ich warunki zabraniają pobierania, zapisywania i wyświetlania danych rynkowych Bitstamp oraz łączenia ich z danymi innych giełd ([Bitstamp Ltd](https://www.bitstamp.net/legal/terms-of-use/ltd/), [Bitstamp Europe S.A.](https://www.bitstamp.net/legal/terms-of-use/sa/), [API](https://www.bitstamp.net/api/)). Na liniowej osi historia 2011–2017 i tak byłaby płaską kreską (ceny poniżej 1% wysokości), więc „Wszystko” zaczyna się 17.08.2017.

# BTC Alert

Prosta aplikacja na Androida, która powiadamia, gdy cena 1 BTC – w wybranej walucie –
spadnie do ustawionego minimum albo wzrośnie do maksimum.

Cały kod napisała sztuczna inteligencja: Claude Opus 5.5 i 5.6 firmy Anthropic.
Moja rola: pisanie poleceń, testy na prawdziwych telefonach i tak dalej ;-)

[English](README.md)

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="270" alt="Ekran główny: aktualna cena, waluta, minimum i maksimum, sprawdzanie ceny">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="270" alt="Wykres ceny z ostatnich 24 godzin: linie minimum i maksimum, cena pod palcem">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7.png" width="270" alt="Ustawienia: stałe powiadomienie, ukrywanie ceny, wygląd i język">
</p>
<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="818" alt="Wykres ceny z ostatniego roku na pełnym ekranie">
</p>
<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="407" alt="Alert: BTC spadł do minimum, a pod nim stałe powiadomienie">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="407" alt="Ten sam alert po powrocie ceny: BTC wrócił powyżej minimum">
</p>

Zrzuty pokazują aplikację w wersji angielskiej.

## Funkcje

- **Alerty** przy spadku ceny do minimum i wzroście do maksimum.
- **Wykres ceny** od ostatnich 24 godzin po całą historię od sierpnia 2017 albo z dni wybranych
  w kalendarzu – z liniami minimum i maksimum, ceną pod palcem i pełnym ekranem. Jeden punkt
  linii może obejmować cały tydzień, więc tam, gdzie cena doszła do minimum albo maksimum,
  a linia tego nie pokazuje, widać krótką kreskę, a pod palcem także najniższą albo najwyższą cenę.
- **14 walut:** USD, EUR, JPY, GBP, CHF, CNY, CAD, AUD, MXN, BRL, PLN, CZK, TRY, ARS.
  Domyślna według kraju telefonu.
- **12 języków:** polski, angielski, czeski, niemiecki, hiszpański, francuski, włoski,
  japoński, portugalski (Brazylia), turecki, ukraiński i chiński.
- **Sprawdzanie okresowe** od co minutę do raz na tydzień (domyślnie co 5 minut) albo
  tryb „Na żywo” z ceną co sekundę – niezalecany, bo zużywa dużo więcej baterii i danych.
- **„Sprawdzaj też po odblokowaniu”** (opcja): cena jest sprawdzana także przy każdym
  odblokowaniu telefonu, najwyżej raz na minutę.
- **Stałe powiadomienie** (ciche) z ceną i godziną ostatniego i następnego sprawdzenia.
  Opcja „Ukryj cenę między min a max”.
- **Alerty bez hałasu:**
  - alert z listy powiadomień dostaje po cichu aktualną cenę przy każdym sprawdzeniu, a w jego
    nagłówku jest godzina ostatniego sprawdzenia;
  - alert, który jest jeszcze na liście powiadomień, zmienia się po cichu na „↩️ BTC wrócił
    powyżej minimum”, gdy cena wróci, a na „📉 BTC znowu spadł do minimum!”, gdy znowu
    przekroczy próg – z dźwiękiem najwyżej co 30 minut;
  - po usunięciu alertu kolejny przychodzi tylko wtedy, gdy cena nadal jest poza zakresem:
    nie częściej niż co 30 minut i najwcześniej kwadrans po usunięciu.
- **Alert wraca po restarcie:** alert, który był na liście powiadomień, wraca po ponownym
  uruchomieniu telefonu.
- Wygląd systemowy, jasny albo ciemny.

## Pobieranie

Plik APK jest na stronie [Releases](../../releases). Wymaga Androida 8.0 lub nowszego.

## Ceny i kursy walut

- **Cena** pochodzi z [Binance](https://www.binance.com), a w zapasie jest
  [CoinGecko](https://www.coingecko.com). Gdy Binance blokuje główny adres w danym kraju (np. w USA),
  aplikacja używa jego publicznego adresu danych rynkowych, a potem CoinGecko.
- **USD, EUR, JPY, MXN, BRL, TRY i ARS** mają własną parę na Binance (dla USD to BTC/USDT).
  Na wykresie każda waluta poza USD i ARS jest wyliczana jak niżej.
- **GBP, CHF, CNY, CAD, AUD, PLN i CZK** aplikacja wylicza z ceny w USD i
  [kursów referencyjnych Europejskiego Banku Centralnego](https://www.ecb.europa.eu/stats/policy_and_exchange_rates/euro_reference_exchange_rates/html/index.en.html).
  EBC podaje tylko kursy za 1 euro, więc kurs dolara liczy sama aplikacja, np.
  USD/PLN = EUR/PLN ÷ EUR/USD. Nowe kursy są w dni robocze ok. 16:00, a aplikacja pyta o nie
  przy pierwszym sprawdzeniu ceny po tej godzinie.
- **Po aktualizacji** z wersji 1.1.14 lub starszej aplikacja używa ostatnich zapisanych kursów
  [NBP](https://nbp.pl), dopóki nie pobierze pierwszych kursów EBC.

Dane mogą być opóźnione albo niedokładne i nie są poradą finansową. Kurs bitcoina jest bardzo
zmienny, a decyzje podejmujesz na własne ryzyko. API CoinGecko należy do CoinGecko, który nie
odpowiada za tę aplikację, jej dane ani Twoje decyzje; danych z CoinGecko dotyczą też
[jego warunki](https://www.coingecko.com/en/api_terms). Za udostępnianie danych z CoinGecko
w tej aplikacji odpowiada jej autor, nie CoinGecko.

## Prywatność

Bez konta, reklam i analityki. Aplikacja łączy się tylko z:

- **Binance** – cena BTC i jej historia do wykresu,
- **CoinGecko** – zapasowe źródło ceny,
- **EBC** (Europejski Bank Centralny) – kursy walut, które nie mają pary na Binance, i kursy
  do wykresu.

Tak jak strony internetowe, te serwery widzą Twój adres IP i to, o co pyta aplikacja, np. walutę.
Progi i ustawienia zostają na telefonie; kopia zapasowa Androida jest dla tej aplikacji wyłączona.

## Uprawnienia

| Uprawnienie | Po co |
|---|---|
| Internet, stan sieci | Pobieranie ceny |
| Powiadomienia | Alerty i stałe powiadomienie |
| Usługa na pierwszym planie | Stałe powiadomienie i tryb „Na żywo” |
| Dokładne alarmy | Sprawdzanie ceny o czasie |
| Uruchamianie przy starcie | Wznowienie monitoringu i przywrócenie alertów po restarcie |
| Zapobieganie uśpieniu telefonu | Tylko na czas sprawdzenia, żeby dźwięk alertu się nie spóźniał |
| Ignorowanie optymalizacji baterii | Żeby Android nie wstrzymywał sprawdzeń w tle |

Przy pierwszym uruchomieniu krótki kreator prosi o te, które wymagają zgody, i wskazuje dodatkowe
ustawienia baterii w telefonach Xiaomi, Huawei/Honor, Oppo/Realme/OnePlus, Vivo i Samsung.

## Budowanie

Potrzebne są JDK 17 i Android SDK (platforma 35).

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # niepodpisany APK release, zmniejszony przez R8 (ok. 1,7 MB)
./gradlew testDebugUnitTest lintDebug
```

`-PtestRelease` podpisuje wersję release lokalnym kluczem debug, do testów na własnych
urządzeniach.

## Jak powstała

Aplikacja powstawała krok po kroku w rozmowie z Claude, a każdy commit ma go jako
współautora. Testowana na Pixelu 6a (GrapheneOS), Redmi 7 (LineageOS) i Xiaomi Pad Mini
(HyperOS). Szczegółowa dokumentacja, notatki z testów i pełna historia zmian są
w [docs/pl](docs/pl/README.md). Krótka historia zmian po angielsku: [CHANGELOG.md](CHANGELOG.md).

## Licencja

[GNU General Public License v3.0 lub nowsza](LICENSE)

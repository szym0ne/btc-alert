# Historia wersji

## 1.1.3 – w testach

`versionName` 1.1.3, `versionCode` 5 (28.11.2026), gałąź `wersja-1.1`. Zawiera wszystko z 1.1.2.
Tag `v1.1.3` i plik w `releases/` dopiero po potwierdzeniu, że działa stabilnie.

- Kwoty w powiadomieniach bez części dziesiętnej, zaokrąglone matematycznie (,50 w górę):
  cena oraz min i max w stałym powiadomieniu, cena i próg w alercie (np. `385 412 PLN` zamiast
  `385 412,35 PLN`). Na ekranie aplikacji kwoty są nadal z groszami.
- Wersja release jest budowana z R8 (usuwanie nieużywanego kodu i zasobów): ok. 1,4 MB
  zamiast ok. 10 MB wersji debug.

## 1.1.2 – wersja testowa, 28.11.2026

`versionName` 1.1.2, `versionCode` 4. Nie wydana osobno – jej zmiany są w 1.1.3.

- Poprawka (Xiaomi, HyperOS 3): stałe powiadomienie trybów okresowych nie znika już z listy
  powiadomień po kilku godzinach. Test na Xiaomi Pad Mini pokazał, że aplikacja i jej usługa
  działały całą noc, ale HyperOS po odblokowaniu zwija do „nieistotnych” powiadomienia
  niezmienione od ponad 6 godzin. Teraz przy włączeniu ekranu i odblokowaniu aplikacja wysyła
  powiadomienie ponownie, bez zmiany treści, jeśli ma ono ponad godzinę. Powiadomienie zostaje
  ciche, więc jak dotąd nie ma go na ekranie blokady, jeśli telefon ukrywa tam ciche powiadomienia.

## 1.1.1 – wersja testowa, 27.11.2026

`versionName` 1.1.1, `versionCode` 3. Nie wydana osobno – jej zmiany są w 1.1.2.

- Poprawka: w trybach okresowych stałe powiadomienie należy do usługi pierwszoplanowej
  (`StatusService`), tak jak w trybie na żywo. Na Xiaomi (HyperOS) zwykłe powiadomienie znikało
  po kilku godzinach bezczynności, bo system zamykał aplikację – najpewniej razem
  z zaplanowanymi sprawdzeniami ceny.
- 2 nowe języki: italiano i українська (razem 12).
- W trybie okresowym każde sprawdzenie liczy następne od siebie: z harmonogramu, „Odśwież teraz”,
  przy otwarciu aplikacji i przy wyborze innej waluty (np. 13:31 + 2 h = 15:31). W 1.1
  automatyczne sprawdzenie przy otwarciu harmonogramu nie przesuwało, więc bywało „Ostatnie
  sprawdzenie 13:30 · następne ok. 13:32” przy interwale co 2 godziny.
- Sprawdzenie ceny przy każdym otwarciu aplikacji, także po powrocie do niej, najwyżej raz
  na minutę (w 1.1 tylko, gdy okno aplikacji powstawało od nowa).
- Numer wersji na dole ekranu głównego, np. „BTC Alert 1.1.1”.

## 1.1 – wersja testowa, 26.11.2026

`versionName` 1.1, `versionCode` 2. Nie wydana osobno – jej zmiany są w 1.1.1.

- 14 walut zamiast 3: USD, EUR, JPY, GBP, CHF, CNY, CAD, AUD, MXN, BRL, PLN, CZK, TRY, ARS.
  JPY, MXN, BRL, TRY i ARS prosto z par Binance, pozostałe przez kurs NBP.
- Wybór waluty: przyciski USD, EUR, waluty kraju telefonu i ostatnio wybranej oraz „Więcej”
  z listą wszystkich walut. Domyślna waluta według kraju telefonu.
- Zmiana waluty przelicza proporcjonalnie kwoty min i max (aktualne ceny BTC w obu walutach).
- Nowe interwały: co 3 dni, co tydzień, co 2 tygodnie, co miesiąc.
- „Odśwież teraz” w trybie okresowym liczy następne sprawdzenie od chwili odświeżenia.
- 8 nowych języków: čeština, Deutsch, español, français, português (Brasil), Türkçe, 日本語, 中文.
- Zapis liczb i dat według wybranego języka, a gdy to ten sam język co w telefonie – także
  według regionu telefonu (np. Español w Meksyku: `1,234,567.89`).
- Odrobinę większe trójkąty list rozwijanych.
- Poprawka (Android 13+): po wybraniu języka w aplikacji opcja „Systemowy” pokazywała ten język
  zamiast języka telefonu, np. „Sistem varsayılanı (Türkçe)” na polskim telefonie. Ten sam błąd
  ukrywał przycisk waluty kraju telefonu (PLN) i zmieniał domyślną walutę. Język i kraj
  telefonu są teraz czytane z ustawień systemu (`LocaleManager.getSystemLocales()`).

## 1.0 – 26.11.2026

Pierwsza stabilna wersja (`versionName` 1.0, `versionCode` 1).
Kod: tag `v1.0` w Git. Plik APK: `releases/BTC-Alert-v1.0.apk`.

- Alerty przy spadku do minimum i wzroście do maksimum w USD, EUR albo PLN, wysyłane raz
  po przekroczeniu progu (ponownie dopiero po powrocie ceny do zakresu o 0,5%).
- Sprawdzanie ceny na żywo przez WebSocket Binance (BTC/USDT i BTC/EUR) z automatycznym
  ponownym łączeniem albo okresowo: od co minutę do raz na dobę (REST, alarmy systemowe).
- EUR prosto z pary BTC/EUR, PLN z ceny w USD po kursie średnim NBP. Pod ceną opis źródła.
- Stałe ciche powiadomienie „BTC Alert aktywny” z trybem i interwałem, z możliwością wyłączenia.
- Kreator uprawnień: język, powiadomienia, praca w tle bez ograniczeń, dokładne alarmy
  oraz ustawienia producentów (Xiaomi, Huawei/Honor, Oppo/Realme/OnePlus, Vivo, Samsung).
- Wersja polska i angielska, wygląd systemowy, jasny albo ciemny.
- Pola z kwotą z separatorami tysięcy (`1 000 000` po polsku, `1,000,000` po angielsku).

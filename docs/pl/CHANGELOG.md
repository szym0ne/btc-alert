# Historia wersji

## 1.2 – wersja testowa, 19.12.2026

`versionName` 1.2, `versionCode` 17. Instaluje się na 1.1.14 bez czyszczenia danych. Decyzje, powody
i pomiary: [spec-wykres.md](spec-wykres.md).

- **Kursy EBC zamiast NBP.** Ceny w walutach bez pary na Binance (i w zapasie dla EUR, JPY, MXN, BRL
  i TRY) są przeliczane z ceny w USD po kursach referencyjnych Europejskiego Banku Centralnego, przez
  euro (`FxRates`). Jedno zapytanie o mały plik z kursami wszystkich walut, najwyżej raz na godzinę.
  Gdy EBC nie odpowie, zostają ostatnie kursy.
  - Po aktualizacji bez internetu ceny i alerty działają dalej na kursach NBP zapamiętanych przez
    starszą wersję, z takim samym wynikiem. Pierwsze sprawdzenie z internetem pobiera kursy EBC.
  - Gdy kurs ma ponad tydzień mimo próby odświeżenia, pod nim jest czerwony napis „Kurs nieaktualny –
    nie udało się pobrać nowszego”. Zwykłe przerwy EBC (weekendy, Wielkanoc, Boże Narodzenie) są krótsze.
  - Cena z CoinGecko ma dopisek „Powered by CoinGecko”, którego wymaga regulamin jego API.
- **Wykres ceny.** Przycisk „Wykres” na karcie ceny otwiera wykres BTC w walucie z tej karty: 24 h,
  7 dni, 30 dni, 90 dni, 1 rok, 5 lat, wszystko od 17.08.2017 albo dni z kalendarza („Zakres…”).
  - Linie min i max w zapisanej walucie, gdy monitorowanie jest włączone; cena i data pod palcem;
    najniższa i najwyższa cena okresu; pełny ekran.
  - Świece z Binance, a w walutach innych niż USD i ARS każdy punkt przeliczony kursem EBC ze swojej
    chwili. Gdy Binance nie działa, okresy do roku pochodzą z CoinGecko (nie dla ARS), a dłuższe
    pokazują błąd i „Spróbuj ponownie”.
  - Osobny ekran z własnym kodem sieciowym (`ChartActivity`, `HistorySources`): nie wpływa na
    sprawdzanie ceny ani alerty.
- **Poprawka: zerwane połączenie nie gubi już sprawdzenia.** Gdy połączenie zerwało się albo zamilkło
  w połowie odpowiedzi, zapytanie nigdy się nie kończyło (`Http.get`). Sprawdzenie okresowe przepadało
  wtedy po 25 s, a w trybie na żywo mogło stanąć odświeżanie kursów walut. Teraz to zwykły błąd: cenę
  podaje następny serwer, a kursy pobiera następna próba.
- **Poprawka: cena w ARS tylko z Binance.** Przy awarii Binance cena w ARS pochodziła z CoinGecko, który
  liczy peso innym kursem (19.12.2026 o 7% niżej), więc mogła wywołać fałszywy alert min. Teraz
  aplikacja przez 15 minut używa ostatniej ceny z Binance, a potem pokazuje „Brak aktualnej ceny
  w ARS” i ponawia sprawdzenie (`PriceSources.fetchRest`).
- Wszystkie nowe teksty w 12 językach, bez nowych ustawień i bez nowych bibliotek. APK release ma
  1707 KB, o 269 KB więcej niż 1.1.14.

## 1.1.14 – 7.12.2026

`versionName` 1.1.14, `versionCode` 16 (wersja testowa z 6.12.2026). Poza tą zmianą jak 1.1.13.
Zawiera wszystko z 1.1.13, która nie była wydana osobno. Wydanie na GitHubie (tag `v1.1.14`) po
udanym nocnym teście 6/7.12.2026 na 4 urządzeniach: na Xiaomi Padzie i Poco (co 24 h) alert ani
razu się nie zwinął, Redmi (co 8 h) i Pixel (co 10 min) bez uwag.

- **Brak internetu po polsku.** Gdy nie da się rozwiązać adresu żadnego źródła ceny (np. w trybie
  samolotowym), okno pokazuje pod ceną „Brak internetu – nie udało się pobrać ceny”
  (`NoInternetException`). Do 1.1.13 był tam angielski komunikat Androida o ostatnim źródle:
  „Błąd pobierania ceny: Unable to resolve host "api.coingecko.com": No address associated with
  hostname”. Oba serwery Binance zawiodły tak samo, a wiersz wyżej podawał Binance jako źródło
  ostatniej udanej ceny (Poco, 6.12.2026).
  - Napis pojawia się tam, gdzie dotąd ten komunikat, głównie przy wyłączonym monitoringu (otwarcie
    aplikacji, „Odśwież teraz”). Przy włączonym monitoringu okresowym okno nadal pokazuje „Ostatnie
    sprawdzenie nieudane … · następna próba …”.
  - Inne błędy bez zmian, np. „HTTP 451”, gdy Binance odpowiedział, ale odmówił.
  - We wszystkich 12 językach aplikacji, bez nowego ustawienia.

## 1.1.13 – wersja testowa, 6.12.2026

`versionName` 1.1.13, `versionCode` 15.

- **HyperOS: alert z listy nie znika przy długim interwale.** HyperOS zwija powiadomienie
  dokładnie 6 h po aktualizacji (`AlarmScheduler-fold`). Pierwsze wysłanie alertu nie uruchamia tego
  budzika, uruchamia go dopiero każde kolejne: odświeżenie przy sprawdzeniu, „wrócił…”, „znowu…”,
  ciche wysłanie po otwarciu aplikacji (logi Xiaomi Pada z nocy 4/5 i 5/6.12.2026). Do „co 4 godziny”
  każde sprawdzenie odświeża alert częściej niż co 6 h. Przy „co 8 godzin”, „co 24 godziny”, „co 3 dni”
  i „co tydzień” bez stałego powiadomienia alert zaktualizowany wieczorem (np. po otwarciu aplikacji)
  był w nocy zwijany i wracał dopiero przy następnym sprawdzeniu albo po otwarciu aplikacji. Teraz,
  gdy alert jest na liście, aplikacja co 4 h po cichu wysyła go ponownie, bez zmiany treści
  (`AlarmReceiver.ACTION_KEEP_ALERTS`, `CheckInterval.KEEP_ALERTS_MS`).
  - Bez sprawdzania ceny i bez zmiany harmonogramu sprawdzeń. Każde sprawdzenie liczy 4 h od nowa.
  - 2 h zapasu: HyperOS przesuwa budziki w nocy o kilka minut, a budzik niedokładny (Android 12
    bez uprawnienia „Alarmy i przypomnienia”) może przyjść do 1 h później.
  - Bez dźwięku (`FLAG_ONLY_ALERT_ONCE`), bez nowego ustawienia.
  - Gdy na liście nie ma alertu, budzik się nie powtarza. Uruchomi go następny alert.
  - Sprawdzone na Xiaomi Padzie 6.12.2026: ponowne wysłanie bez zmiany treści też przesuwa budzik
    zwinięcia o 6 h. Alert zaktualizowany o 13:17 przetrwał odblokowanie o 19:25, bo ciche wysłanie
    o 17:17 przesunęło zwinięcie z 19:17 na 23:17.

## 1.1.12 – 6.12.2026

`versionName` 1.1.12, `versionCode` 14 (wersja testowa z 5.12.2026). Zawiera wszystko z 1.1.10
i 1.1.11. Pierwsze wydanie na GitHubie po 1.1.9 (tag `v1.1.12`), po udanym nocnym teście.

- **Alert na liście pokazuje ostatnie sprawdzenie.** Przy każdym sprawdzeniu alert z listy
  dostaje po cichu aktualną cenę i godzinę sprawdzenia (`Notifications.refreshAlert`). W nagłówku
  jest godzina ostatniego sprawdzenia, a godzina alertu przechodzi do treści:
  ```
  BTC Alert • 3 min
  📉 BTC spadł do minimum!
  23:47: 46 221 USD (próg: 48 000 USD)
  Teraz: 44 100 USD (13:07)
  ```
  Tak samo „wrócił…”: „Alert o 23:47 przy 46 221 USD, powrót o 01:15” i wiersz „Teraz: …”.
  W 1.1.11 alert z nocy pokazywał rano „12 godz.” (Poco) i „13 godz.” (Pixel), jakby aplikacja
  przez ten czas nic nie robiła, choć sprawdzała cenę co 5 i co 10 minut.
  - Odświeżenie jest ciche (`setOnlyAlertOnce`), a zasady dźwięków i nowych alertów się nie
    zmieniają.
  - Na żywo alert dostaje cenę najwyżej raz na minutę (`AlertLogic.refreshDue`).
  - Alertu wysłanego w tym samym sprawdzeniu aplikacja nie odświeża, bo HyperOS gra dźwięk
    dopiero po przygotowaniu widoku powiadomienia, a aktualizacja tuż po nim mogłaby go zgubić.
  - Alert sprzed „Zapisz” (stan alertów jest wtedy od nowa) zostaje bez zmian i jest tylko
    wysyłany ponownie, co przywraca go po zwinięciu.
  - Wiersz „Wcześniej: …” w „znowu…” zostaje po odświeżeniu (godziny zapisane w powiadomieniu).
- **Poprawka (HyperOS): zwinięty alert wraca także bez stałego powiadomienia.** HyperOS przy
  pierwszym odblokowaniu po wielu godzinach zwija starsze powiadomienia, także alerty. Na Xiaomi
  Pad zwinięte powiadomienie po prostu znika z listy, bo osobnej grupy „nieistotne” tam nie ma.
  Od 1.1.8 przywracała je tylko usługa stałego powiadomienia albo trybu na żywo, 2 s po
  odblokowaniu. Bez stałego powiadomienia alert zostawał więc zwinięty, a aplikacja nie wysyłała
  też „nadal…”, bo dla systemu alert był na liście (Xiaomi Pad, 5.12.2026). Teraz każde
  odświeżenie z punktu wyżej przywraca zwinięty alert, więc wraca on przy następnym sprawdzeniu,
  a po otwarciu aplikacji od razu. Ze stałym powiadomieniem jak dotąd: 2 s po odblokowaniu.
- **Drobna poprawka dopisku o nieudanym sprawdzeniu.** Po usunięciu dopisku w powiadomieniu
  zostawała ukryta kopia pierwotnej treści (`pl.btcalert.base_text`): `recoverBuilder` przy
  `build()` przywracał stare dane. Bez wpływu na to, co widać.

Nowe teksty we wszystkich 12 językach.

Nocny test 5/6.12.2026 na 4 urządzeniach (układ jak przy 1.1.11): wszystko zgodnie z planem.
- Pad (co 10 min, bez stałego powiadomienia): alerty rano nie były zwinięte. HyperOS ustawia
  każdemu powiadomieniu zwinięcie ok. 6 h po ostatniej zmianie (`AlarmScheduler-fold`), a każde
  odświeżenie przesuwa ten termin. Przy sprawdzeniach częstszych niż co 6 h alert w ogóle się
  nie zwija. Powrotu już zwiniętego alertu ta noc nie sprawdziła.
- Pixel (co 10 min): alert o 00:58 i „Teraz” o 11:08 zgodne z cenami Binance, 61 cichych
  odświeżeń.
- Poco (co 5 min, stałe powiadomienie): dźwięk nowych alertów po 0,5–0,8 s, ciche odświeżenia,
  po odblokowaniu ponowne wysłanie po ok. 2,5 s z najnowszą treścią.
- Redmi (co 2 h, tryb samolotowy): powiadomienie o błędzie co 5 min, po wyłączeniu trybu
  samolotowego znika przy pierwszym udanym sprawdzeniu. Dopisku w alercie nie sprawdzono, bo przed
  trybem samolotowym nie było alertu.

## 1.1.11 – wersja testowa, 4.12.2026

`versionName` 1.1.11, `versionCode` 13. Nie wydana osobno – jej zmiany są w 1.1.12. Sprawdzona
przez adb w nocy 4/5.12.2026 na Pixelu 6a, Redmi 7, Poco X6 i Xiaomi Pad: logika alertów poprawna
na wszystkich czterech. Na HyperOS dźwięk alertu przy zgaszonym ekranie przychodził 0,3 s po
wysłaniu, ze stałym powiadomieniem i bez niego. W trybie samolotowym próby szły co 5 minut,
„następna próba” była aktualna, a dopisek w alercie pojawiał się i znikał zgodnie z planem.
Test wykrył dwie rzeczy poprawione w 1.1.12: alert z nocy wyglądał rano na nieaktualny, a bez
stałego powiadomienia HyperOS zwijał go na stałe.

- **Napis w karcie ceny.** Gdy monitoring działa, a cena jest równa minimum
  albo niższa, zamiast „Aktualna cena” jest „📉 BTC poniżej minimum”. Gdy jest równa maksimum albo
  wyższa – „📈 BTC powyżej maksimum”. To ten sam tytuł co w stałym powiadomieniu, w tym samym
  miejscu i tą samą czcionką co „Aktualna cena”; reszta okna bez zmian. Liczony od zapisanych
  progów i ceny z karty (`AlertLogic.cardZone`), więc tak samo przy włączonym i wyłączonym stałym
  powiadomieniu. Bez napisu, gdy monitoring jest zatrzymany, ceny jeszcze nie ma albo na ekranie
  wybrana jest inna waluta niż zapisana.
- **HyperOS: dźwięk alertu w nocy od razu.** W nocy 3/4.12.2026 na Poco X6 i Xiaomi Pad alert
  z dźwiękiem zabrzmiał 1,5–4 minuty po sprawdzeniu. HyperOS gra dźwięk z SystemUI dopiero po
  przygotowaniu widoku powiadomienia, a telefon zasypiał wcześniej. Teraz po alercie z dźwiękiem,
  przy zgaszonym ekranie, odbiornik kończy pracę 5 s później (`AlarmReceiver.SOUND_WAKE_MS`), a do
  tego czasu budzik systemu nie pozwala telefonowi zasnąć. Przy włączonym ekranie bez zmian.
- **Ciche „Nie udało się sprawdzić ceny” ma aktualną „następną próbę”.** Przy każdej kolejnej
  nieudanej próbie powiadomienie dostaje po cichu nową godzinę, ale tylko jeśli nadal jest na
  liście – usuniętego nie przywraca (`Notifications.refreshCheckFailed`). W 1.1.10 zostawała
  godzina z pierwszego powiadomienia.

## 1.1.10 – wersja testowa, 3.12.2026

`versionName` 1.1.10, `versionCode` 12, commit `fcc7c96` (komentarze w kodzie po angielsku:
`c578e93`). Nie wydana osobno – jej zmiany są w 1.1.11. Sprawdzona przez adb w nocy 3/4.12.2026
na Pixelu 6a, Redmi 7, Poco X6 i Xiaomi Pad, ze stałym powiadomieniem i bez niego: logika alertów
poprawna na wszystkich czterech. W trybie samolotowym nieudane próby szły co interwał bez przerw,
ciche „Nie udało się sprawdzić ceny” przyszło przy 3. próbie po 10 minutach, a pierwsze udane
sprawdzenie po powrocie sieci samo je usunęło.

- **Poprawka: otwieranie aplikacji nie odsuwa alertów.** W 1.1.1–1.1.9 każde otwarcie liczyło
  następne sprawdzenie od siebie i nie wysyłało „nadal…”, więc przy „co 2 h” częste zaglądanie
  odsuwało alert o wiele godzin (Pixel 6a, 3.12.2026). Teraz otwarcie może przypomnieć (limity 30
  i 15 minut) i nie rusza harmonogramu. Wyjątek: gdy do zaplanowanego zostało mniej niż 5 minut,
  a interwał jest dłuższy niż 5 minut, otwarcie je zastępuje.
- **Nieudane sprawdzenia są widoczne** i zapamiętane także po zamknięciu aplikacji przez system:
  - w oknie głównym przy źródle ceny: „Ostatnie sprawdzenie nieudane 13:17 · następna próba 13:22”;
  - w stałym powiadomieniu: „Sprawdzenie 11:17 · błąd 13:17 · następne 13:22”;
  - gdy stałe powiadomienie jest wyłączone: cichy dopisek w alercie z listy, a po 3 nieudanych
    próbach w tle i 10 minutach ciche powiadomienie „Nie udało się sprawdzić ceny” (raz na serię,
    znika po udanym sprawdzeniu).
- W wyborze interwału: „Krótkie spadki i wzrosty między sprawdzeniami mogą umknąć.”

Nowe teksty we wszystkich 12 językach.

## 1.1.9 – 30.11.2026

`versionName` 1.1.9, `versionCode` 11, tag `v1.1.9`. Zawiera wszystko z 1.1.8. Druga stabilna
wersja, sprawdzona przez adb na Pixelu 6a (GrapheneOS), Redmi 7 (LineageOS) i Xiaomi Pad
(HyperOS). Pierwsze wydanie na GitHubie, z plikiem APK.

- **Poprawka: odblokowanie na czystym Androidzie (Pixel, GrapheneOS, LineageOS).** Nie działało
  tam „Sprawdzaj też po odblokowaniu” ani ciche ponowne wysłanie powiadomień po odblokowaniu.
  - Sygnał o odblokowaniu wysyła tam SystemUI jako osobna aplikacja (na Pixelu uid 10139).
    Odbiornik aplikacji przyjmował sygnały tylko od systemu, więc Android go pomijał.
  - Na Xiaomi (HyperOS) SystemUI działa jako system (uid 1000), dlatego tam wszystko działało.
  - Teraz odbiornik przyjmuje ten sygnał od każdego nadawcy („eksportowany”). Bezpiecznie, bo
    zwykła aplikacja nie może wysłać sygnału o odblokowaniu.
- **Telefony bez blokady ekranu** (ustawienie „Brak”): włączenie ekranu liczy się jak
  odblokowanie, bo Android może tam nie wysyłać sygnału o odblokowaniu. Przy blokadzie ekranu
  bez zmian.

## 1.1.8 – wersja testowa, 29.11.2026

`versionName` 1.1.8, `versionCode` 10, commit `b00631c`. Nie wydana osobno – jej zmiany są w 1.1.9.
Pierwsza kandydatka do publikacji – po przeglądzie całego kodu według scenariuszy.

- **Tryb na żywo „Niezalecane”.** W wyborze trybu podpis zaczyna się od „Niezalecane: bardzo
  duże zużycie baterii i danych”, a opis kończy zaleceniem sprawdzania okresowego, np. co
  5 minut. Pod „Okresowo”: „Im rzadziej, tym mniejsze zużycie baterii i danych”.
- **Domyślnie „Co 5 minut”** dla nowych instalacji (do 1.1.7 tryb na żywo). Zapisane
  ustawienia się nie zmieniają.
- **Alerty z listy wracają po cichu po odblokowaniu**, tak jak od 1.1.5 stałe powiadomienie.
  HyperOS zwija przy odblokowaniu starsze powiadomienia, więc alert z nocy mógł rano trafić do
  „nieistotnych”.
- **Ostrzeżenia w aplikacji**, każde z przyciskiem „Otwórz ustawienia”:
  - wyłączony kanał „Alerty cenowe” – alerty byłyby niewidoczne;
  - „Oszczędzanie danych” blokujące sprawdzanie w tle (tryb okresowy bez stałego
    powiadomienia).
- **Dokładne alarmy bez zgody użytkownika na Androidzie 13+** (`USE_EXACT_ALARM`). Znika krok
  „Alarmy i przypomnienia” w kreatorze, a sprawdzenia są punktualne. W Google Play wymagałoby to
  uzasadnienia – szczegóły w README.
- **Bez kopii zapasowej ustawień.** Przywrócone na nowym telefonie pomijały kreator i przenosiły
  stan starych alertów.
- Alert przywracany po restarcie przy wyłączonych powiadomieniach wraca po ich włączeniu
  (wcześniej przepadał).
- README: jak pozwolić alertom omijać tryb „Nie przeszkadzać”.

Nowe teksty we wszystkich 12 językach.

## 1.1.7 – wersja testowa, 29.11.2026

`versionName` 1.1.7, `versionCode` 9, commit `3558d58`. Nie wydana osobno – jej zmiany są w 1.1.8.

- **Alert wraca po restarcie telefonu.** Android przy restarcie usuwa wszystkie powiadomienia.
  Alert, który był wtedy na liście, wraca po uruchomieniu po cichu, z tą samą treścią i godziną.
  Potem sprawdzenie po restarcie działa jak zwykle, np. zmienia alert na „wrócił”. Do 1.1.6
  alert znikał. Przy długim interwale wracał dopiero przy kolejnym sprawdzeniu, nawet po
  tygodniach.
- **Bez „co 2 tygodnie” i „co miesiąc” – najdłuższy interwał to tydzień.** Jedno sprawdzenie
  prawie nie zużywa baterii, więc tak długi interwał tylko opóźniał alerty, a i tak skracały go
  restart, aktualizacja i otwarcie aplikacji. Zapisane wcześniej zamieniają się na „co tydzień”.
- Podpis pod „Sprawdzaj też po odblokowaniu” krótko: „Najwyżej raz na minutę”.
- Opis trybu na żywo: „większe zużycie baterii i danych” (szacunkowo 30–70 MB danych na dobę).
- Stałe powiadomienie przy włączonym „Sprawdzaj też po odblokowaniu” ma kłódkę przy interwale,
  np. „Co godzinę + 🔓”.

Nowe teksty we wszystkich 12 językach.

## 1.1.6 – wersja testowa, 29.11.2026

`versionName` 1.1.6, `versionCode` 8, commit `2bd6794`. Nie wydana osobno – jej zmiany są w 1.1.7.

- Nowy przełącznik „Sprawdzaj też po odblokowaniu” pod „Sprawdzanie ceny”, tylko w trybach
  okresowych, domyślnie wyłączony:
  - każde odblokowanie to zwykłe sprawdzenie ceny, z alertami i przypomnieniami „nadal…”,
    a następne sprawdzenie liczy się od tej chwili;
  - najwyżej raz na minutę, wspólnie ze sprawdzeniem przy otwarciu aplikacji;
  - działa tylko przy włączonym stałym powiadomieniu, bo o odblokowaniu dowiaduje się tylko jego
    usługa. Bez niego przełącznik jest nieaktywny, z podpisem „Wymaga stałego powiadomienia”.
- Nowy przełącznik „Ukryj cenę między min a max” pod „Stałe powiadomienie”, domyślnie wyłączony:
  - gdy cena jest w zakresie, zwinięte powiadomienie pokazuje tylko „BTC Alert aktywny”
    i interwał, np. „Co 5 minut”;
  - po rozwinięciu widać wszystko jak dotąd: cenę, godziny sprawdzeń, min i max;
  - poniżej min albo powyżej max cena jest zawsze widoczna;
  - także ten przełącznik wymaga stałego powiadomienia.
- Krótszy wiersz w stałym powiadomieniu: „Sprawdzenie 12:45 · następne 12:50” zamiast „Ostatnie
  sprawdzenie 12:45 · następne ok. 12:50”, który na telefonie się zawijał.
- Daty bez roku, np. „następne 2.12, 12:14” zamiast „2.12.2026 12:14”. Rok jest tylko wtedy, gdy
  data wypada w innym roku niż bieżący, np. pod koniec 2026 „2.01.2027, 12:14”. Dotyczy także
  ekranu aplikacji.
- W trybie na żywo stałe powiadomienie pokazuje samo „Na żywo” zamiast „Na żywo (ok. co 1 s)”.
  Cenę sprawdza mniej więcej co sekundę, ale w powiadomieniu odświeża ją co 15 s, więc „co 1 s”
  myliło.

Nowe teksty od razu we wszystkich 12 językach.

## 1.1.5 – wersja testowa, 29.11.2026

`versionName` 1.1.5, `versionCode` 7, commit `e1544d9`. Nie wydana osobno – jej zmiany są w 1.1.6.

- Alerty bez marginesu 0,5%: zdarzeniem jest każde przejście ceny przez próg, zauważone przy
  sprawdzeniu ceny. „↩️ wrócił” pojawia się, gdy tylko cena wróci nad minimum (pod maksimum),
  a „znowu spadł” przy kolejnym przejściu. W 1.1.4 oba czekały na powrót o 0,5%, więc przy
  minimum 58 640 USD i cenie 58 641 USD alert dalej mówił „spadł do minimum!”, a stałe
  powiadomienie „BTC Alert aktywny”.
- Dźwięki i czasy bez zmian: dźwięk najwyżej co 30 minut dla danego progu, nowy alert po
  usunięciu poprzedniego najwcześniej po kwadransie i nie częściej niż co 30 minut. Te limity
  obejmują teraz także ponowne przejście przez próg po usunięciu alertu – wcześniej chronił
  przed tym margines.
- Poprawka (Xiaomi, HyperOS 3): stałe powiadomienie nie „znika” już po nocy. Nocny test 1.1.3
  na Xiaomi Pad Mini pokazał, że aplikacja i usługa działały, ale HyperOS zwinął powiadomienie
  do „nieistotnych” w chwili odblokowania (10:46:19). Poprawka z 1.1.2 wysyłała je ponownie przy
  włączeniu ekranu, czyli sekundę za wcześnie, a przy odblokowaniu pomijała, bo od wysłania nie
  minęła godzina. Teraz powiadomienie jest wysyłane ponownie ok. 2 s po każdym odblokowaniu,
  także w trybie na żywo. Test przez adb potwierdził, że takie wysłanie, nawet bez zmiany
  treści, od razu przywraca zwinięte powiadomienie. Powiadomienie zostaje ciche i ukryte na
  ekranie blokady.

## 1.1.4 – wersja testowa, 29.11.2026

`versionName` 1.1.4, `versionCode` 6, commit `eeb2b3d`. Nie wydana osobno – jej zmiany są w 1.1.5.

Alerty bez nowych ustawień, zamiast odrzuconego eksperymentu z ustawieniem „Powtarzanie alertu”:

- Tytuł stałego powiadomienia pokazuje stan ceny: „📉 BTC poniżej minimum”, „📈 BTC powyżej
  maksimum”, a w zakresie jak dotąd „BTC Alert aktywny”. Na żywo zmienia się od razu.
- Przycisk „Zatrzymaj monitoring” w alercie. Po dotknięciu alert znika.
- Po powrocie ceny do zakresu o 0,5% alert, który jest jeszcze na liście, zmienia się po cichu
  na „↩️ BTC wrócił powyżej minimum” (np. „Alert o 14:05 przy 349 120 PLN, powrót o 14:40”),
  zamiast zostawać bez zmian.
- Ponowne przekroczenie progu, gdy „wrócił” jest jeszcze na liście: „📉 BTC znowu spadł do
  minimum!” z godzinami poprzedniego alertu i powrotu.
- Po usunięciu alertu (przesunięcie, „Wyczyść wszystko”, dotknięcie) przychodzi kolejny,
  „📉 BTC nadal poniżej minimum”, jeśli cena przy sprawdzeniu nadal jest poza zakresem: najwyżej
  co 30 minut i najwcześniej kwadrans po usunięciu, nie przy otwarciu aplikacji i „Odśwież teraz”.
- Dźwięk: nowe powiadomienie zawsze, „wrócił” nigdy, „znowu…” tylko wtedy, gdy od poprzedniego
  dźwięku minęło co najmniej 30 minut. W 1.1.3 każde ponowne przekroczenie progu było głośne.

## 1.1.3 – wersja testowa, 28.11.2026

`versionName` 1.1.3, `versionCode` 5, commit `2b83e13`. Nie wydana osobno – jej zmiany są w 1.1.4.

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
Kod: tag `v1.0` w Git.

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

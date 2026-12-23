# BTC Alert – szczegółowa dokumentacja (po polsku)

Ta dokumentacja powstawała razem z aplikacją. Krótki opis jest w [README.md](../../README.md)
(po angielsku) i [README.pl.md](../../README.pl.md) (po polsku). Ścieżki i polecenia poniżej
dotyczą głównego folderu projektu. Pliki APK są w wydaniach na stronie
[Releases](https://github.com/szym0ne/btc-alert/releases) na GitHubie.

Aplikacja śledzi cenę Bitcoina i wysyła powiadomienie, gdy cena spadnie do
ustawionego minimum lub wzrośnie do maksimum. 14 walut, 12 języków.

## Wersje

Ostatnia stabilna wersja: **1.2.11** (23.12.2026, tag `v1.2.11`) – na wykresie dni wybrane z kalendarza zostają
przez godzinę, a „Zakres…” ma szare tło i ikonę kalendarza; do tego poprawki po cofnięciu błędnej daty
w telefonie. Wersja testowa 1.2.10 nie była wydana osobno – jej zmiany są w 1.2.11.

Wcześniej: **1.2.9** (22.12.2026, tag `v1.2.9`; wykres ceny, kursy EBC zamiast NBP, dźwięk alertu bez
opóźnienia na HyperOS; zawiera wersje testowe 1.2–1.2.8), **1.1.14** (7.12.2026, tag `v1.1.14`; zawiera
wersję testową 1.1.13), **1.1.12** (6.12.2026, tag `v1.1.12`; zawiera wersje testowe 1.1.10 i 1.1.11),
**1.1.9** (30.11.2026, tag `v1.1.9`) i **1.0** (26.11.2026, tag `v1.0`). Historia zmian:
[CHANGELOG.md](CHANGELOG.md).

- Kod każdej wydanej wersji jest oznaczony w Git tagiem: `v1.0`, `v1.1.9`, `v1.1.12`, `v1.1.14`, `v1.2.9`,
  `v1.2.11`. Podgląd wersji: `git checkout v1.2.11`. Poprawki do niej na osobnej gałęzi:
  `git switch -c poprawki-1.2.11 v1.2.11`.
- Pliki APK wydanych wersji (od 1.1.9) są na stronie Releases na GitHubie.
- Każda kolejna wersja dostaje wyższy `versionCode` i `versionName` w `app/build.gradle.kts`
  (1.2.11 ma 28 i 1.2.11), także każda nowa wersja testowa: 1.1 → 1.1.1 → 1.1.2… Zainstalowaną
  wersję widać na dole ekranu głównego aplikacji (od 1.1.1) i w Ustawieniach telefonu →
  Aplikacje → BTC Alert.
- Wersja dostaje tag i wydanie na GitHubie dopiero po potwierdzeniu, że działa stabilnie.

## Tryby sprawdzania ceny

Użytkownik wybiera częstotliwość w ustawieniu „Sprawdzanie ceny”:

| Tryb | Jak działa | Bateria i dane | Opóźnienie alertu |
|---|---|---|---|
| **Na żywo (WebSocket)** – niezalecany | Stałe połączenie z Binance, cena ok. co 1 s. | bardzo duże zużycie; szacunkowo 30–35 MB danych na dobę na parę walut (z parą waluty, np. EUR, do ok. 70 MB, czyli 1–2 GB miesięcznie) | ok. 1 s |
| **Co minutę, co 5 minut (domyślnie), co 10, 30 minut, co godzinę, co 2, 4, 8 godzin, raz na dobę, co 3 dni, co tydzień** | Alarm budzi aplikację, jedno zapytanie REST, aplikacja znowu usypia. | mniejsze zużycie; szacunkowo kilka KB na sprawdzenie, np. „co 5 minut” ok. 2 MB na dobę | do wybranego interwału |

- Na żywo Binance wysyła cenę (strumień `@miniTicker`) co sekundę przez całą dobę – stąd
  zużycie danych. Liczby powyżej to szacunki (wiadomość ok. 250 B plus narzut połączenia), nie
  pomiar.
- W wyborze trybu „Na żywo” ma podpis zaczynający się od „Niezalecane: bardzo duże zużycie
  baterii i danych”, a jego opis kończy się zaleceniem sprawdzania okresowego, np. co 5 minut.
  Pod nagłówkiem „Okresowo” jest zdanie „Im rzadziej, tym mniejsze zużycie baterii i danych”
  (zamiast grafiki – lista idzie od „co minutę” do „co tydzień”). Tak jest od 1.1.8.
- Domyślnie (nowa instalacja) sprawdzanie jest „co 5 minut” – od 1.1.8; wcześniej domyślny był
  tryb na żywo. Zapisane ustawienia się nie zmieniają.

- Najdłuższy interwał to tydzień (od 1.1.7). „Co 2 tygodnie” i „co miesiąc” zostały usunięte.
  Jedno sprawdzenie prawie nie zużywa baterii, więc tak długi interwał tylko opóźniał alerty.
  I tak skracały go restart telefonu, aktualizacja i otwarcie aplikacji. Zapisane wcześniej
  zamieniają się na „co tydzień”.
- Każde sprawdzenie liczy następne od chwili, w której się odbyło (np. 13:45 + 2 h = 15:45):
  z harmonogramu, po odblokowaniu, przyciskiem „Odśwież teraz” i przy wyborze innej waluty na
  ekranie. Od 1.2.7 „Odśwież teraz” przy wybranej, ale niezapisanej walucie pyta o nią razem
  z zapisaną; alerty liczą się zawsze w zapisanej.
  Inaczej otwarcie aplikacji: sprawdza cenę, ale nie przesuwa następnego sprawdzenia.
  Wyjątek: gdy do zaplanowanego zostało mniej niż 5 minut, otwarcie je zastępuje i następne liczy
  się od otwarcia (np. otwarcie 13:30, zaplanowane 13:32 → następne 15:30, a nie 13:32). Nie
  dotyczy to interwałów 1 i 5 minut. Gdy sprawdzenie się nie uda (np. brak internetu), kolejna
  próba jest za 5 minut. Nieudane sprawdzenie przy otwarciu, które nie zastąpiło zaplanowanego,
  niczego nie zmienia w harmonogramie.
- Aplikacja sprawdza cenę przy każdym otwarciu, także po powrocie do niej, ale najwyżej raz na
  minutę: nie, gdy ostatnie sprawdzenie albo poprzednia taka próba były mniej niż minutę temu
  (np. obrócenie ekranu, szybkie przełączanie aplikacji). Tak samo przy wyłączonym monitoringu,
  tylko bez harmonogramu. W trybie na żywo cenę dostarcza usługa.
- Sprawdzenie przy otwarciu wysyła też zaległy alert „nadal…” (z limitami 30 i 15 minut) i nie
  odsuwa harmonogramu, więc otwieranie aplikacji tylko zagęszcza sprawdzenia. W 1.1.1–1.1.9 każde
  otwarcie liczyło następne sprawdzenie od siebie i nie przypominało, więc częste otwieranie mogło
  odsuwać alert o wiele godzin (Pixel 6a, 3.12.2026).
- Cena jest znana tylko z chwili sprawdzenia. Spadek albo wzrost, który zacznie się i skończy
  między sprawdzeniami, może umknąć – przy długim interwale częściej.
- **„Sprawdzaj też po odblokowaniu”** (przełącznik pod „Sprawdzanie ceny”, tylko tryby
  okresowe, domyślnie wyłączony). Każde odblokowanie telefonu to wtedy zwykłe sprawdzenie, tak
  jak z harmonogramu, z alertami i przypomnieniami „nadal…”. Następne sprawdzenie liczy się od
  tej chwili, a interwał zostaje na czas, gdy telefon leży nieużywany. Najwyżej raz na minutę,
  wspólnie ze sprawdzeniem przy otwarciu aplikacji, więc odblokowanie i zaraz potem otwarcie
  aplikacji to jedno zapytanie.
  - Działa tylko przy włączonym stałym powiadomieniu. Od Androida 8 o odblokowaniu dowiaduje się
    tylko aplikacja, która akurat działa, a w trybach okresowych działa tylko usługa stałego
    powiadomienia. Bez niego przełącznik jest nieaktywny, z podpisem „Wymaga stałego
    powiadomienia”. Zapisany wybór wraca po ponownym włączeniu powiadomienia.
  - Sygnał o odblokowaniu (`ACTION_USER_PRESENT`) na czystym Androidzie, np. Pixel albo
    GrapheneOS, wysyła SystemUI – osobna aplikacja systemowa, a nie sam system. Dlatego
    odbiornik musi być „eksportowany” (`RECEIVER_EXPORTED`). Do 1.1.8 nie był i na Pixelu
    odblokowanie przechodziło niezauważone, a na HyperOS działało. Poprawka od 1.1.9. To
    bezpieczne: zwykła aplikacja nie może wysłać tego sygnału. Na Xiaomi Pad SystemUI działa
    jako system (uid 1000), na Pixelu jako osobna aplikacja (uid 10139) – sprawdzone przez adb
    30.11.2026.
  - Telefon bez blokady ekranu (ustawienie „Brak”): od 1.1.9 włączenie ekranu liczy się jak
    odblokowanie, bo Android może tam nie wysyłać sygnału o odblokowaniu. Przy blokadzie
    ekranu, nawet samym przesunięciu, aplikacja czeka na odblokowanie.
  - Podpis po włączeniu to krótko „Najwyżej raz na minutę” (od 1.1.7, wcześniej dłuższy, z opisem
    liczenia interwału).
  - Włączona opcja jest widoczna w stałym powiadomieniu: przy interwale jest otwarta kłódka,
    np. „Co godzinę + 🔓” (od 1.1.7). Wygląd kłódki zależy od czcionki emoji w telefonie.
- Po restarcie telefonu Android kasuje alarmy, więc aplikacja sprawdza cenę od razu i od tej
  chwili liczy interwał od nowa. Działa to także bez stałego powiadomienia, bo Android
  powiadamia aplikacje o uruchomieniu systemu. Na Xiaomi warunkiem jest „Autostart” z kreatora.

Tryby okresowe korzystają z `AlarmManager` (alarmy „WAKEUP”, działają też w trybie Doze).
Zwykłe timery w aplikacji zatrzymują się, gdy telefon głęboko śpi, więc nie nadają się do tego.
Dokładne alarmy (od 1.1.8): na Androidzie 13 i nowszym aplikacja ma uprawnienie
`USE_EXACT_ALARM`, które system przyznaje przy instalacji – bez kroku w kreatorze i bez
wchodzenia w ustawienia. Na Androidzie 12 używa **„Alarmy i przypomnienia”**
(`SCHEDULE_EXACT_ALARM`), domyślnie włączonego. Gdyby dokładne alarmy były niedostępne,
kreator prosi o „Alarmy i przypomnienia”, a aplikacja używa alarmów niedokładnych (Android może
wtedy opóźniać sprawdzenia). Uwaga: Google Play dopuszcza `USE_EXACT_ALARM` tylko dla budzików
i kalendarzy – przy publikacji tam trzeba by usunąć je z `AndroidManifest.xml` (wróci krok
w kreatorze). F-Droid i GitHub nie mają takiej zasady.

## Stałe powiadomienie „BTC Alert aktywny”

Gdy monitoring jest włączony, w każdym trybie widać ciche powiadomienie, bez dźwięku i wibracji:

```
BTC Alert aktywny
BTC: 385 412 PLN · Na żywo
min 350 000 PLN · max 400 000 PLN
```

```
BTC Alert aktywny
BTC: 385 412 PLN · Co 5 minut
Sprawdzenie 14:05 · następne 14:10
min 350 000 PLN · max 400 000 PLN
```

- Tytuł pokazuje stan ceny (od 1.1.4): „📉 BTC poniżej minimum”, gdy cena jest równa minimum
  albo niższa, „📈 BTC powyżej maksimum”, gdy jest równa maksimum albo wyższa, a w zakresie
  „BTC Alert aktywny”. Stan liczy się wprost z ceny, tak samo jak alerty (od 1.1.5 bez
  marginesu). Dzięki temu po usunięciu alertu nadal widać, że cena jest poza zakresem. Na żywo
  tytuł zmienia się od razu, a nie dopiero przy odświeżeniu co 15 s.
  ```
  📉 BTC poniżej minimum
  BTC: 345 120 PLN · Co 5 minut
  Sprawdzenie 14:05 · następne 14:10
  min 350 000 PLN · max 400 000 PLN
  ```
- Na żywo aplikacja dostaje cenę i sprawdza progi mniej więcej co sekundę, ale cenę w stałym
  powiadomieniu odświeża najwyżej co 15 s (od razu przy zmianie stanu albo połączenia), żeby
  nie obciążać systemu i baterii. Dlatego powiadomienie pisze samo „Na żywo”. Do 1.1.5 było
  „Na żywo (ok. co 1 s)”, co sugerowało odświeżanie co sekundę.
- Po nieudanym sprawdzeniu (od 1.1.10) wiersz z godzinami ma „błąd 14:10”. Bez stałego
  powiadomienia: cichy dopisek w alercie z listy, a po 3 nieudanych próbach w tle i 10 minutach
  ciche „Nie udało się sprawdzić ceny” (raz na serię). Od 1.1.11 przy każdej kolejnej nieudanej
  próbie dostaje ono po cichu nową godzinę „następnej próby”, jeśli nadal jest na liście.
  Otwarcie aplikacji i „Odśwież teraz” nie liczą się do serii. W oknie głównym błąd jest przy
  źródle ceny.
- Wiersz z godzinami jest krótki, żeby mieścił się w jednej linii: „Sprawdzenie 14:05 ·
  następne 14:10”. Do 1.1.5 było „Ostatnie sprawdzenie 14:05 · następne ok. 14:10”. Godzina
  dzisiejsza jest bez daty. Inny dzień ma datę bez roku, np. „następne 2.12, 14:05”. Rok jest
  tylko wtedy, gdy data wypada w innym roku niż bieżący, np. pod koniec 2026 „następne
  2.01.2027, 14:05”. Tak samo zapisuje datę ekran aplikacji.
- **„Ukryj cenę między min a max”** (przełącznik pod „Stałe powiadomienie”, od 1.1.6,
  domyślnie wyłączony). Gdy cena jest w zakresie, zwinięte powiadomienie pokazuje tylko tytuł
  i tryb, a po rozwinięciu wszystko jak zwykle. Poniżej min albo powyżej max cena jest zawsze
  widoczna. Android czasem sam pokazuje rozwinięte powiadomienie, które jest pierwsze albo
  jedyne na liście, i wtedy cenę widać od razu. Bez stałego powiadomienia przełącznik jest
  nieaktywny.
  ```
  Zwinięte:        BTC Alert aktywny
                   Co 5 minut
  Po rozwinięciu:  BTC Alert aktywny
                   BTC: 385 412 PLN · Co 5 minut
                   Sprawdzenie 14:05 · następne 14:10
                   min 350 000 PLN · max 400 000 PLN
  ```
- Kwoty w powiadomieniach (także w alertach) są bez części dziesiętnej, zaokrąglone
  matematycznie (,50 w górę), żeby łatwiej je było przeczytać. Na ekranie aplikacji są z groszami.

- W każdym trybie należy do usługi pierwszoplanowej (foreground service). W trybie na żywo to
  usługa z WebSocketem, a powiadomienie odświeża się co ok. 15 s. W trybach okresowych to osobna
  usługa `StatusService`, która tylko trzyma powiadomienie i między sprawdzeniami nic nie robi
  (nie ma wątków ani połączeń, cenę sprawdzają alarmy). Powiadomienie odświeża się wtedy po
  każdym sprawdzeniu.
- Dlaczego usługa także w trybach okresowych: zwykłe powiadomienie nie chroni procesu aplikacji,
  a Xiaomi (HyperOS) potrafi zamknąć aplikację w tle tak jak „Wymuś zatrzymanie”. Android usuwa
  wtedy powiadomienia i alarmy aplikacji, więc do jej otwarcia stawałyby też sprawdzenia ceny.
  Proces z usługą pierwszoplanową system zamyka znacznie rzadziej, a gdy to zrobi, uruchamia
  usługę ponownie (`START_STICKY`). Tak samo działa np. Screen Time.
- HyperOS 3 w chwili odblokowania zwija starsze powiadomienia, także powiadomienia usług, np. rano
  po nocy bez używania tabletu. W logach SystemUI to „nieistotne” (`FoldLogger`), ale na Xiaomi Pad
  nie ma takiej grupy: zwinięte powiadomienie po prostu znika z listy. Stałe powiadomienie wyglądało więc,
  jakby znikało w nocy, choć aplikacja i usługa działały (testy na Xiaomi Pad Mini 28.11.2026
  i 29.11.2026). Każda aktualizacja po zwinięciu przywraca je na listę. Dlatego od 1.1.5 usługa
  wysyła powiadomienie ponownie, bez zmiany treści, ok. 2 s po każdym odblokowaniu, w trybach
  okresowych i na żywo. Tak samo robi Screen Time. W 1.1.2–1.1.4 aplikacja wysyłała je przy
  włączeniu ekranu, czyli przed zwinięciem, więc to nie pomagało.
- Od 1.1.8 w tej samej chwili po cichu wracają także alerty z listy – HyperOS zwija przy
  odblokowaniu wszystkie starsze powiadomienia, więc alert z nocy mógłby rano zniknąć z listy.
  To ten sam obiekt powiadomienia z flagą „tylko raz” (`FLAG_ONLY_ALERT_ONCE`):
  bez dźwięku i bez zmiany treści. Działa przy włączonym stałym powiadomieniu albo na żywo
  (tylko wtedy aplikacja słyszy odblokowanie).
- Bez stałego powiadomienia (od 1.1.12) zwinięty alert wraca przy następnym sprawdzeniu, bo każde
  sprawdzenie po cichu odświeża alert z listy (patrz [Alerty](#alerty)), a także od razu po
  otwarciu aplikacji. Do 1.1.11 zostawał zwinięty, a aplikacja nie wysyłała też „nadal…”, bo dla
  systemu alert był na liście (Xiaomi Pad, noc 4/5.12.2026).
- Kiedy HyperOS zwija (logi SystemUI `AlarmScheduler-fold`, Xiaomi Pad, noce 4/5 i 5/6.12.2026):
  dokładnie 6 h po aktualizacji powiadomienia. Pierwsze wysłanie nie ustawia tego budzika, ustawia
  go każde kolejne, a każde następne go przesuwa. Dlatego od 1.1.12 przy sprawdzaniu co 4 godziny
  lub częściej alert w ogóle się nie zwija. Przy dłuższych interwałach od 1.1.13 aplikacja co 4 h po
  cichu wysyła alert z listy ponownie, bez zmiany treści (`AlarmReceiver.ACTION_KEEP_ALERTS`). Nie
  sprawdza przy tym ceny i nie zmienia harmonogramu sprawdzeń.
- Powiadomienie jest ciche, więc telefony, które ukrywają ciche powiadomienia na ekranie blokady
  (na testowanym tablecie Xiaomi tak jest domyślnie), pokazują je dopiero po odblokowaniu.
- Usługa startuje przy włączeniu monitoringu, po restarcie telefonu, przy otwarciu aplikacji
  i przy każdym sprawdzeniu ceny, jeśli akurat nie działa. Gdy Android nie pozwoli uruchomić jej
  z tła (np. po cofnięciu „działania w tle bez ograniczeń”), zostaje samo zwykłe powiadomienie.
- Na Androidzie 13+ aplikacja jest wtedy także na liście aktywnych aplikacji w szybkich
  ustawieniach, tak jak w trybie na żywo.
- Przycisk „Zatrzymaj” wyłącza monitoring w każdym trybie, a powiadomienie wtedy znika.
- Od Androida 14 każde powiadomienie da się przesunąć. Dopóki monitoring działa, aplikacja
  od razu pokazuje je ponownie.
- Po restarcie telefonu pojawia się znowu razem ze wznowieniem monitoringu.

Powiadomienie można wyłączyć przełącznikiem „Stałe powiadomienie” na ekranie głównym:
- **Tryby okresowe:** powiadomienia nie ma wcale i nie działa żadna usługa.
- **Tryb na żywo:** Android wymaga powiadomienia od usługi, która stale działa w tle, i nie
  pozwala aplikacji samej go ukryć ani zminimalizować. Gdy ustawienie jest wyłączone,
  powiadomienie po przesunięciu już nie wraca. Zminimalizować je można w ustawieniach
  powiadomień Androida (przycisk „Ustawienia powiadomienia”).
- Alerty o cenie działają tak samo przy obu ustawieniach. W trybach okresowych bez usługi
  telefony, które agresywnie zamykają aplikacje w tle (np. Xiaomi), mogą jednak łatwiej zamknąć
  aplikację, a wtedy do jej otwarcia nie ma sprawdzeń ani alertów.

## Źródła ceny

1. **Binance WebSocket** (tryb na żywo): jedno połączenie, kilka strumieni naraz – zawsze
   `btcusdt@miniTicker` (cena w USD) i para zapisanej waluty, jeśli ją ma (np. `btcjpy@miniTicker`).
2. **Binance REST** (tryby okresowe, odświeżanie i zapas, gdy WebSocket jest rozłączony): jedno
   zapytanie o potrzebne pary, np. `GET /api/v3/ticker/price?symbols=["BTCUSDT","BTCJPY"]`.
   Po błędzie aplikacja próbuje serwera `data-api.binance.vision`, który udostępnia tylko dane
   rynkowe, a potem samej pary BTC/USDT. Dzięki temu działa też tam, gdzie Binance blokuje główny
   adres, np. w USA (19.12.2026: `api.binance.com` odpowiadał HTTP 451, drugi adres normalnie).
3. **CoinGecko** (ostatnia deska ratunku): cena w USD i w walutach z parą na Binance, poza ARS. Pod ceną
   z CoinGecko jest dopisek „Powered by CoinGecko”, którego wymaga regulamin API CoinGecko (od 1.2).

Gdy zawiodą wszystkie źródła, pod ceną jest błąd ostatniego z nich. Przy włączonym monitoringu
okresowym okno pokazuje zamiast niego „Ostatnie sprawdzenie nieudane … · następna próba …”.
Od 1.1.14 brak internetu (np. tryb samolotowy: nie da się rozwiązać żadnego adresu) daje napis
„Brak internetu – nie udało się pobrać ceny” zamiast angielskiego komunikatu Androida o CoinGecko
(`NoInternetException`).

Jedno zapytanie trwa najwyżej 10 s, a całe sprawdzenie 25 s. Gdy połączenie zerwie się albo zamilknie
w połowie odpowiedzi, to też błąd i aplikacja pyta następny serwer. Do 1.1.14 takie zapytanie nigdy się
nie kończyło, więc przepadało całe sprawdzenie, a w trybie na żywo mogło stanąć odświeżanie kursów walut.

Binance podaje cenę w dolarach w parze **BTC/USDT**. USDT to stablecoin powiązany z dolarem
(≈ 1 USD), dlatego aplikacja traktuje tę cenę jako cenę w USD.

## Waluty

Kolejność według światowej renomy waluty. Pary sprawdzone na Binance 26.11.2026.

| # | Waluta | Skąd cena |
|---|---|---|
| 1 | USD – dolar amerykański | Binance BTC/USDT |
| 2 | EUR – euro | Binance BTC/EUR (zapas: kurs EBC) |
| 3 | JPY – jen (bez części dziesiętnej) | Binance BTC/JPY (zapas: kurs EBC) |
| 4 | GBP – funt szterling | kurs EBC (para BTC/GBP na Binance jest wstrzymana) |
| 5 | CHF – frank szwajcarski | kurs EBC |
| 6 | CNY – juan | kurs EBC |
| 7 | CAD – dolar kanadyjski | kurs EBC |
| 8 | AUD – dolar australijski | kurs EBC |
| 9 | MXN – peso meksykańskie | Binance BTC/MXN (zapas: kurs EBC) |
| 10 | BRL – real brazylijski | Binance BTC/BRL (zapas: kurs EBC) |
| 11 | PLN – złoty | kurs EBC |
| 12 | CZK – korona czeska | kurs EBC |
| 13 | TRY – lira turecka | Binance BTC/TRY (zapas: kurs EBC) |
| 14 | ARS – peso argentyńskie | Binance BTC/ARS, **bez zapasu** |

- **ARS bez zapasu:** EBC nie publikuje kursu peso od 30.10.2020. Zresztą cena BTC/ARS na Binance
  odzwierciedla rynkowy kurs peso, który 26.11.2026 różnił się od oficjalnego o 10,6%, więc
  przeliczenie mogłoby dawać fałszywe alerty. Z tego samego powodu od 1.2 aplikacja nie bierze ceny
  w ARS z CoinGecko (19.12.2026 była o 7% niższa niż na Binance). Gdy ceny z Binance brak, aplikacja
  pokazuje „Brak aktualnej ceny”.
- **Mało płynne pary (BTC/MXN, BTC/ARS):** potrafią nie mieć transakcji przez ponad godzinę
  (26.11.2026 najdłuższa przerwa: MXN 171 min, ARS 76 min), a WebSocket nic wtedy nie wysyła.
  W trybie na żywo, gdy z pary nie było wiadomości przez 5 minut, aplikacja pobiera jej ostatnią
  cenę przez REST. Cena z pary starsza o ponad 15 minut od ceny w USD (np. gdy Binance REST jest
  niedostępny) jest zastępowana przeliczeniem po kursie EBC, a w ARS – komunikatem o braku ceny.
- **Wybór waluty:** przyciski USD, EUR, waluty kraju telefonu i ostatnio wybranej z listy, a pod
  przyciskiem „Więcej” lista wszystkich walut z nazwą i źródłem ceny.
- **Domyślna waluta** to waluta kraju ustawionego w telefonie (np. Polska → PLN, Niemcy → EUR),
  a gdy jej nie ma w aplikacji – USD. Kraj pochodzi z ustawień telefonu, a nie z języka
  wybranego w aplikacji, więc np. polski telefon z aplikacją po turecku nadal ma przycisk PLN.
- **Przeliczanie progów:** przy zmianie waluty kwoty min i max zmieniają się proporcjonalnie do
  aktualnych cen BTC w obu walutach, z tych samych źródeł co „Aktualna cena” (np. USD → PLN po
  kursie EBC, USD → EUR według BTC/EUR ÷ BTC/USDT z Binance). Wynik jest zaokrąglany do pełnych
  jednostek. Gdy brakuje ceny, kwoty zostają bez zmian i pojawia się komunikat.

Gdy monitoring działa, a cena jest na progu albo za nim, karta ma zamiast „Aktualna cena”, w tym
samym miejscu i tą samą czcionką, tytuł jak stałe powiadomienie: „📉 BTC poniżej minimum” albo
„📈 BTC powyżej maksimum” (od 1.1.11). Liczy się od zapisanych progów, więc po zatrzymaniu
monitoringu i przy innej walucie wybranej bez „Zapisz” jest „Aktualna cena”.

Pod ceną w karcie widać, skąd pochodzi:

```
Źródło: Binance BTC/USDT (REST) · 14:05:12
```

```
Na podstawie BTC/USDT z Binance WebSocket · 14:05:12
wyliczone z kursów EBC (2026-12-18): 1 USD = 4,1464 PLN
```

„Wyliczone”, bo EBC podaje tylko kursy za 1 EUR, a kurs dolara liczy z nich aplikacja (od 1.2.1).
Po aktualizacji z 1.1.14 lub starszej, dopóki nie przyjdą pierwsze kursy EBC, jest tam „przeliczone po
kursie NBP (…)”.

### Przeliczanie po kursie EBC

Ceny walut bez pary na Binance (i pozostałych w zapasie) są obliczane z ceny w USD po
**kursach referencyjnych Europejskiego Banku Centralnego**, przez euro (od 1.2):

```
cena_X = cena_USD ÷ kurs_USD/EUR × kurs_X/EUR     (np. X = PLN, GBP, CZK; dla EUR kurs_X/EUR = 1)
```

Przykład z 18.12.2026: 45 589,64 USD ÷ 1,0704 × 4,4383 ≈ 189 033 PLN.

- Źródło: plik EBC z najnowszymi kursami wszystkich walut (ok. 1,5 KB, bez klucza), jedno zapytanie (`FxRates.kt`):
  `https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml`. Aplikacja czyta z niego datę (`time`) i kurs
  każdej swojej waluty (`rate`) – ile jej jednostek jest wart 1 EUR.
- To te same kursy co w API EBC (`data-api.ecb.europa.eu`), ale plik przychodzi od razu. 19.12.2026 API
  odpowiadało na takie pytanie przeważnie po 3–50 s, a plik po 0,2 s. Sprawdzenie ceny czeka na kurs
  najwyżej 10 s.
- EBC publikuje kursy **w dni robocze TARGET, ok. 16:00** czasu środkowoeuropejskiego (bez 1.01,
  Wielkiego Piątku, Poniedziałku Wielkanocnego, 1.05, 25 i 26.12). Przed 16:00, w weekendy i święta
  najnowszy jest kurs z poprzedniego dnia roboczego.
- Aplikacja pyta EBC o kursy **raz na dzień roboczy**: przy **pierwszym sprawdzeniu ceny po 16:00** czasu
  we Frankfurcie (także przy otwarciu aplikacji), a gdy telefon był wtedy wyłączony albo bez internetu – przy
  pierwszym sprawdzeniu później, także następnego ranka. Gdy EBC odpowie, ale bez kursu z tego dnia (spóźnienie
  albo święto TARGET), pyta znowu co 5 minut do 17:00, potem co godzinę, do północy. Gdy EBC nie odpowiada wcale,
  pyta co 5 minut, także po północy, aż odpowie. Poza tym nic do 16:00 następnego dnia roboczego – zwykle jedno
  pytanie dziennie (plik ma ok. 1,5 KB). W trybie „Na żywo” aplikacja sprawdza to co 15 minut. Liczy się czas
  we Frankfurcie, także na telefonie w innej strefie czasowej. Tak jest od 1.2.6; wcześniej aplikacja pytała
  raz na godzinę, więc nowy kurs przychodził dopiero do ok. 17:00 (21.12.2026 EBC zmienił plik o 15:56,
  a aplikacja o 16:15 pokazywała jeszcze kurs z 18.12). Kursy pobrane, gdy data w telefonie była przez pomyłkę
  ustawiona do przodu, po jej cofnięciu się nie liczą (od 1.2.10).
- Aplikacja zapamiętuje ostatnie kursy. Gdy EBC jest chwilowo
  niedostępny albo odpowie czymś innym niż plik z kursami, aplikacja używa ostatnich zapamiętanych kursów,
  a błąd trafia do logu (znacznik `FxRates`, widoczny przez adb). Waluta, której zabraknie
  w odpowiedzi, zachowuje poprzedni kurs razem z jego datą.
- **Android 8–14** (od 1.2.1): certyfikat strony EBC wystawia „Sectigo Public Server Authentication
  Root E46”, którego Android zna dopiero od wersji 15. Dlatego aplikacja ma certyfikaty tego wystawcy
  (E46 i R46) w `res/raw` i ufa im tylko dla `ecb.europa.eu` (`res/xml/network_security_config.xml`).
  Bez nich starszy telefon nie łączy się z EBC, jak Redmi 7 z Androidem 14 w wersji testowej 1.2.
- Gdy najnowszy znany kurs jest **starszy niż tydzień** mimo próby odświeżenia, pod linią z kursem
  pojawia się czerwony napis „Kurs nieaktualny – nie udało się pobrać nowszego”. Ceny i alerty działają
  dalej na tym kursie, a powiadomienia się nie zmieniają. Najdłuższa zwykła przerwa EBC (Wielkanoc,
  Boże Narodzenie) to 5 dni, więc napis oznacza trwały problem, np. zmianę adresu pliku.
- Jeśli kursu nie ma wcale (pierwsze uruchomienie bez dostępu do EBC), przeliczona cena nie jest
  wyświetlana, a alerty w tej walucie są wstrzymane do czasu pobrania kursu. Aplikacja nie
  porównuje progów np. w PLN z ceną w USD.
- Przy cenie przeliczonej widać użyty kurs i jego datę, np. `1 USD = 4,1464 PLN` albo `1 USD = 0,9342 EUR`.
- Kliknięcie waluty od razu zmienia „Aktualną cenę”, jeszcze przed zapisaniem. Progi alertów
  przechodzą na nową walutę dopiero po „Zapisz”.
- Kurs referencyjny EBC nie jest kursem, po którym realnie wymienisz pieniądze. Cena w PLN jest
  więc przybliżeniem ceny rynkowej.
- **Aktualizacja z 1.1.14 lub starszej:** kursy zapamiętane przez starszą wersję są przeliczane
  na postać EBC, więc bez internetu ceny i alerty działają dalej, dokładnie jak przed aktualizacją.
  Pierwsze sprawdzenie z internetem pobiera kursy EBC. Stary zapis zostaje nietknięty, a kursy EBC
  mają osobny klucz, więc starsza wersja zainstalowana na nowszą nie odczyta ich jako swoich.

## Wykres (od 1.2)

Przycisk „Wykres” na karcie ceny otwiera wykres ceny BTC w walucie z tej karty. To osobny ekran
(`ChartActivity`) z własnym kodem sieciowym: ustawienia alertów tylko czyta i nie wpływa na sprawdzanie ceny.

- **Okresy:** 24 h, 7 dni (domyślnie), 30 dni, 90 dni, 1 rok, 5 lat, wszystko (od 17.08.2017) albo dni
  z kalendarza („Zakres…”). Ostatni wybrany przycisk jest zapamiętywany, a dni z kalendarza zostają przez godzinę
  od wyjścia z wykresu (od 1.2.10): wykres otwiera się wtedy na nich, a po wybraniu przycisku ma je jeszcze kalendarz.
- **Ceny:** świece BTC/USDT z Binance, a dla ARS BTC/ARS (od 21.06.2023). W pozostałych 12 walutach każdy
  punkt jest przeliczony kursem EBC z jego chwili, więc stary wykres w PLN nie zmienia się razem
  z dzisiejszym kursem. W EUR, JPY, MXN, BRL i TRY koniec wykresu może się różnić od ceny na karcie o ułamek
  procenta, bo karta bierze cenę prosto z pary na Binance.
- **Kursy:** plik EBC z całą historią, `https://www.ecb.europa.eu/stats/eurofxref/eurofxref-hist.zip`. Zaczyna się
  od najnowszego dnia, więc aplikacja czyta tylko jego początek (24 KB dla roku) i przerywa pobieranie. Pobrany
  plik trzyma w pamięci według tej samej zasady co kursy alertów (od 1.2.6; wcześniej przez godzinę): po 16:00
  wykres pobiera go od nowa i liczy po nowym kursie, a potem nie pobiera go do następnej publikacji.
- **Zapas:** CoinGecko, gdy Binance nie odpowiada – do roku wstecz i nie dla ARS, gdzie jego cena różni się o 7%.
  Starsze dane CoinGecko są płatne, więc „5 lat” i „Wszystko” pokazują wtedy „Binance niedostępny – CoinGecko
  ma ceny tylko z ostatniego roku”, a nie skrócony wykres. Dopóki na ekranie są dane z CoinGecko, kalendarz
  też pozwala wybrać tylko ostatni rok.
- **Kalendarz „Zakres…”** (przycisk u góry po prawej, od 1.2.11 na szarym tle i z ikoną kalendarza):
  dni dotknięte w kalendarzu albo wpisane w pola „Od” i „Do”, od pierwszej świecy Binance do dzisiaj. Przy innej
  dacie widać, które są możliwe, np. „Możliwe daty: 17.08.2017 – 20.12.2026”, a gdy „Od” jest późniejsze niż
  „Do” – „Nieprawidłowy zakres dat”.
- **Pełny ekran:** poziomo, bez pasków systemowych. W jednym wierszu nad wykresem stoi cena, „Zakres…” (od 1.2.2)
  i okresy; strzałka pokazuje, że część okresów się nie zmieściła.
- **Progi alertów** to linie min i max na wykresie w zapisanej walucie, gdy monitorowanie jest włączone.
  Próg poza wykresem ma etykietę przy krawędzi ze strzałką.
- **Kreski przy progach (od 1.2.3):** punkt linii to cena na końcu świecy, a świeca obejmuje do tygodnia. Gdy
  w środku świecy cena doszła do progu, a linia na obu końcach tej świecy jest po drugiej stronie, od linii
  do najniższej (najwyższej) ceny świecy biegnie jaśniejsza kreska. W jednym miejscu najwyżej jedna, najgłębsza:
  następna dopiero o 2% szerokości wykresu dalej, a tak blisko miejsca, gdzie linia sama przecina próg, żadna.
  Dlatego cena krążąca wokół progu nie robi plam. Dla kreski oś rozszerza się najwyżej o ćwierć rozpiętości
  linii, a dłuższa kończy się na krawędzi, jak przy pomyłkowej transakcji BTC/ARS po 299 299 299 z 7.07.2025.
- **Etykiety progów (od 1.2.4):** „max” stoi nad swoją linią, „min” pod swoją, przy lewej krawędzi. Etykieta,
  która zasłoniłaby tam linię ceny, punkt albo kreskę, przesuwa się wzdłuż swojej linii tam, gdzie zasłania
  najmniej (przy remisie najbardziej w lewo). Na drugą stronę linii przechodzi tylko wtedy, gdy tam zasłania mniej
  i nie sięga drugiego progu. Etykiety nie nachodzą na siebie.
- **Dotyk:** dotknięcie pokazuje cenę i datę na 3 sekundy, przytrzymanie i przesuwanie – pod palcem.
  Data to koniec świecy; przy okresie „1 rok” to północ UTC, czyli w Polsce 01:00 (latem 02:00).
  Cena pod palcem to cena na końcu świecy, jak na linii. Na świecy z kreską (od 1.2.5) stoi pod nią też
  „max świecy” albo „min świecy” – najwyższa albo najniższa cena tej świecy, czyli koniec kreski; przy obu
  kreskach najpierw max. Od 1.2.8 tak samo na przygaszonym wykresie bez internetu, z dymkiem w pełnym kolorze;
  podczas ładowania wykres nie reaguje.
- **Odświeżanie:** przy otwarciu, po powrocie na ekran wykresu i przy zmianie okresu, jeśli dane mają 5 minut
  (do 1.2.8: minutę), cena na karcie jest od nich nowsza (od 1.2.7) albo inny okres pokazał już cenę nowszą o ponad
  minutę (od 1.2.9). W innym razie wykres jest z pamięci, bez pobierania. Na żywo karta ma nową cenę co sekundę, więc
  każde otwarcie pobiera wykres od nowa. Po powrocie z wykresu na ekran główny karta odświeża się sama, jeśli ostatnie
  sprawdzenie było ponad minutę temu, więc wtedy następne otwarcie też go pobierze. W trakcie oglądania wykres się
  nie zmienia, a godzina ostatniej ceny stoi w linii źródła. Wykres z CoinGecko pobiera się od nowa po minucie.
- **Błędy** mają krótki komunikat i „Spróbuj ponownie”; szczegóły są w logu (znacznik `Chart`, widoczny przez adb).
  Od 1.2.7, gdy nowego wykresu nie da się pobrać (np. bez internetu), pod komunikatem zostaje przygaszony ostatni wykres
  w tej walucie i z tego okresu, najwyżej sprzed 24 godzin. Jest tylko w pamięci aplikacji, więc znika, gdy system ją zamknie.
  Źródło i godzina ostatniej ceny są wtedy w pełnym kolorze: pod wykresem, a na pełnym ekranie pod komunikatem.

Powody tych decyzji i szczegóły: [spec-wykres.md](spec-wykres.md).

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

Każdy próg ma jedno powiadomienie z alertem. Nowy alert zastępuje poprzedni, więc na liście
nie zbierają się kolejne. Bez nowych ustawień (od 1.1.4), bez marginesów (od 1.1.5):

| Sytuacja przy sprawdzeniu ceny | Alert | Dźwięk |
|---|---|---|
| Cena przeszła przez próg (jest na progu albo za nim) | „📉 BTC spadł do minimum!” / „📈 BTC osiągnął maksimum!” | tak |
| Cena wróciła do zakresu, alert jest jeszcze na liście | zmienia się na „↩️ BTC wrócił powyżej minimum”, np. „Alert o 14:05 przy 349 120 PLN, powrót o 14:40” | nie |
| Cena znowu przeszła przez próg, „wrócił” jest jeszcze na liście | zmienia się na „📉 BTC znowu spadł do minimum!”, z godzinami poprzedniego alertu i powrotu | tak, jeśli od poprzedniego dźwięku minęło co najmniej 30 minut |
| Alert usunięty z listy, a cena nadal poza zakresem | „📉 BTC nadal poniżej minimum” / „📈 BTC nadal powyżej maksimum” (albo „spadł…”, jeśli cena w międzyczasie wracała) | tak |

- **Bez marginesu (od 1.1.5):** zdarzeniem jest każde przejście ceny przez ustaloną liczbę,
  zauważone przy sprawdzeniu ceny w wybranym interwale. Przy minimum 350 000 PLN cena
  350 001 PLN to już powrót, a 350 000 PLN – spadek. Do 1.1.4 „wrócił” i kolejny alert
  czekały na powrót ceny o 0,5% (powyżej 351 750 PLN), więc alert potrafił mówić „spadł”,
  gdy cena była już nad minimum.
- **Cena krążąca wokół progu:** alert z listy zmienia się po cichu między „wrócił” a „znowu
  spadł” przy każdym sprawdzeniu, które to zauważy (na żywo nawet co kilka sekund). Dźwięk
  najwyżej co 30 minut dla danego progu.
- **Nowy alert po usunięciu poprzedniego** – „nadal…” albo po kolejnym przejściu przez próg
  „spadł…” – przychodzi przy pierwszym sprawdzeniu, przy którym od poprzedniego alertu minęło
  co najmniej 30 minut, a od usunięcia co najmniej kwadrans (inaczej na żywo przyszedłby
  sekundę po przesunięciu starego alertu). W praktyce: na żywo i przy sprawdzaniu co 1, 5, 10
  i 30 minut – co 30 minut, a co godzinę i rzadziej – przy każdym sprawdzeniu. Alert usunięty
  mniej niż kwadrans przed sprawdzeniem wraca przy następnym. Odłożony alert przychodzi
  też przy otwarciu aplikacji, ale nie po „Odśwież teraz”, bo cenę widać wtedy na ekranie.
  Pierwszy alert (gdy od poprzedniego minęło 30 minut) przychodzi od razu.
- **Alert na liście pokazuje ostatnie sprawdzenie** (od 1.1.12). Przy każdym sprawdzeniu dostaje
  po cichu aktualną cenę i godzinę sprawdzenia, a w nagłówku jest godzina ostatniego sprawdzenia.
  Godzina alertu przechodzi do treści:
  ```
  BTC Alert • 3 min
  📉 BTC spadł do minimum!
  23:47: 46 221 USD (próg: 48 000 USD)
  Teraz: 44 100 USD (13:07)
  ```
  Tak samo „wrócił…”: „Alert o 23:47 przy 46 221 USD, powrót o 01:15” i „Teraz: …”. Do 1.1.11
  alert z nocy pokazywał rano np. „13 godz.”, jakby aplikacja przez ten czas nic nie robiła.
  Odświeżenie nie ma dźwięku i nie zmienia zasad z tabeli. Na żywo alert dostaje cenę najwyżej
  raz na minutę. Alertu wysłanego w tym samym sprawdzeniu aplikacja nie odświeża, bo HyperOS gra
  dźwięk dopiero po przygotowaniu widoku powiadomienia. Alertu sprzed „Zapisz” od 1.2.5 nie ma
  (do 1.2.4 zostawał bez zmian).
- **Usunięcie** to przesunięcie, „Wyczyść wszystko” albo dotknięcie alertu. Dopóki alert jest
  na liście, kolejnego nie ma. Aplikacja nie wie, czy alert został przeczytany – wie tylko, czy
  jest na liście.
- **Przycisk „Zatrzymaj monitoring”** w alercie wyłącza monitoring, a alert znika.
- **Restart telefonu** (od 1.1.7). Android usuwa przy nim wszystkie powiadomienia. Alert, który
  był wtedy na liście, wraca po uruchomieniu po cichu, z tą samą treścią i godziną. Potem
  sprawdzenie po restarcie działa jak zwykle: jeśli cena w międzyczasie wróciła, alert zmienia
  się na „wrócił”, a nowe przejście przez próg daje nowy alert. Wcześniej alert znikał. Przy
  długim interwale wracał dopiero przy kolejnym sprawdzeniu, nawet po tygodniach, choć nikt go
  nie usunął. Od 1.1.8: gdy powiadomienia są wtedy wyłączone, alert wraca przy pierwszym
  sprawdzeniu po ich włączeniu.
- **Tryb „Nie przeszkadzać”** wycisza także alerty. Żeby alert był słyszalny mimo trybu „Nie
  przeszkadzać”, w ustawieniach Androida trzeba pozwolić kanałowi „Alerty cenowe” go omijać
  (Ustawienia → Powiadomienia → BTC Alert → Alerty cenowe → „Ignoruj tryb Nie przeszkadzać”;
  nazwa zależy od telefonu). Aplikacja nie może tego włączyć sama.
- **HyperOS (Xiaomi, Poco) w nocy** (od 1.1.11). HyperOS gra dźwięk alertu dopiero wtedy, gdy
  przygotuje widok powiadomienia. Jeśli telefon zaśnie zaraz po sprawdzeniu, dźwięk czeka do
  następnego wybudzenia – w nocy 3/4.12.2026 na Poco X6 i Xiaomi Pad 1,5–4 minuty. Dlatego po
  alercie z dźwiękiem przy zgaszonym ekranie aplikacja kończy pracę 5 s później, a telefon przez ten
  czas nie zasypia. Do 1.2 pilnowała tego tylko wspólna blokada uśpienia, którą Android trzyma dla
  budzików wszystkich aplikacji. HyperOS wyłącza ją, gdy czeka wśród nich budzik zamrożonej aplikacji:
  w nocy 19/20.12.2026 dźwięk dwóch alertów na Poco spóźnił się o 65 s i 27 s. Od 1.2.1 aplikacja
  bierze na czas sprawdzenia własną blokadę (uprawnienie `WAKE_LOCK`, nadawane bez pytania).
- **„Zapisz”** zaczyna oba alerty od nowa, bez limitów. Od 1.2.5 najpierw usuwa z listy stare alerty,
  potem zapisuje progi. Jeśli cena jest wtedy poza nowym zakresem, od razu przychodzi nowy alert
  z dźwiękiem. Do 1.2.4 stary alert zostawał na liście, dopóki nie zastąpił go nowy, nawet gdy jego
  progu już nie było (Redmi, noc 20/21.12.2026: alert o minimum sprzed „Zapisz” do 04:02).
- Aplikacja widzi cenę tylko w chwili sprawdzenia. Przy rzadkim sprawdzaniu powrót do zakresu
  i ponowny spadek między dwoma sprawdzeniami są niewidoczne – wtedy to dalej ten sam alert.
- Po otwarciu aplikacji pola min i max służą tylko do podglądu. Kursor i klawiatura
  pojawiają się po kliknięciu w pole i znikają po „Zapisz”, „Gotowe” na klawiaturze albo
  dotknięciu poza polem.
- W polach z kwotą separatory tysięcy pojawiają się same w trakcie pisania, w zapisie danego
  języka (patrz [Zapis liczb](#zapis-liczb)): po polsku `1 000 000` i `96 412,50`, po niemiecku
  `1.000.000` i `96.412,50`, po angielsku `1,000,000` i `96,412.50`. Zapisywana jest sama
  liczba, a wklejona kwota z innymi separatorami (np. `96,412.50`) też zostanie rozpoznana.

## Wygląd

Ustawienie „Wygląd”: Systemowy (jak w telefonie, domyślnie), Jasny albo Ciemny. Na Androidzie
12+ tryb jest ustawiany w systemie dla tej aplikacji, a na starszych aplikacja ustawia go sama.
Dzięki temu okno już przy otwieraniu ma właściwe tło, bez białego błysku.

## Języki

- 12 języków, na liście alfabetycznie według nazwy w danym języku (najpierw alfabet łaciński,
  potem cyrylica, japoński i chiński): Čeština, Deutsch, English, Español, Français, Italiano,
  Polski, Português (Brasil), Türkçe, Українська, 日本語, 中文（简体）.
  Teksty są w `res/values-<język>/strings.xml`, angielski (`res/values`) jest domyślny.
- Tłumaczenia poza polskim i angielskim nie zostały sprawdzone przez osoby, dla których to
  język ojczysty – warto to zrobić przed publikacją.
- Język wybiera się w pierwszym kroku kreatora, a później w ustawieniu „Język” na ekranie
  głównym. „Systemowy” oznacza język telefonu, jeśli aplikacja go ma, a w przeciwnym razie
  angielski. W nawiasie widać język telefonu, np. „Systemowy (Polski)”, także gdy w aplikacji
  wybrany jest inny język.
- Android 13+: wybór działa przez systemowy mechanizm języka aplikacji. Ten sam wybór jest w
  Ustawieniach → Aplikacje → BTC Alert → Język. `Resources.getSystem()` i `Locale.getDefault()`
  pokazują wtedy w aplikacji już jej język, dlatego język i kraj telefonu aplikacja czyta
  z `LocaleManager.getSystemLocales()` (`AppLanguage.systemLocales`).

### Zapis liczb

Separatory są takie, jak w danym języku w Androidzie (dane CLDR), w „Aktualnej cenie”,
powiadomieniach, alertach i polach min i max:

| Język | Zapis |
|---|---|
| Polski, Čeština, Français, Українська | `1 234 567,89` (po francusku węższa spacja) |
| Deutsch, Español, Italiano, Português (Brasil), Türkçe | `1.234.567,89` |
| English, 日本語, 中文（简体） | `1,234,567.89` |

- „Systemowy”: zapis według języka i regionu telefonu.
- Język wybrany z listy dostaje region telefonu, jeśli w ustawieniach telefonu jest ten sam język,
  np. Español w Meksyku: `1,234,567.89` zamiast hiszpańskiego `1.234.567,89`, a Italiano
  w Szwajcarii: `1’234’567.89`. W przeciwnym razie obowiązuje wzorcowy zapis języka, np. English
  na polskim telefonie: `1,234,567.89`.
- JPY zawsze bez części dziesiętnej.
- W polach min i max separator tysięcy wpisany ręcznie jest pomijany, bo aplikacja dokłada go
  sama (po niemiecku i włosku kropka, po angielsku przecinek). Po polsku, czesku, francusku
  i ukraińsku część dziesiętną można oddzielić przecinkiem albo kropką.

## Kreator uprawnień (pierwsze uruchomienie)

Kolejno: język → powitanie → powiadomienia → działanie w tle bez ograniczeń → alarmy
i przypomnienia (tylko gdy system wymaga zgody; od 1.1.8 na Androidzie 13+ zwykle wcale) →
ustawienie producenta telefonu (tylko marki niżej). Jeśli czegoś brakuje, ekran główny pokazuje
ostrzeżenie z przyciskiem „Napraw”.

Od 1.1.8 ostrzeżenie pokazuje też dwie rzeczy, których kreator nie obejmuje, każdą z przyciskiem
„Otwórz ustawienia”:
- **wyłączony kanał „Alerty cenowe”** w ustawieniach Androida (przy włączonych powiadomieniach
  aplikacji) – alerty byłyby wtedy niewidoczne;
- **„Oszczędzanie danych”** bez wyjątku dla BTC Alert – w trybie okresowym bez stałego
  powiadomienia sprawdzenia w tle nie miałyby internetu. Ze stałym powiadomieniem aplikacja liczy
  się jako pierwszoplanowa i internet ma.

**Kopia zapasowa (od 1.1.8): wyłączona.** Ustawienia nie trafiają do kopii Androida ani nie są
przenoszone na nowy telefon (`allowBackup="false"`, `data_extraction_rules.xml`,
`backup_rules.xml`). Przywrócone ustawienia pomijały kreator, więc nie było próśb o uprawnienia.
Przenosiły też stan starych alertów, a monitoring był „włączony” bez alarmów do pierwszego
otwarcia. Progi łatwo wpisać ponownie.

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

Gotowe pliki APK są w wydaniach na stronie
[Releases](https://github.com/szym0ne/btc-alert/releases), np. `BTC-Alert-v1.1.9.apk`. Instalacja:
1. Skopiuj plik na telefon, np. przez kabel USB, Google Drive albo e-mail do siebie.
2. Otwórz go na telefonie i zezwól na instalację z tego źródła („Instaluj nieznane aplikacje”).
3. Przy pierwszym uruchomieniu przejdź przez kreator uprawnień.

Wydania są podpisane kluczem wydań, więc kolejne instalują się jako aktualizacja. Wersja
zbudowana samodzielnie (debug albo release z `-PtestRelease`) ma podpis kluczem testowym Android
SDK (`.android\debug.keystore` w folderze użytkownika) i zainstaluje się jako aktualizacja tylko
wersji zbudowanej na tym samym komputerze. Zamiana na wersję podpisaną innym kluczem wymaga
najpierw odinstalowania poprzedniej, a razem z nią znikają ustawienia.

### Potrzebne narzędzia

- JDK 17, np. Eclipse Temurin 17. Gradle 8.11.1 działa najwyżej z Javą 23.
- Android SDK z platformą `android-35` i build-tools 34.0.0. Ścieżka do SDK jest w pliku
  `local.properties` (`sdk.dir=…`), którego nie ma w repozytorium. Android Studio tworzy go samo.
- Gradle 8.11.1 nie trzeba instalować: `gradlew` pobiera go przy pierwszym uruchomieniu i sprawdza
  sumę kontrolną pobranego pliku (`distributionSha256Sum` w `gradle/wrapper/gradle-wrapper.properties`).

### Android Studio

1. File → Open → wskaż ten folder.
2. JDK wbudowany w nowsze Android Studio (np. wersja 25) nie działa z Gradle 8.11.1, więc wybierz
   JDK 17: Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK.
3. Podłącz telefon z włączonym debugowaniem USB i kliknij ▶ Run.
   Plik APK: Build → Build App Bundle(s) / APK(s) → Build APK(s).

### Wiersz poleceń

```powershell
$env:JAVA_HOME = "<folder z JDK 17>"
.\gradlew.bat assembleDebug
```

APK trafi do `app\build\outputs\apk\debug\app-debug.apk`. Kontrola jakości: `.\gradlew.bat lintDebug`,
testy (pola z kwotą, pobieranie i wybór ceny, waluty i przeliczanie kursami EBC, certyfikaty serwerów, alerty,
wykres, tłumaczenia): `.\gradlew.bat testDebugUnitTest`.

Testy kursów i wykresu korzystają z prawdziwych odpowiedzi serwerów, zapisanych bajt w bajt
w `app\src\test\resources` (`.gitattributes`: `-text`, żeby Git nie zmieniał w nich końców linii).
Testy na prawdziwych serwerach (EBC, Binance, CoinGecko) wymagają internetu, więc uruchamia się je osobno,
przed każdą kompilacją testową (`--rerun`, bo inaczej Gradle może uznać testy za aktualne i nic nie uruchomić).
`CertificatesTest` łączy się z każdym serwerem aplikacji z listą certyfikatów Androida 8, więc wykryje
wystawcę, którego starsze telefony nie znają:

```powershell
$env:BTC_ALERT_LIVE = "1"; .\gradlew.bat testDebugUnitTest --tests pl.btcalert.EcbLiveTest --tests pl.btcalert.ChartLiveTest --tests pl.btcalert.CertificatesTest --rerun
```

### Wersja release

```powershell
.\gradlew.bat assembleRelease -PtestRelease
```

- R8 usuwa nieużywany kod bibliotek i skraca nazwy, a potem znikają nieużywane zasoby
  (`isMinifyEnabled`, `isShrinkResources`). Wersja 1.1.9: **1,38 MB** zamiast 9,89 MB wersji
  debug, wersja 1.2 z wykresem: **1,67 MB** zamiast 10,05 MB. W 1.1.3 kod zmniejszył się z 13 820
  do 2 635 klas (z 24,0 do 2,0 MB).
- `-PtestRelease` podpisuje APK kluczem testowym (debug), żeby dało się go zainstalować
  do testów, także jako aktualizację wersji debug. Bez tej opcji APK nie jest podpisany (tak
  buduje go F-Droid, który podpisuje go sam). Do publikacji potrzebny jest własny klucz wydań.
- APK trafi do `app\build\outputs\apk\release\app-release.apk`. Wersja release nie pozwala
  na debugowanie.
- Reguły R8 są w `app\proguard-rules.pro`. Gdyby w wersji release coś przestało działać,
  trzeba dopisać tam regułę `-keep`.
- Plik `app\build\outputs\mapping\release\mapping.txt` pozwala odczytać nazwy klas i metod
  z błędów zgłoszonych z wersji release. Przy publikowanych wersjach warto go zachować.

## Struktura

| Plik | Rola |
|---|---|
| `MainActivity.kt` | Aktywność: język, kreator albo ekran główny |
| `MainScreen.kt` | Ekran główny: waluta, progi min i max, częstotliwość, wygląd, język |
| `ChartActivity.kt` | Ekran wykresu: aktywność i pobieranie danych w tle ekranu (`ChartModel`) |
| `ChartScreen.kt` | Wygląd wykresu: nagłówek, okresy, linia, progi, dotyk, kalendarz |
| `ChartFormat.kt` | Kwoty i daty na wykresie w języku aplikacji |
| `ChartMath.kt` | Obliczenia wykresu: odczyt odpowiedzi, kursy w czasie, osie, progi |
| `HistorySources.kt` | Historia cen (Binance, CoinGecko) i kursów EBC dla wykresu |
| `OnboardingScreen.kt` | Kreator uprawnień |
| `LanguagePicker.kt` | Lista wyboru języka (kreator i ekran główny) |
| `AmountInput.kt` | Pola z kwotą: separatory tysięcy w trakcie pisania |
| `MonitorController.kt` | Włączanie / wyłączanie / przełączanie trybów |
| `PriceMonitorService.kt` | Usługa trybu na żywo (WebSocket + zapas REST + zmiany sieci) |
| `StatusService.kt` | Usługa trybów okresowych, która tylko trzyma stałe powiadomienie |
| `BinanceLiveFeed.kt` | Połączenie WebSocket i logika ponownego łączenia |
| `AlarmScheduler.kt`, `AlarmReceiver.kt` | Alarmy: okresowe sprawdzenia, strażnik, odświeżenie |
| `Currencies.kt` | Lista 14 walut: kolejność, para na Binance, zapas EBC, waluta kraju |
| `PriceSources.kt` | Zapytania REST (Binance, CoinGecko), źródła ceny |
| `FxRates.kt` | Kursy EBC, przeliczanie USD → PLN i inne waluty, przeniesienie kursów starszej wersji |
| `PriceProcessor.kt` | Przeliczenie, zapis stanu, sprawdzanie progów alertów |
| `AlertLogic.kt` | Decyzje o alertach: kolejny po usunięciu, „wrócił”, „znowu…”, dźwięk, stan w tytule i w karcie ceny |
| `PriceState.kt` | Stan pokazywany na ekranie i w powiadomieniu |
| `Notifications.kt` | Kanały, stałe powiadomienie i alerty |
| `PermissionHelper.kt` | Uprawnienia, rozpoznawanie marki telefonu i otwieranie ustawień |
| `AppLanguage.kt` | Wybór języka aplikacji, język i kraj ustawione w telefonie |
| `Theme.kt` | Tryb jasny / ciemny i kolory |
| `Prefs.kt` | Zapis ustawień |
| `BootReceiver.kt` | Wznowienie po restarcie telefonu / aktualizacji aplikacji |
| `Http.kt`, `Format.kt`, `CheckInterval.kt` | Klient HTTP, formatowanie liczb i dat, lista interwałów |
| `res/raw/ecb_root_*.pem`, `res/xml/network_security_config.xml` | Certyfikaty wystawcy strony EBC dla Androida 8–14 |

## Dokumentacja zewnętrzna

- [Binance – WebSocket Streams](https://developers.binance.com/docs/binance-spot-api-docs/web-socket-streams)
- [EBC – kursy referencyjne i pliki z nimi](https://www.ecb.europa.eu/stats/policy_and_exchange_rates/euro_reference_exchange_rates/html/index.en.html)
- [EBC – zasady korzystania z danych](https://www.ecb.europa.eu/services/using-our-site/disclaimer/html/index.en.html)
- [CoinGecko – API](https://www.coingecko.com/en/api) i [warunki](https://www.coingecko.com/en/api_terms)

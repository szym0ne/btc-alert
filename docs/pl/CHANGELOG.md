# Historia wersji

## 1.2.11 – 23.12.2026

`versionName` 1.2.11, `versionCode` 28. Wydanie na GitHubie (tag `v1.2.11`). Zawiera też zmiany z wersji testowej 1.2.10,
która nie była wydana osobno: dni z kalendarza zostają przez godzinę, a do tego poprawki wpisywania dat w kalendarzu oraz
kursów i harmonogramu po cofnięciu daty w telefonie. Bez nowego testu nocnego: sprawdzanie ceny w tle, przeliczanie
i alerty mają ten sam kod co w 1.2.6, która przeszła noc 21/22.12 bez błędów.

W samej 1.2.11 zmienia się tylko wygląd przycisku „Zakres…” na wykresie, za zgodą użytkownika z 23.12. Cała reszta jest
taka sama jak w 1.2.10, sprawdzonej tego dnia na telefonie.

- **„Zakres…” na szarym tle, z ikoną kalendarza.** Osoba, która szukała na wykresie wyboru dat, nie zauważyła przycisku,
  bo był to sam pomarańczowy napis w rogu ekranu. Teraz ma tło w kolorze karty ceny z ekranu głównego i małą ikonę
  kalendarza przed napisem. Miejsce i działanie bez zmian.
  - Wybrane daty mają takie samo tło, już bez ikony.
  - Tak samo na pełnym ekranie. Marginesy przycisku są tam węższe, więc daty zajmują tyle samo miejsca co dotąd i na
    Poco nadal mieszczą się obok nich wszystkie okresy. Ikona przy „Zakres…” zajmuje 24 dp więcej: na węższych
    telefonach, np. na Redmi 7, strzałka zasłania więcej okresów, ale tak jak dotąd wystarcza jedno dotknięcie strzałki.
- **Długie daty przy dużej czcionce.** Gdy nie mieszczą się obok „BTC/PLN”, przycisk stoi pod tytułem, tak jak przyciski
  na karcie ceny. Do 1.2.10 daty łamały się wtedy w środku liczby, np. na bardzo wąskim ekranie „23.11.2017–28.10.202”
  i „6” w następnym wierszu, a z największą czcionką łamał się nawet sam napis „Zakres…”. Teraz wiersz może się skończyć
  tylko po kresce między datami.

## 1.2.10 – wersja testowa, 22.12.2026

`versionName` 1.2.10, `versionCode` 27. Trzy zmiany za zgodą użytkownika z 22.12 i jedna poprawka, która wyszła przy
testach pierwszej z nich. Sprawdzanie ceny w tle, przeliczanie i alerty działają tak samo jak w 1.2.9; w kursach
i harmonogramie zmienia się tylko to, co się dzieje po cofnięciu daty w telefonie.

- **Dni wybrane z kalendarza zostają przez godzinę od wyjścia z wykresu** (uwaga użytkownika z 22.12). Do 1.2.9 po
  powrocie na wykres było znowu „Zakres…”, jakby nic nie było wybrane. Teraz wykres otwiera się od razu na tych dniach,
  z datami u góry, a dotknięcie dat otwiera kalendarz z nimi, więc można je zmienić.
  - Po wybraniu okresu z przycisku, np. „24 h”, kalendarz nadal ma te dni: wystarczy „Zakres…” i „OK”.
  - Po godzinie wykres otwiera się jak dotąd, na ostatnio wybranym przycisku. Nie na stałe, bo przy dniach z przeszłości
    duża cena nad wykresem to cena z ostatniego z nich, a nie bieżąca.
  - Zostają także wtedy, gdy system w tym czasie zamknie aplikację. W walucie, która nie ma cen z tych dni (ARS przed
    21.06.2023), wykres otwiera się na przycisku.
- **Zmiana obu dat przez wpisanie.** Gdy nowe „Od” było późniejsze niż stare „Do”, błąd „Nieprawidłowy zakres dat” zostawał
  przy „Od” także po poprawieniu „Do”, a „OK” było nieaktywne, choć obie daty były dobre. Biblioteka kalendarza sprawdza
  kolejność tylko w polu, w którym się pisze. Teraz sprawdza ją aplikacja, dla obu dat naraz, a komunikat stoi nad polami.
  Można też wpisać „Od” równe „Do”, czyli jeden dzień.
- **Kurs EBC po cofnięciu daty w telefonie.** Kurs pobrany przy dacie ustawionej przez pomyłkę do przodu zatrzymywał
  wszystkie pytania do EBC aż do tamtego dnia (tak samo było z NBP w 1.1.14). Teraz pobranie i próba „z przyszłości” się
  nie liczą, także dla kursów na wykresie.
- **Harmonogram po cofnięciu daty.** Gdy po cofnięciu daty przepadł też budzik następnego sprawdzenia (np. po „Wymuś
  zatrzymanie”), otwarcie aplikacji sprawdzało cenę raz, ale nie planowało kolejnych sprawdzeń, bo następne wydawało się
  zaplanowane. Teraz sprawdzenie dalsze niż interwał (z zapasem 2 minut) liczy się jak zgubione i jest planowane od nowa.

## 1.2.9 – 22.12.2026

`versionName` 1.2.9, `versionCode` 26. Wydanie na GitHubie (tag `v1.2.9`). Zawiera wszystko z wersji testowych 1.2–1.2.8,
które nie były wydane osobno: wykres ceny, kursy EBC zamiast NBP i poprawki. Alerty sprawdzone przez trzy noce na
4 urządzeniach: 19/20 (1.2), 20/21 (1.2.4) i 21/22.12 (1.2.6).

W samej 1.2.9 zmienia się to, kiedy wykres pobiera się od nowa, za zgodą użytkownika z 22.12. Sprawdzanie ceny w tle,
przeliczanie, kursy EBC i alerty mają ten sam kod co w 1.2.6, która przeszła noc 21/22.12 bez błędów.

- **Wykres pobiera się od nowa po 5 minutach zamiast po minucie.** Minuta pochodziła z czasu, gdy tylko ona pilnowała,
  żeby wykres nie był stary. Od 1.2.7 pilnuje tego cena na karcie: gdy jest nowsza, wykres i tak pobiera się od nowa.
  Po minucie aplikacja pobierała więc cały wykres (24 h to ok. 16 KB, „5 lat” 42 KB), choć na karcie nic się nie
  zmieniło (pytanie użytkownika z 22.12). Jedna świeca na wykresie 24 h trwa 5 minut, więc żadnej nie brakuje.
  - Po „Odśwież teraz”, po zwykłym sprawdzeniu ceny i w trybie „Na żywo” wykres przy otwarciu nadal pobiera się od nowa.
  - Powrót do okresu oglądanego wcześniej, np. 24 h → 7 dni → 24 h, niczego nie pobiera, chyba że inny okres pokazał
    już cenę nowszą o ponad minutę. Inaczej cena nad wykresem cofałaby się nawet o kilka minut.
  - Bez internetu każdy okres ma nadal swój ostatni wykres do 24 godzin, przygaszony.
  - Wykres z CoinGecko (gdy Binance nie działa) nadal pobiera się od nowa po minucie.
- **„Brak internetu” także wtedy, gdy brakuje tylko kursów EBC.** Gdy ceny były jeszcze w pamięci, a kursy trzeba było
  pobrać (np. zaraz po 16:00), wykres bez internetu pisał „Brak kursu EBC…”.
- **Cofnięty zegar telefonu.** Wykres pobrany przed cofnięciem zegara był uznawany za aktualny, dopóki zegar nie
  doszedł do tej samej godziny. Teraz pobiera się od nowa.
- **README:** za udostępnianie danych z CoinGecko w aplikacji odpowiada jej autor, nie CoinGecko. Takiego zdania
  wymagają warunki CoinGecko (decyzja użytkownika z 22.12). Nowe zrzuty ekranu w jasnym wyglądzie, także z wykresem.

## 1.2.8 – wersja testowa, 22.12.2026

`versionName` 1.2.8, `versionCode` 25. Dwie zmiany na ekranie wykresu, za zgodą użytkownika z 22.12. Poza nimi to samo
co 1.2.7, która była tylko na Pixelu; na pozostałych urządzeniach 1.2.8 zastępuje 1.2.6.

- **Palec działa też na starym wykresie bez internetu.** Do 1.2.7 przygaszony wykres nie reagował na dotyk, bo zwykle
  widać go tylko przez chwilę, podczas ładowania. Od 1.2.7 bez internetu może zostać do 24 godzin, a nie dało się na nim
  sprawdzić żadnej ceny (zgłoszenie użytkownika z 22.12). Teraz dotknięcie i przytrzymanie działają jak zwykle. Dymek
  i cena w nagłówku są wtedy w pełnym kolorze, a wykres zostaje przygaszony, żeby było widać, że jest stary.
  - Tak samo przy każdym innym błędzie, po którym zostaje ostatni wykres (np. nie odpowiada Binance albo jest limit
    zapytań), także na pełnym ekranie.
  - Podczas ładowania, także po „Spróbuj ponownie”, wykres nadal nie reaguje, bo za chwilę się zmieni.
- **Czytelna godzina pod starym wykresem.** Ostatni wiersz, ze źródłem i godziną ostatniej ceny, był przygaszony razem
  z wykresem, a to on mówi, jak stary jest wykres. Teraz jest w pełnym kolorze. Najniższa i najwyższa cena zostają
  przygaszone jak wykres. Na pełnym ekranie godzina była czytelna już w 1.2.7.

## 1.2.7 – wersja testowa, 22.12.2026

`versionName` 1.2.7, `versionCode` 24. Trzy zmiany na ekranach, za zgodą użytkownika z 22.12: dwie w wykresie i jedna
przy „Odśwież teraz”. Sprawdzanie ceny w tle, przeliczanie, kursy EBC i alerty mają ten sam kod co w 1.2.6, która
przeszła noc 21/22.12 bez błędów.

- **Wykres nie jest starszy niż cena na karcie.** Wykres trzyma pobrane ceny w pamięci przez minutę, żeby przełączanie
  okresów i powroty nie pobierały za każdym razem tego samego. Dlatego po „Odśwież teraz”, wykresie, powrocie
  i drugim „Odśwież teraz” w ciągu minuty wykres pokazywał poprzednią cenę, choć na karcie była już nowa (zgłoszenie
  użytkownika z 22.12). Teraz przy otwarciu wykresu i po powrocie na jego ekran wykres pobiera ceny od nowa także
  wtedy, gdy cena na karcie jest nowsza niż on. To ok. 16 KB dla 24 h; w tle wykres nadal niczego nie pobiera.
  - Liczy się cena na karcie z chwili otwarcia. W trybie „Na żywo”, gdzie karta ma nową cenę co sekundę, okres
    pobrany po otwarciu wykresu nadal jest w pamięci przez minutę, więc przełączanie okresów nie pobiera go drugi raz.
  - Gdy nowszych cen nie da się pobrać (np. brak internetu), zostaje ostatni wykres z komunikatem (następny punkt).
  - Bez zmian zostają dni w całości z przeszłości (pobierane raz) i wykres z CoinGecko, gdy Binance nie odpowiada:
    pełna minuta w pamięci, bo CoinGecko pozwala na kilka zapytań na minutę, a mogą ich potrzebować alerty.
  - Cena na wykresie może być odrobinę nowsza niż na karcie, bo pobiera się chwilę później. W EUR, JPY, MXN, BRL
    i TRY różni się też o ułamek procenta, bo karta bierze cenę prosto z pary na Binance.
- **Bez internetu ostatni wykres zostaje do 24 godzin** (pytanie użytkownika z 22.12, czy minuta wystarcza). Do 1.2.6
  wykres otwarty ponownie po ponad minucie bez internetu był pusty: sam napis „Brak internetu – nie udało się pobrać
  wykresu”, choć karta ceny pokazuje wtedy dalej ostatnią cenę. Teraz, gdy nowego wykresu nie da się pobrać, wraca
  ostatni w tej walucie i z tego okresu: przygaszony, z komunikatem i „Spróbuj ponownie” nad nim.
  - Tak samo, gdy nie odpowiada Binance albo EBC i przy limicie zapytań. Przy działającym internecie nic się nie zmienia.
  - Pod wykresem stoi jak dotąd godzina ostatniej ceny, a gdy jest z innego dnia, także data. Na pełnym ekranie, gdzie
    opisu pod wykresem nie ma, źródło i godzina są pod komunikatem. Przy powiększonej czcionce, gdy nie mieszczą się
    obok przycisku, miejsce zostaje dla wykresu.
  - Najwyżej doba od pobrania, bo dłużej nie wolno trzymać cen z CoinGecko, a na wykresie 24 h nie byłoby już nic
    z ostatniej doby. Dni w całości z przeszłości się nie starzeją.
  - Wykresy są tylko w pamięci aplikacji (20 ostatnich). Gdy system ją zamknie albo dany okres nie był jeszcze otwarty,
    zostaje sam komunikat.
- **„Odśwież teraz” odświeża też cenę w walucie wybranej na karcie, ale niezapisanej.** Przycisk pytał tylko o zapisaną
  walutę i BTC/USDT, więc cena w EUR, JPY, MXN, BRL, TRY i ARS, które mają własne pary na Binance, zostawała ze starą
  godziną (tak było od 1.0; po 15 minutach wszystkie poza ARS przeliczały się z USD). Teraz jedno zapytanie obejmuje
  obie waluty. Alerty jak dotąd liczą się w zapisanej walucie, a następne sprawdzenie od tej chwili. Gdy to się nie uda,
  idzie zwykłe sprawdzenie, które pokazuje błąd i planuje następną próbę.

## 1.2.6 – wersja testowa, 21.12.2026

`versionName` 1.2.6, `versionCode` 23. Zmiana w pobieraniu kursów, za zgodą użytkownika z 21.12, testowana
od razu w nocy 21/22.12 zamiast 1.2.5 (razem z jej zmianami). Wzór przeliczania, sprawdzanie ceny, alerty i wygląd
wykresu są takie same jak w 1.2.5.

- **Kurs EBC raz na dzień roboczy, kilka minut po publikacji.** 21.12 EBC zmienił plik z kursami o 15:56,
  a aplikacja o 16:15 nadal pokazywała kurs z piątku 18.12 (zgłoszenie użytkownika). Pytała EBC raz na godzinę,
  więc nowy kurs przychodził dopiero przy pierwszym sprawdzeniu godzinę po poprzednim pytaniu, czyli do ok. 17:00,
  a pozostałe pytania (ok. 24 dziennie) nic nowego nie przynosiły. Teraz, według zasady uzgodnionej
  z użytkownikiem 21.12:
  1. pierwsze sprawdzenie ceny po 16:00 czasu we Frankfurcie w dzień roboczy pyta EBC (także przy otwarciu
     aplikacji); gdy telefon był wtedy wyłączony albo bez internetu – pierwsze sprawdzenie później, także
     następnego ranka,
  2. gdy EBC odpowie, ale bez kursu z tego dnia (spóźnienie albo święto TARGET, np. 25.12): do 17:00 co 5 minut,
     potem co godzinę, do północy – a nie przez cały weekend po święcie w piątek,
  3. gdy EBC nie odpowiada wcale: co 5 minut, także po północy, aż odpowie,
  4. poza tym nic do 16:00 następnego dnia roboczego – zwykle jedno pytanie dziennie zamiast ok. 24.

  Start o 16:00 bez zapasu, bo spóźniona publikacja to tylko kilka pytań więcej. W trybie „Na żywo” aplikacja
  sprawdza to co 15 minut, jak dotąd. Liczy się czas we Frankfurcie (latem CEST), także na telefonie w innej
  strefie czasowej.
- **Wykres: ta sama zasada dla pliku z historią kursów** (zgoda użytkownika z 21.12 wieczorem). Wykres w walutach
  innych niż USD i ARS pobiera przy otwarciu plik EBC z kursami z poprzednich dni i trzymał go w pamięci godzinę.
  Wykres otwarty przed 16:00 i znowu po 16:00 liczył więc jeszcze do godziny po starym kursie, choć karta ceny
  miała już nowy. Teraz plik jest ważny według tych samych punktów co kursy alertów: po 16:00 wykres pobiera go
  od nowa, a potem nie pobiera do następnej publikacji (mniej danych przy częstym otwieraniu długich okresów).
  Po cofnięciu zegara telefonu pobiera go od nowa, jak dotąd. W tle wykres nadal niczego nie pobiera.

## 1.2.5 – wersja testowa, 21.12.2026

`versionName` 1.2.5, `versionCode` 22. Dwie zmiany po nocnym teście 1.2.4 (20/21.12) i próbach na urządzeniach,
obie za zgodą użytkownika z 21.12. Sprawdzanie ceny, przeliczanie i zasady alertów są takie same jak w 1.2.4.

- **„Zapisz” usuwa stare alerty z listy.** Do tej pory alert sprzed zapisu zostawał na liście bez zmian, dopóki
  nie zastąpił go nowy, nawet gdy jego progu już nie było: na Redmi w nocy 20/21.12 alert o minimum z wieczornego
  ustawiania progów wisiał do 04:02. Teraz „Zapisz zmiany” i „Zapisz i uruchom monitoring” najpierw usuwają
  z listy oba alerty, potem zapisują progi i zaczynają alerty od nowa, więc cena za nowym progiem daje od razu
  nowy alert z dźwiękiem. Usunięcie i zapis są pod tą samą blokadą co sprawdzenie ceny: sprawdzenie w tej samej
  chwili nie wstawi alertu dla starych progów ani nie straci nowego. „Zatrzymaj monitoring” w alercie działa jak
  dotąd.
- **Dymek przy kresce pokazuje, dokąd doszła cena.** Na świecy z kreską przy progu dymek pod palcem ma pod ceną
  także „max świecy: …” albo „min świecy: …”, czyli koniec kreski; przy obu kreskach najpierw max. Cena
  w nagłówku i pierwsza w dymku to nadal cena na końcu świecy, jak na linii. W 12 językach.

## 1.2.4 – wersja testowa, 20.12.2026

`versionName` 1.2.4, `versionCode` 21. Zmienił się tylko wygląd wykresu. Sprawdzanie ceny, alerty, powiadomienia
i przeliczanie są takie same jak w 1.2.2. 1.2.3 nie była testowana osobno: jej kreski przy progach są w 1.2.4.

- **Etykiety progów nie zasłaniają linii ceny.** Na telefonie w pionie, zwłaszcza przy BTC/ARS, „max …” i „min …”
  przy lewej krawędzi często stały na linii ceny (zgłoszenie użytkownika z 20.12). Teraz etykieta, która by tam
  coś zasłoniła – linię ceny, pojedynczy punkt albo kreskę przy progu, z odstępem 2 dp – przesuwa się wzdłuż
  swojej linii tam, gdzie zasłania najmniej (przy remisie: najbardziej w lewo). Na drugą stronę swojej linii
  przechodzi tylko wtedy, gdy tam zasłania mniej i nie sięga drugiego progu. Etykieta, która nic nie zasłania,
  stoi tam gdzie dotąd, a obie nigdy na sobie. Tak samo etykiety ze strzałką przy krawędzi. Na cenach z 20.12
  (24 okresy i zakresy dni w USD i ARS, 59 par progów) na telefonie w pionie etykiety zasłaniały coś na 49%
  wykresów, teraz na 10%, a co najmniej 10 dp linii na 37%, teraz na 3%. Na Padzie w pełnym ekranie 12% → 0%.
  Nigdzie nie jest gorzej.

## 1.2.3 – wersja testowa, 20.12.2026

`versionName` 1.2.3, `versionCode` 20. Zmienił się tylko wygląd wykresu. Sprawdzanie ceny, alerty, powiadomienia
i przeliczanie są takie same jak w 1.2.2.

- **Kreski przy progach.** Na Padzie przy okresie „Wszystko” linia nie schodziła poniżej min 45 000, choć przy
  „5 lat” schodziła, a BTC był w grudniu dwa razy poniżej 45 000 (5.12 nawet 40 833 USD). To nie był błąd ceny:
  punkt linii to cena na końcu świecy, a przy „Wszystko” świeca obejmuje tydzień, więc spadek z kilku dni
  znika w jej środku. Teraz w takim miejscu od linii do najniższej ceny świecy biegnie jaśniejsza kreska
  (przy maksimum do najwyższej). Kreska jest tylko tam, gdzie linia sama tego nie pokazuje. W jednym miejscu
  stoi najwyżej jedna, najgłębsza: następna dopiero o 2% szerokości wykresu dalej, a tak blisko miejsca, gdzie
  linia przecina próg, żadna. Dlatego przy cenie krążącej wokół progu, np. na „7 dni”, wykres wygląda jak
  w 1.2.2. Na prawdziwych cenach z 20.12 przy 48 progach wokół ceny i 17 długościach okresu wychodzi średnio
  mniej niż jedna kreska na próg, najwyżej 4. Kreski są tylko razem z liniami progów, czyli w zapisanej walucie
  i przy włączonym monitorowaniu.
- **Oś robi miejsce na kreskę, ale z umiarem.** Rozszerza się najwyżej o ćwierć rozpiętości linii, a dłuższa
  kreska kończy się na krawędzi. Inaczej jedna pomyłkowa transakcja (BTC/ARS po 299 299 299 z 7.07.2025, dwa
  razy drożej niż wtedy) spłaszczyłaby całą linię.

## 1.2.2 – wersja testowa, 20.12.2026

`versionName` 1.2.2, `versionCode` 19. Poprawki wyglądu po pierwszych próbach 1.2.1 na telefonach. Sprawdzanie
ceny, alerty, powiadomienia i przeliczanie są takie same jak w 1.2.1.

- **„Zakres…” także w pełnym ekranie wykresu.** Do tej pory, żeby wybrać dni, trzeba było z niego wyjść. Teraz
  ten sam przycisk stoi w górnym wierszu przed „24 h”, kalendarz otwiera się nad wykresem, a po wyborze
  w miejscu „Zakres…” są daty, które można od razu zmienić. Żeby się zmieścił, zmiana ceny w pełnym ekranie
  nie ma słów „w okresie”. Przy zwykłej czcionce na Poco, Pixelu i Padzie wszystkie okresy mieszczą się obok
  dat z jednego roku. Na Redmi, a przy datach z dwóch różnych lat także na Poco i Pixelu, ostatnie okresy
  odsłania strzałka, jak w 1.2.1.
- **Poprawka: kalendarz na telefonie trzymanym poziomo (Android 15 i nowszy).** Okno kalendarza było wyższe niż
  miejsce między paskami systemowymi, więc „Anuluj” i „OK” wypadały poza jego dolną krawędź i wybranych dni nie
  dało się potwierdzić. Tak było od 1.2, także bez pełnego ekranu; wykryła to dopiero symulacja z kodem
  Androida 15. Teraz okno mieści się między paskami (`heightBetweenBars`).
- **Więcej tygodni w niskim kalendarzu.** Na telefonie trzymanym poziomo nie ma napisu „Wybierz daty”, więc mieści
  się o tydzień więcej: według symulacji 3 tygodnie na Poco i 2 na Redmi.
- **Kurs na karcie ceny w całości w jednym wierszu.** Napis za długi na jeden wiersz łamał się w środku kursu:
  na Poco w drugim wierszu stało samo „PLN”. Teraz do drugiego wiersza przechodzi całe „1 USD = 4,1464 PLN”,
  w 12 językach.

## 1.2.1 – wersja testowa, 20.12.2026

`versionName` 1.2.1, `versionCode` 18. Poprawki do wersji testowej 1.2 po nocnym teście 19/20.12.2026 na
4 urządzeniach. Nowych ustawień nie ma, a progi i wzór przeliczania się nie zmieniły.

- **Kursy EBC także na Androidzie 8–14.** Certyfikat strony EBC wystawia „Sectigo Public Server
  Authentication Root E46”, którego Android zna dopiero od wersji 15. Starszy telefon nie łączył się w 1.2
  z EBC (Redmi 7, Android 14): po aktualizacji zostawał mu ostatni kurs NBP, a wykres w PLN pokazywał „Brak
  kursu EBC”. Aplikacja ma teraz certyfikaty tego wystawcy (E46 i R46) w `res/raw` i ufa im tylko dla
  `ecb.europa.eu` (`network_security_config.xml`). Połączenia z Binance i CoinGecko są bez zmian.
- **HyperOS: alert gra od razu.** W nocy na Poco dźwięk dwóch z trzech alertów spóźnił się o 65 s i 27 s.
  Android ma jedną wspólną blokadę uśpienia dla budzików wszystkich aplikacji, a HyperOS wyłącza ją, gdy
  czeka wśród nich budzik zamrożonej aplikacji. Telefon zasypiał wtedy zaraz po sprawdzeniu, mimo poprawki
  z 1.1.11. Teraz aplikacja bierze własną blokadę na czas sprawdzenia i 5 s po alercie z dźwiękiem,
  najwyżej na minutę (`AlarmReceiver.keepAwake`). Nowe uprawnienie `WAKE_LOCK` Android nadaje bez pytania.
- **Napis o kursie zgodny z prawdą.** „wyliczone z kursów EBC (…)”, bo EBC podaje tylko kursy za 1 EUR,
  a USD/PLN liczy aplikacja. Dopóki po aktualizacji z 1.1.14 aplikacja używa zapisanych kursów NBP, jest
  „przeliczone po kursie NBP (…)”; w 1.2 też był tam napis „EBC”.
- **Data przy każdym kursie.** Waluta, której EBC przestanie podawać, zachowuje swój ostatni kurs razem
  z jego datą, a po tygodniu dostaje czerwony napis. W 1.2 stary kurs dostawał nową datę.
- **Kalendarz „Zakres…” na wykresie:**
  - nagłówek „Od – Do” w jednym wierszu i równe pola do wpisania dat, w 12 językach;
  - zamiast „Data jest niedozwolona” są konkretne dni, np. „Możliwe daty: 17.08.2017 – 20.12.2026”;
  - po wpisaniu dat wykres pokazuje dokładnie te dni, które widać w polach. W 1.2 kalendarz potrafił
    zgubić datę „Do” po poprawieniu „Od”, a przy błędnej dacie w jednym z pól „OK” rysował inne dni.
    Przy wpisywaniu potrzebne są teraz obie daty; jeden dzień to dwa razy ta sama data albo jedno
    dotknięcie w kalendarzu.
- **Wszystkie okresy wykresu widoczne od razu.** W 1.2 „5 lat” i „Wszystko” trzeba było odsłonić,
  przesuwając rząd przycisków, ale nic tego nie pokazywało: na Poco rząd kończył się równo na „1 rok”.
  Teraz przyciski, które się nie mieszczą, są w następnym rzędzie. W pełnym ekranie został jeden
  przesuwany rząd, żeby nie zmniejszać wykresu. Gdy coś jest w nim schowane, pokazuje to strzałka,
  a jej dotknięcie przesuwa rząd.
- **Wykres z CoinGecko, gdy Binance nie odpowiada:** kalendarz pozwala wybrać tylko ostatni rok, bo starszych
  cen CoinGecko za darmo nie daje. „5 lat” i „Wszystko” mówią „Binance niedostępny – CoinGecko ma ceny tylko
  z ostatniego roku” zamiast ogólnego „Nie udało się pobrać wykresu”.
- README: skąd są ceny i kursy, krótkie warunki danych, działanie w krajach, w których Binance blokuje główny
  adres (np. w USA).

## 1.2 – wersja testowa, 19.12.2026

`versionName` 1.2, `versionCode` 17. Instaluje się na 1.1.14 bez czyszczenia danych. Decyzje, powody
i pomiary: [spec-wykres.md](spec-wykres.md). W nocnym teście 19/20.12.2026 na 4 urządzeniach progi, ceny
i alerty się zgadzały; znalezione błędy poprawia 1.2.1.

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

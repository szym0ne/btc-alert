# Do zrobienia przy następnej kompilacji

W 1.1.11 (następna kompilacja; po 1.1.9 jedyne wydanie na GitHubie – decyzja z 4.12.2026):
- w karcie ceny zamiast „Aktualna cena”: „📉 BTC poniżej minimum” / „📈 BTC powyżej maksimum”, gdy
  monitoring działa, a cena jest na progu albo za nim (zapisane progi, jak w stałym powiadomieniu);
  ten sam styl, reszta okna bez zmian;
- do decyzji użytkownika: dźwięk alertu na HyperOS; siatka 5 min do omówienia osobno;
- do decyzji użytkownika: ciche „Nie udało się sprawdzić ceny” aktualizować po cichu przy każdej
  kolejnej nieudanej próbie (tylko gdy nadal jest na liście), bo „następna próba” się starzeje
  (test w trybie samolotowym 4.12.2026);
- sprawdzić dopisek o błędzie w alercie: alert na liście, potem tryb samolotowy;
- przy wydaniu: data w nagłówku 1.1.11 w `CHANGELOG.md` i napis z karty w `changelogs/13.txt`
  (fastlane, en-US i pl-PL).

W 1.1.10 (w testach):
- otwarcie aplikacji (`ACTION_OPEN_CHECK`) sprawdza cenę, może wysłać „nadal…” i nie przesuwa
  harmonogramu – wariant C, decyzja użytkownika z 3.12.2026. Wyjątek (też jego decyzja): do
  zaplanowanego zostało mniej niż 5 minut, a interwał jest dłuższy niż 5 minut – otwarcie je
  zastępuje (`MonitorController.openReplacesScheduled`).

- nieudane sprawdzenia: okno główne, stałe powiadomienie, bez niego dopisek w alercie i ciche
  powiadomienie po 3 próbach i 10 minutach (`CheckFailures`); zdanie o krótkich spadkach.

Po zbudowaniu sprawdzić na urządzeniu **bez stałego powiadomienia**: po otwarciu aplikacji godzina
alarmu się nie zmienia (`dumpsys alarm`), a „nadal…” przychodzi przy otwarciu. W trybie samolotowym: błąd w oknie, dopisek w alercie, po
ok. 10 minutach ciche powiadomienie, a po powrocie sieci wszystko znika.

Sprawdzone w 1.1.9 30.11.2026 przez adb (Pixel 6a z GrapheneOS, Redmi 7 z LineageOS
i Xiaomi Pad):
- po odblokowaniu „Sprawdzenie” w stałym powiadomieniu pokazuje bieżącą godzinę;
- w `dumpsys activity broadcasts` aplikacja jest na liście DELIVERED sygnału USER_PRESENT;
- Xiaomi Pad bez zmian: nadal działa.

Pixel 6a potwierdzony 30.11.2026 (release-test 1.1.9, „Co godzinę + 🔓”):
- od instalacji o 20:20 było 7 odblokowań. Każdy sygnał USER_PRESENT od SystemUI (uid 10139)
  trafił do aplikacji (DELIVERED);
- po każdym odblokowaniu stałe powiadomienie zostało wysłane 3 razy: przed pobraniem ceny,
  z nową ceną i ponownie 2 s później;
- po odblokowaniu o 20:51 powiadomienie pokazało „Sprawdzenie 20:51 · następne 21:51”;
- samo włączenie ekranu, bez odblokowania, niczego nie wysyła.

Redmi 7 potwierdzony 30.11.2026 (LineageOS 21, Android 14, release-test 1.1.9,
„Co 2 godziny + 🔓”):
- z blokadą ekranu (do 20:25) samo włączenie ekranu było pomijane. Cenę sprawdzało dopiero
  odblokowanie: sygnał USER_PRESENT od SystemUI (uid 10170) trafił do aplikacji (DELIVERED);
- bez blokady (od 20:26) każde włączenie ekranu daje SCREEN_ON i USER_PRESENT i oba trafiają
  do aplikacji. Cena jest jednak sprawdzana raz (limit 1 min), a powiadomienie jest wysyłane
  3 razy, jak na Pixelu;
- po włączeniu ekranu o 20:56 powiadomienie pokazało „Sprawdzenie 20:56 · następne 22:56”.

Xiaomi Pad potwierdzony 30.11.2026 (HyperOS 3, Android 16, release-test 1.1.9,
„Co 3 dni + 🔓”):
- USER_PRESENT wysyła tu SystemUI jako system (uid 1000) i sygnał trafia do aplikacji
  (DELIVERED), jak przed 1.1.9;
- samo włączenie ekranu bez odblokowania (20:25:15, 20:27:08 i 21:00:17) niczego nie uruchamia;
- po odblokowaniu o 20:56 powiadomienie pokazało „Sprawdzenie 20:56 · następne 3.12, 20:56”;
- HyperOS nie zwinął powiadomienia: FoldLogger pokazuje isFold=false po każdym odblokowaniu.

Wszystkie trzy urządzenia działają poprawnie. Użytkownik potwierdził wersję 30.11.2026:
tag `v1.1.9` (commit b4f505d) i kopia w `releases/`.

## Zmiany w 1.1.9 (30.11.2026, w testach)

- **Telefony bez blokady ekranu** (ustawienie „Brak”): włączenie ekranu liczy się jak
  odblokowanie (`StatusService.isUnlock`: `SCREEN_ON` przy `!isKeyguardLocked`), bo Android
  może tam nie wysyłać USER_PRESENT przy każdym włączeniu ekranu. Przy blokadzie ekranu, także
  samym przesunięciu, czekamy na USER_PRESENT. Pomysł z rozmowy o Redmi 7 z LineageOS:
  użytkownik nie chce ryzyka, że na innym telefonie nie zadziała.
- **Poprawka: odblokowanie na czystym Androidzie (Pixel 6a, GrapheneOS, Android 17).**
  „Sprawdzaj też po odblokowaniu” nie działało, a ponowne wysłanie powiadomień po odblokowaniu
  (poprawka HyperOS z 1.1.5 i alerty z 1.1.8) też się nie odbywało.
  - Przyczyna: `ACTION_USER_PRESENT` wysyła tam SystemUI (`com.android.systemui`, uid 10139),
    a nie system (uid 1000). Odbiornik `RECEIVER_NOT_EXPORTED` dostaje tylko sygnały od systemu
    i własnej aplikacji.
  - Dowód z `dumpsys activity broadcasts`: odbiornik był zarejestrowany, ale nie było go na
    liście odbiorców USER_PRESENT. W logach o 17:41, 17:46 i 18:03 żadnego powiadomienia
    z aplikacji po odblokowaniu.
  - Na HyperOS (Xiaomi Pad) działało, bo SystemUI ma tam `sharedUser=android.uid.system/1000`.
    BTC Alert był na liście DELIVERED, co sprawdzono przez adb 30.11.2026.
  - Poprawka: `RECEIVER_EXPORTED` (wspólna funkcja `StatusService.registerUnlockReceiver`).
    USER_PRESENT to sygnał chroniony, więc zwykła aplikacja go nie wyśle.

Wersja 1.1.8 to pierwsza kandydatka do publikacji – jeśli testy (przede wszystkim stałe
powiadomienie i alerty na HyperOS) wypadną dobrze. Testy 30.11.2026: na Xiaomi Pad stałe
powiadomienie po nocy wraca po odblokowaniu, a sprawdzenie po odblokowaniu działa. Na Pixelu
sprawdzenie po odblokowaniu nie działało – poprawka wyżej.

Do sprawdzenia w 1.1.8 – oprócz punktów dla 1.1.6 i 1.1.7 niżej:
- alert z nocy po odblokowaniu rano jest nadal na liście, a nie w „nieistotnych”;
- na Androidzie 13+ kreator nie ma kroku „Alarmy i przypomnienia”, a sprawdzenia są punktualne;
- wyłączenie kanału „Alerty cenowe” pokazuje ostrzeżenie w aplikacji;
- nowa instalacja (po odinstalowaniu) ma domyślnie „Co 5 minut”.

## Zmiany w 1.1.8 (ustalone i wprowadzone 29.11.2026, w testach)

- **Tryb na żywo „Niezalecane”** (dla użytkownika „must have” przed publikacją). Podpis
  w wyborze trybu: „Niezalecane: bardzo duże zużycie baterii i danych · cena co sekundę ·
  najszybsze alerty” (`interval_live_sub`). Opis kończy się zdaniem „Zalecamy sprawdzanie
  okresowe, np. co 5 minut.” (`interval_desc_live`).
- **Domyślnie „Co 5 minut”** zamiast trybu na żywo dla nowych instalacji
  (`CheckInterval.DEFAULT`). Nieznana zapisana wartość też daje „co 5 minut”, nigdy „Na żywo”.
  Zapisane ustawienia się nie zmieniają.
- **Pod „Okresowo”** zdanie „Im rzadziej, tym mniejsze zużycie baterii i danych”
  (`interval_periodic_hint`) – zamiast proponowanej przez użytkownika grafiki (klin zużycia
  od MAX przy „co minutę” do MIN przy „co tydzień”). Grafika w wąskim okienku zabrałaby
  miejsce na nazwy i wymagała osobnego rysunku dla trybu jasnego i ciemnego.
- Teksty we wszystkich 12 językach.
- **Poprawki z przeglądu przed publikacją, punkty 1–7 niżej.** Użytkownik zatwierdził wszystkie
  29.11.2026; wprowadzone w kodzie, sprawdzone testami i Lintem.
  - 1: `Notifications.repostAlertsSilently` w `StatusService` i `PriceMonitorService` po
    odblokowaniu.
  - 2 i 4: `PermissionHelper.SettingIssue` – pozycje w karcie uprawnień, każda z przyciskiem
    „Otwórz ustawienia”. Nowe teksty `perm_alert_channel`, `perm_background_data`,
    `main_open_settings`.
  - 3: `allowBackup="false"`, `xml/data_extraction_rules.xml`, `xml/backup_rules.xml`.
  - 5: `USE_EXACT_ALARM` (Android 13+), `SCHEDULE_EXACT_ALARM` z `maxSdkVersion="32"`.
  - 6: `priceAlert` zwraca, czy alert się pokazał; przywrócenie liczy się dopiero po pokazaniu.
  - 7: wskazówka o trybie „Nie przeszkadzać” w README.

## Przegląd przed publikacją (29.11.2026) – znaleziska, wszystkie wprowadzone (1.1.8)

Przegląd całego kodu według scenariuszy: restart, aktualizacja, zamknięcie przez system,
uprawnienia, czas, sieć i źródła ceny, działania użytkownika, progi.

1. **HyperOS może zwijać także alerty, nie tylko stałe powiadomienie.** 29.11 zwinął przy
   odblokowaniu wszystkie stare powiadomienia (BTC Alert, Kaspersky, Screen Time). Alert sprzed
   kilku godzin (np. z nocy) może więc trafić do „nieistotnych”. Poprawka: przy ponownym
   wysłaniu po odblokowaniu wysłać po cichu także alerty z listy, ten sam obiekt
   z `FLAG_ONLY_ALERT_ONCE`. Działa przy stałym powiadomieniu albo na żywo. Do sprawdzenia nocą
   z alertem na liście.
2. **Wyłączony kanał „Alerty” nie jest wykrywany.** Aplikacja sprawdza tylko powiadomienia
   całej aplikacji. Wyłączony kanał alertów oznacza alerty po cichu niewidoczne. Poprawka:
   pozycja w karcie brakujących uprawnień i przycisk do ustawień kanału.
3. **Kopia zapasowa Androida (`allowBackup="true"`).** Na nowym telefonie po przywróceniu kopii:
   - kreator jest pomijany, więc nie prosi o uprawnienia;
   - wraca stan starych alertów, a od 1.1.7 mogą się nawet pokazać stare alerty;
   - monitoring jest „włączony” bez alarmów do pierwszego otwarcia.

   Poprawka: wyłączyć kopię ustawień (`allowBackup="false"` i reguły `dataExtractionRules`
   także dla przenoszenia między urządzeniami).
4. **Oszczędzanie danych (Data Saver).** Bez stałego powiadomienia sprawdzenia w tle nie mają
   internetu i po cichu się nie udają. Poprawka: ostrzeżenie w karcie uprawnień
   z przyciskiem do „Nieograniczonego użycia danych”.
5. **Dokładne alarmy** (ważniejsze przy domyślnym „co 5 minut”). Pominięcie kroku kreatora daje
   niedokładne alarmy i opóźnienia. Opcja: `USE_EXACT_ALARM` (Android 13+, przyznawane przy
   instalacji). Pasuje do F-Droid i GitHub, a w Google Play wymaga uzasadnienia.
6. Drobne: przywrócenie alertu po restarcie przy wyłączonych powiadomieniach liczy się jako
   wykonane, choć nic się nie pokazało.
7. Dokumentacja: w trybie „Nie przeszkadzać” alert jest cichy, dopóki użytkownik nie pozwoli
   kanałowi „Alerty” go omijać – wskazówka w README.

Bez zastrzeżeń:
- restart (od 1.1.7), aktualizacja, zamknięcie przez HyperOS, „Wymuś zatrzymanie” (łańcuch
  alarmów odnawia otwarcie aplikacji);
- cofnięte „Alarmy i przypomnienia” (alarm niedokładny) i zmiana zegara lub strefy (alarmy
  `ELAPSED_REALTIME`);
- brak sieci (ponowna próba po 5 min) i Binance zablokowany w części krajów (zapas
  `data-api.binance.vision`, potem CoinGecko);
- NBP w weekendy, ponowne łączenie na żywo i limit 24 h;
- równoległe sprawdzenia (`@Synchronized`), zapis stanu przy `goAsync`, oba progi naraz;
- nazwy enumów po R8.

Do sprawdzenia w 1.1.7 – oprócz punktów dla 1.1.6 niżej:
- **Restart z alertem na liście:** alert ma wrócić po uruchomieniu bez dźwięku, z tą samą treścią
  i godziną.
- **Interwał:** kto miał „co 2 tygodnie” albo „co miesiąc”, po aktualizacji ma „co tydzień”.
- **Kłódka:** przy włączonym „Sprawdzaj też po odblokowaniu” stałe powiadomienie pokazuje np.
  „Co godzinę + 🔓”.

## Zmiany w 1.1.7 (ustalone i wprowadzone 29.11.2026, w testach)

- **Alert wraca po restarcie telefonu.** Android usuwa przy restarcie wszystkie powiadomienia.
  Do 1.1.6 sprawdzenie po restarcie traktowało to jak usunięcie przez użytkownika: kwadrans
  zwłoki, a potem kolejne sprawdzenie dopiero po interwale. Przy „co miesiąc” alert znikał
  na tygodnie.
  - Teraz alert, który był na liście, wraca po cichu z tą samą treścią i godziną: „spadł”,
    „nadal”, „znowu” albo „wrócił”.
  - Rozpoznanie: ostatnio wysłany przed uruchomieniem systemu, a usunięcia nikt nie zgłosił
    (`AlertLogic.clearedByRestart`, `restoredPost`, testy w `AlertLogicTest`).
  - Przywraca `BootReceiver`, a w razie potrzeby także sprawdzenie ceny i otwarcie aplikacji
    (`AlertChecker.restoreIfClearedByRestart`).
  - Czas i rodzaj ostatniego alertu w `Prefs` (`*_posted_at`, `*_last_post`).
  - Cicho dzięki własnej grupie z `GROUP_ALERT_SUMMARY`, bo `setOnlyAlertOnce` nie wycisza nowego
    powiadomienia.
- **Bez „co 2 tygodnie” i „co miesiąc”.** Najdłuższy interwał to tydzień. Zapisane wcześniej
  zamieniają się na „co tydzień” (`CheckInterval.fromMinutes`), a nie na „Na żywo”. Teksty
  `interval_2w` i `interval_1mo` usunięte ze wszystkich 12 języków. Powód: jedno sprawdzenie
  prawie nie zużywa baterii, więc długi interwał tylko opóźniał alerty.
- **Drobne zmiany w interfejsie** (pomysły użytkownika, 29.11.2026; teksty w 12 językach):
  - podpis pod „Sprawdzaj też po odblokowaniu” krótko „Najwyżej raz na minutę”
    (`main_unlock_check_on`);
  - przy trybie na żywo „większe zużycie baterii i danych” (`interval_live_sub`); szacunki
    zużycia danych w README;
  - w stałym powiadomieniu przy włączonym „Sprawdzaj też po odblokowaniu” kłódka przy
    interwale, np. „Co godzinę + 🔓” (`Notifications.UNLOCK_MARK`). Także w widoku zwiniętym
    przy „Ukryj cenę między min a max”. Zmiana przełącznika od razu odświeża powiadomienie.
  - Użytkownik wybrał 🔓, a nie 🔑, choć pałąk otwartej kłódki słabo widać. Wygląd emoji zależy
    od czcionki w telefonie, aplikacja go nie zmieni.

Do sprawdzenia od 1.1.6 (testy na jednym urządzeniu):
- **HyperOS (Xiaomi Pad Mini):** rano po nocy stałe powiadomienie ma być na liście najpóźniej
  ok. 2 s po odblokowaniu (poprawka z 1.1.5). Diagnoza przez adb jest opisana w części „Stałe
  powiadomienie na HyperOS” niżej.
- **Alerty:** „↩️ wrócił” zaraz po powrocie ceny nad minimum albo pod maksimum (bez marginesu
  od 1.1.5).
- **„Sprawdzaj też po odblokowaniu”:** po odblokowaniu zmieniają się cena i godzina sprawdzenia
  w stałym powiadomieniu, najwyżej raz na minutę.
- **„Ukryj cenę między min a max”:** czy HyperOS nie pokazuje od razu rozwiniętego powiadomienia,
  gdy jest pierwsze albo jedyne na liście. Wtedy cena będzie widoczna bez rozwijania.
- **Później – obejście dla „Sprawdzaj też po odblokowaniu”** bez widocznego powiadomienia: stałe
  powiadomienie włączone w aplikacji, a kanał „Monitoring ceny” wyłączony w ustawieniach
  Androida. Pytanie, czy usługa dalej działa na HyperOS – nocny test z adb.

## Zmiany w 1.1.6 (ustalone i wprowadzone 29.11.2026, w testach)

Wszystkie nowe teksty są we wszystkich 12 językach.

- Stałe powiadomienie w trybie na żywo pisze samo „Na żywo” zamiast „Na żywo (ok. co 1 s)”
  (`notif_mode_live`). Cena w powiadomieniu odświeża się co 15 s, więc „co 1 s” myliło.
- Krótszy wiersz z godzinami w stałym powiadomieniu: „Sprawdzenie 12:45 · następne 12:50”
  zamiast „Ostatnie sprawdzenie 12:45 · następne ok. 12:50” (na telefonie się zawijał;
  `notif_last_check`, `notif_next_check`).
- Data bez roku: „następne 2.12, 12:14” zamiast „2.12.2026 12:14”. Rok tylko wtedy, gdy data
  wypada w innym roku niż bieżący – np. pod koniec 2026 „2.01.2027, 12:14” (ustalone
  z użytkownikiem). Dotyczy też dat na ekranie aplikacji (`formatTime`, test w
  `LocaleFormatTest`).
- Przełącznik „Sprawdzaj też po odblokowaniu” pod „Sprawdzanie ceny” (pomysł użytkownika,
  29.11.2026). Działa tylko w trybach okresowych i jest domyślnie wyłączony.
  - Każde odblokowanie to zwykłe sprawdzenie (alerty, także „nadal…”), a następne liczy się od
    tej chwili.
  - Najwyżej raz na minutę, wspólnie ze sprawdzeniem przy otwarciu aplikacji
    (`MonitorController.checkOnUnlock`, `AlarmReceiver.ACTION_UNLOCK_CHECK`).
  - Wymaga stałego powiadomienia, bo odblokowanie zauważa tylko `StatusService`. Bez niego
    przełącznik jest nieaktywny, z podpisem „Wymaga stałego powiadomienia”, a zapisany wybór
    wraca po ponownym włączeniu.
  - Podpisy (w 1.1.6; od 1.1.7 pierwszy krótko „Najwyżej raz na minutę”): „Najwyżej raz na
    minutę, następne sprawdzenie liczy się od tej chwili” /
    „Tylko według interwału”.
- **Przełącznik „Ukryj cenę między min a max”** (pomysł użytkownika, 29.11.2026; najpierw
  odłożony na po testach, ale użytkownik poprosił o niego od razu w 1.1.6). Pod „Stałe
  powiadomienie”, aktywny tylko wtedy, gdy stałe powiadomienie jest włączone. Domyślnie
  wyłączony, więc działanie bez zmian.
  - Włączony, cena między min a max: zwinięte powiadomienie pokazuje tylko „BTC Alert aktywny”
    i interwał, np. „Co 5 minut”, „Na żywo”, bez „BTC: 385 412 PLN”.
  - Po rozwinięciu wszystko jak dziś: aktualna cena, „Sprawdzenie…”, min i max
    (ustalone 29.11.2026). Technicznie: inny tekst zwinięty (`contentText`), ten sam
    rozwinięty (`BigTextStyle`).
  - Poniżej min albo powyżej max cena jest zawsze widoczna, także w zwiniętym, tak jak dziś:
    tytuł ze stanem („📉 BTC poniżej minimum”) i cena.
  - Przy ustawionym tylko min albo tylko max zakresem jest wszystko po właściwej stronie progu.
    Alerty zawsze pokazują cenę.
  - Nazwa (ustalona z użytkownikiem 29.11.2026): **„Ukryj cenę między min a max”**, podpis po
    włączeniu „Widać ją po rozwinięciu powiadomienia”, po wyłączeniu „Cena zawsze widoczna”.
    Wcześniej „Ukryj cenę w zakresie”, ale aplikacja nigdzie nie używa słowa „zakres”: pola to
    „Alert przy spadku do (min)” i „Alert przy wzroście do (max)”, a powiadomienie pokazuje
    „min … · max …”. Przy wprowadzaniu przetłumaczyć na wszystkie 12 języków.
  - Na żywo powiadomienie nadal zmienia się co 15 s, bo rozwinięta treść zawiera cenę. Zmienia
    się tylko to, co widać po zwinięciu.
  - Technicznie: `Prefs.hidePriceInRange`, reguła `AlertLogic.hidesPrice` (test
    w `AlertLogicTest`), wspólny wiersz przełącznika zależnego `DependentSwitchRow`
    w `MainScreen`.

Odrzucone 29.11.2026: na żywo zmiana stanu alertu najwyżej co minutę. To byłby ukryty margines
czasowy, a alert przez minutę mógłby przeczyć stałemu powiadomieniu.

## Stałe powiadomienie na HyperOS (wprowadzone w 1.1.5, 29.11.2026)

Nocny test 1.1.3 na Xiaomi Pad Mini: aplikacja i usługa działały, ale HyperOS zwinął
powiadomienie przy odblokowaniu (10:46:19,76). Ponowne wysłanie z 1.1.2 przychodziło przy
włączeniu ekranu, czyli za wcześnie (10:46:18). Przy odblokowaniu było pomijane, bo od wysłania
nie minęła godzina. Screen Time jest zwijany tak samo, ale wysyła powiadomienie po odblokowaniu
i od razu wraca.

Rozwiązanie: wysyłać ponownie ok. 2 s po każdym odblokowaniu (`USER_PRESENT`), bez limitu
godzinnego i bez `SCREEN_ON`, także w trybie na żywo. Sprawdzone 29.11.2026 o 11:47 przez adb
(włączenie ekranu bez odblokowania): powiadomienie wysłane ponownie bez zmiany treści zostało
od razu rozwinięte („because recover”, `fold=F`).

Diagnoza przez adb (`%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`):
- `adb shell dumpsys activity service com.android.systemui` – przy wpisie `pl.btcalert`:
  `fold=T` (zwinięte) albo `fold=F`, a w logu FoldLogger (`logFoldLater`, `isFold`);
- `adb logcat -b events -d` – `screen_toggled`, `wm_set_keyguard_shown … keyguardGoingAway`
  (odblokowanie) i `notification_enqueue` z `pl.btcalert` (wysłanie powiadomienia).

## Alerty w 1.1.5: bez marginesu 0,5% (ustalone i wprowadzone 29.11.2026, w testach)

Użytkownik: „po prostu przechodzi przez ustaloną liczbę, rejestrujemy zdarzenie w ustalonym
interwale i tyle (bez procentowych marginesów)”, a dźwięki i ich czasy bez zmian. Powód: na
telefonie z 1.1.4 alert mówił „spadł do minimum!” przy 58 641 USD i minimum 58 640 USD, a stałe
powiadomienie – „BTC Alert aktywny”. Margines budziłby zastrzeżenia użytkowników.

- Zdarzeniem jest każde przejście ceny przez próg, zauważone przy sprawdzeniu: przy minimum
  cena równa minimum albo niższa to spadek, wyższa – powrót.
- Alert na liście: powrót → „↩️ wrócił” po cichu, kolejne przejście → „znowu spadł”
  z dźwiękiem, jeśli od poprzedniego dźwięku minęło 30 minut, wcześniej po cichu. Przy cenie
  krążącej wokół progu alert przełącza się po cichu przy każdym sprawdzeniu.
- Alert usunięty: nowy (z dźwiękiem) najwcześniej kwadrans po usunięciu i nie częściej niż co
  30 minut od poprzedniego – tak jak „nadal…” w 1.1.4, ale także po kolejnym przejściu przez
  próg. Bez tego cena krążąca wokół progu dawałaby nowy alert z dźwiękiem sekundę po usunięciu.
  Tytuł „spadł…”, jeśli cena w międzyczasie wracała, inaczej „nadal…”.
- Pierwszy alert i alert po „Zapisz” – od razu.

## Alerty w 1.1.4 (ustalone i wprowadzone 29.11.2026, wersja testowa)

Opis zostaje tu jako ustalenia na przyszłość. Wzmianki o marginesie 0,5% dotyczą 1.1.4 –
od 1.1.5 go nie ma (wyżej). Pierwszy alert przychodzi jak w 1.1.3, przy przekroczeniu progu.
Zmiany, bez nowych ustawień:

1. **Stan w tytule stałego powiadomienia**, z tymi samymi symbolami co w alertach:
   - poniżej minimum: „📉 BTC poniżej minimum”;
   - powyżej maksimum: „📈 BTC powyżej maksimum”;
   - w zakresie bez zmian: „BTC Alert aktywny” (albo „✓ BTC w zakresie”, jeśli w testach okaże
     się, że stan w zakresie też powinien być widoczny wprost).

   Reszta treści bez zmian, np.:
   ```
   📉 BTC poniżej minimum
   BTC: 345 120 PLN · Co 5 minut
   Ostatnie sprawdzenie 14:05 · następne ok. 14:10
   min 350 000 PLN · max 400 000 PLN
   ```
   - Stan liczony wprost z ceny, bez marginesu 0,5%.
   - Na żywo przy zmianie stanu powiadomienie odświeżane od razu, a nie dopiero po 15 s.
   - Powiadomienie zostaje ciche i ukryte na ekranie blokady.
2. **Przycisk „Zatrzymaj monitoring” w alercie**, z tą samą nazwą co przycisk w aplikacji. Po
   dotknięciu alert znika.
3. **Po powrocie ceny do zakresu alert zmienia się po cichu, zamiast znikać**, np.
   „↩️ BTC wrócił powyżej minimum” i „Alert o 14:05 przy 349 120 PLN, powrót o 14:40”
   (przy maksimum: „↩️ BTC wrócił poniżej maksimum”).
   - Zmiana raz, w chwili ponownego uzbrojenia alertu (0,5% nad minimum albo pod maksimum),
     a nie przy każdym sprawdzeniu.
   - Tylko gdy alert nadal jest na liście powiadomień – usuniętego nie przywracamy.
   - Jeśli cena znowu przekroczy próg, a „wrócił” nadal jest na liście, powiadomienie zmienia się
     na „📉 BTC znowu spadł do minimum!” (przy maksimum: „📈 BTC znowu osiągnął maksimum!”)
     z nową ceną i godziną oraz godzinami poprzedniego spadku i powrotu. Od razu widać, że to
     drugi spadek, a nie ciąg dalszy pierwszego.
   - Przydaje się zwłaszcza wtedy, gdy stałe powiadomienie jest wyłączone.
   - Cykl bez dotykania powiadomienia: „📉 spadł do minimum” (z dźwiękiem) → „↩️ wrócił powyżej
     minimum” (po cichu) → „📉 znowu spadł do minimum!” (z dźwiękiem, jeśli od pierwszego minęło
     co najmniej 30 minut, wcześniej po cichu – punkt 5). Warunki: powrót o co najmniej 0,5%
     i sprawdzenie ceny w każdym z tych stanów. Jeśli cena wróci tylko trochę
     (do 351 750 PLN przy minimum 350 000), alert się nie zmienia i ponowny spadek nie daje nowego.
4. **Kolejny alert po usunięciu poprzedniego** (ustalone 29.11.2026). Jeśli alertu nie ma już na
   liście powiadomień (przesunięty, „Wyczyść wszystko” albo dotknięty), a cena przy sprawdzeniu
   nadal jest poza zakresem, przychodzi kolejny, np. „📉 BTC nadal poniżej minimum”, z dźwiękiem,
   bo to nowe powiadomienie. Przychodzi przy pierwszym sprawdzeniu, przy którym są spełnione oba
   warunki:
   - od poprzedniego alertu minęło co najmniej 30 minut (z zapasem na czas pobierania ceny) –
     żeby przy częstym sprawdzaniu alerty nie szły jeden za drugim;
   - od usunięcia minął co najmniej kwadrans – żeby po usunięciu starego alertu nowy nie wyskoczył
     od razu (na żywo przyszedłby sekundę później).

   W praktyce, gdy kolejne alerty usuwasz: na żywo i przy sprawdzaniu co 1, 5, 10 i 30 minut –
   co 30 minut; co godzinę i rzadziej – przy każdym sprawdzeniu. Wyjątek: alert usunięty mniej niż
   kwadrans przed sprawdzeniem wraca dopiero przy następnym.
   - Dopóki alert jest na liście, kolejnego nie ma.
   - Bez kolejnego alertu przy sprawdzeniu po otwarciu aplikacji i po „Odśwież teraz”.
   - Koniec po powrocie ceny do zakresu o 0,5% (alert znowu uzbrojony) albo po „Zapisz”.
   - Gdyby w testach przeszkadzało, w alercie może dojść przycisk „Nie przypominaj”.
   - Usunięcie zgłasza samo powiadomienie (przesunięcie, „Wyczyść wszystko”). Dotknięcia Android
     nie zgłasza, więc aplikacja sprawdza listę powiadomień przy otwarciu i przy sprawdzeniach
     (na żywo najwyżej raz na minutę).
5. **Kiedy alert daje dźwięk** (ustalone 29.11.2026):
   - nowe powiadomienie (pierwszy alert i kolejny po usunięciu z punktu 4) – zawsze z dźwiękiem;
   - „↩️ wrócił” – zawsze po cichu, bo to koniec alertu, a nie nowe zdarzenie;
   - „znowu spadł” / „znowu osiągnął” na powiadomieniu, które jest jeszcze na liście – z dźwiękiem,
     jeśli od poprzedniego dźwięku tego progu minęło co najmniej 30 minut, wcześniej po cichu.

   Dzięki temu cena skacząca wokół progu nie daje serii dźwięków, a drugi spadek po dłuższym
   czasie nie umknie, nawet gdy przeczytany alert został na liście (aplikacja nie wie, czy alert
   został przeczytany – wie tylko, czy jest na liście). Technicznie: `setOnlyAlertOnce(true)` przy
   zmianach po cichu, `false` przy zmianie z dźwiękiem, czas ostatniego dźwięku zapisany dla
   każdego progu.

Nowe teksty od razu we wszystkich 12 językach.

Nie robić:
- **Usuwania alertu po powrocie ceny do zakresu.** Na żywo cena potrafi zejść pod minimum na kilka
  minut i wrócić, więc alert zniknąłby, zanim użytkownik go zobaczy.
- **Kolejnego alertu zaraz po przesunięciu** ani zależnego od przełącznika stałego powiadomienia –
  tylko według punktu 4.
- **Ustawienia „Powtarzanie alertu”** – odpadło razem z eksperymentem (niżej).

## Odrzucone: powtarzanie alertów (eksperyment 1.1.3-alerty.1_eksperymentalna)

Pomysły poniżej zostały zrobione jako eksperyment na gałęzi `eksperyment-alerty` (commit
`4fa8bc8`). 29.11.2026, po testach na telefonie, okazały się ślepą uliczką: za dużo ustawień,
a nazwy opcji brzmiały niejasno. Zamiast nich są alerty z 1.1.4 opisane wyżej, bez nowych ustawień.

Pierwotne ustalenia z 28.11.2026: alert przychodzi przy każdym przekroczeniu progu, ponownie po
powrocie ceny do zakresu o co najmniej 0,5% albo po zapisaniu progów, a nowy alert zastępuje
poprzedni. Eksperyment sprawdzał takie pomysły:

- **Stan alertów na ekranie głównym** (najważniejsze, bo wyjaśnia brak kolejnego alertu), np.
  „Min 350 000 PLN: alert wysłany o 14:05, następny po wzroście ceny powyżej 351 750 PLN”
  i „Max 400 000 PLN: aktywny”.
- **Ustawienie „Powtarzanie alertu”**, jedno wspólne dla MIN i MAX (osobne tylko w razie potrzeby):
  - „Przy każdym przekroczeniu progu” – domyślnie, jak teraz.
  - „Przypominaj, dopóki cena jest poza zakresem”:
    - przypomnienie przychodzi przy sprawdzeniu ceny, nie częściej niż co godzinę;
    - pod opcją widać rzeczywisty odstęp zależny od sprawdzania ceny, np. „Co godzinę” albo
      „Przy każdym sprawdzeniu, teraz co miesiąc”;
    - aplikacja nie robi dodatkowych sprawdzeń tylko po to, żeby przypomnieć;
    - przypomnienia nie ma przy sprawdzeniu po otwarciu aplikacji ani po „Odśwież teraz”;
    - przypomnienie zastępuje poprzedni alert.
  - „Tylko raz” – po alercie próg się wyłącza; gdy nie zostanie żaden, monitoring sam się
    zatrzymuje.
- **Przyciski w alercie:** „Zatrzymaj monitoring”, a w trybie przypomnień także „Nie przypominaj”
  (do powrotu ceny do zakresu).
- Usunięcie alertu oznacza „widziałem” i nie uzbraja go ponownie. Inaczej w trybie na żywo
  alert wracałby po sekundzie.
- Nie robić: dodatkowych sprawdzeń co godzinę po alercie (łamałyby wybrany interwał) ani cichego
  odświeżania ceny w alercie przy każdym sprawdzeniu.

## Wprowadzone

Ostatnio wprowadzone – wersja 1.1.9 (30.11.2026, w testach): odblokowanie działa na czystym
Androidzie (Pixel, GrapheneOS, LineageOS), a włączenie ekranu bez blokady liczy się jak
odblokowanie – szczegóły wyżej, w części „Zmiany w 1.1.9”.

Wersja 1.1.8 (29.11.2026, testowa, pierwsza kandydatka do publikacji): tryb na żywo
„Niezalecane”, domyślnie „Co 5 minut” oraz poprawki z przeglądu przed publikacją (alerty po
odblokowaniu, ostrzeżenia o kanale alertów i oszczędzaniu danych, `USE_EXACT_ALARM`, bez kopii
zapasowej) – szczegóły wyżej, w części „Zmiany w 1.1.8”.

Wersja 1.1.7 (29.11.2026, testowa): alert wraca po restarcie telefonu, najdłuższy interwał to
tydzień, „Najwyżej raz na minutę”, „…baterii i danych” i „Co godzinę + 🔓” – szczegóły wyżej,
w części „Zmiany w 1.1.7”.

Wersja 1.1.6 (29.11.2026, testowa): przełączniki „Sprawdzaj też po odblokowaniu” i „Ukryj cenę
między min a max”, krótszy wiersz „Sprawdzenie … · następne …”, daty bez roku i samo „Na żywo”
w stałym powiadomieniu – szczegóły wyżej, w części „Zmiany w 1.1.6”.

Wersja 1.1.5 (29.11.2026, testowa): alerty bez marginesu 0,5% oraz stałe powiadomienie
wysyłane ponownie po każdym odblokowaniu (HyperOS) – szczegóły wyżej.

Wersja 1.1.4 (29.11.2026, testowa): stan ceny w tytule stałego powiadomienia, przycisk
„Zatrzymaj monitoring” w alercie, „wrócił” i „znowu…” w alercie z listy, kolejny alert po
usunięciu poprzedniego i nowe zasady dźwięku – szczegóły wyżej, w części „Alerty w 1.1.4”.

Wersja 1.1.3 (28.11.2026, testowa): kwoty w powiadomieniach (stałym
i alertach) bez części dziesiętnej, zaokrąglone matematycznie, np. `385 412 PLN`; na ekranie
aplikacji nadal z groszami. Wersja release budowana z R8 (ok. 1,4 MB).

Wersja 1.1.2 (28.11.2026, testowa): przy włączeniu ekranu
i odblokowaniu stałe powiadomienie trybów okresowych jest wysyłane ponownie, jeśli ma ponad
godzinę, bo HyperOS 3 zwija powiadomienia niezmienione od 6 godzin. Powiadomienie zostaje ciche
(bez zmian na ekranie blokady).

Wersja 1.1.1 (27.11.2026, testowa): stałe powiadomienie trybów
okresowych w usłudze pierwszoplanowej, bo na Xiaomi (HyperOS) znikało po kilku godzinach
bezczynności, języki Italiano i Українська (bez hrywny), w trybie okresowym każde sprawdzenie
liczy następne od siebie – także automatyczne przy otwarciu aplikacji i przy wyborze innej
waluty – sprawdzenie ceny przy każdym otwarciu aplikacji, najwyżej raz na minutę, oraz numer
wersji na dole ekranu głównego.

Wersja 1.1 (26.11.2026, testowa): „Odśwież teraz” liczy następne sprawdzenie od chwili
odświeżenia, interwały co 3 dni, co tydzień, co 2 tygodnie i co miesiąc, przeliczanie kwot min
i max przy zmianie waluty, odrobinę większe trójkąty list, 14 walut (przyciski + lista „Więcej”,
domyślna według kraju telefonu) oraz 10 języków. Poprawka po pierwszych testach: „Systemowy (…)”
i waluta kraju telefonu (przycisk PLN) brane z ustawień telefonu, a nie z języka wybranego
w aplikacji; zapis liczb z regionem telefonu.

Wersja 1.0 (26.11.2026): tryb jasny i ciemny, przełącznik stałego powiadomienia,
pola min i max bez kursora po otwarciu aplikacji, cena w EUR prosto z pary BTC/EUR na
Binance oraz opis źródła ceny w karcie „Aktualna cena”.

Wcześniej (25.11.2026): waluta przelicza „Aktualną cenę” od razu, wybór języka jako pierwszy
krok kreatora, separatory tysięcy w polach z kwotą, stałe ciche powiadomienie „BTC Alert
aktywny” we wszystkich trybach oraz ustawienia działania w tle dla telefonów Huawei/Honor,
Oppo/Realme/OnePlus, Vivo i Samsung.

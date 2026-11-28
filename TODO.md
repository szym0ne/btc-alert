# Do zrobienia przy następnej kompilacji

Brak zaplanowanych zmian.

## Pomysły na wersję 1.2 – tylko jeśli okażą się potrzebne

Ustalone 28.11.2026: alerty zostają na razie jak w 1.1.3. Alert przychodzi przy każdym
przekroczeniu progu, ponownie po powrocie ceny do zakresu o co najmniej 0,5% albo po zapisaniu
progów, a nowy alert zastępuje poprzedni. Wracamy do tego po kilku tygodniach używania, jeśli
zabraknie przypomnień, opcji „tylko raz” albo nie będzie jasne, czemu nie przyszedł kolejny alert.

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

Ostatnio wprowadzone – wersja 1.1.3 (28.11.2026, w testach): kwoty w powiadomieniach (stałym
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

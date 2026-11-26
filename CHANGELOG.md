# Historia wersji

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

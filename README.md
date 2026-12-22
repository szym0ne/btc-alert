# BTC Alert

A simple Android app that notifies you when the price of 1 BTC – in the fiat
currency of your choice – drops to your minimum or rises to your maximum.

All of the code was written by AI: Claude Opus 5.5 and 5.6 by Anthropic.
I wrote the prompts, tested the app on real phones, and so on ;-)

[Polski](README.pl.md)

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="270" alt="Main screen: current price, currency, minimum and maximum, price checks">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="270" alt="Price chart of the last 24 hours: lines at your minimum and maximum, the price under your finger">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7.png" width="270" alt="Settings: ongoing notification, hiding the price, appearance and language">
</p>
<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="818" alt="Price chart of the last year in full screen">
</p>
<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="407" alt="Alert: BTC dropped to your minimum, with the ongoing notification below">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="407" alt="The same alert after the price returns: BTC is back above your minimum">
</p>

## Features

- **Alerts** when the price drops to your minimum or rises to your maximum.
- **Price chart** from the last 24 hours to all the prices since August 2017, or any days picked
  from a calendar – with lines at your minimum and maximum, the price under your finger and
  full screen. One point of the line can stand for a whole week, so where the price got to your
  minimum or maximum and the line does not show it, a short mark does, with the lowest or
  highest price under your finger.
- **14 currencies:** USD, EUR, JPY, GBP, CHF, CNY, CAD, AUD, MXN, BRL, PLN, CZK, TRY, ARS.
  The default one follows your phone's country.
- **12 languages:** English, Polish, Czech, German, Spanish, French, Italian, Japanese,
  Portuguese (Brazil), Turkish, Ukrainian and Chinese.
- **Periodic checks** from every minute to once a week (every 5 minutes by default), or
  a real-time mode that follows the price every second – not recommended, because it uses
  much more battery and data.
- **Also check after unlocking** (optional): the price is checked each time you unlock the
  phone, at most once a minute.
- **Ongoing notification** (silent) with the price and the time of the last and next check.
  With “Hide the price between min and max”, the price is hidden while it stays in your range.
- **Alerts without noise:**
  - an alert in the notification list quietly gets the current price at each check, and its
    header shows the time of the last check;
  - an alert that is still in the notification list quietly changes to “BTC is back above
    your minimum” when the price returns, and to “BTC dropped to your minimum again!” when
    it crosses the threshold once more – with sound at most every 30 minutes;
  - after you dismiss an alert, a new one comes only if the price is still outside your
    range: no more than every 30 minutes and no sooner than 15 minutes after dismissal.
- **Alerts survive a restart:** an alert that was in the notification list comes back
  after the phone reboots.
- System, light or dark theme.

## Download

Get the APK from the [Releases](../../releases) page. Requires Android 8.0 or newer.

## Prices and exchange rates

- **The price** comes from [Binance](https://www.binance.com), with
  [CoinGecko](https://www.coingecko.com) as a backup. Where Binance blocks its main address
  (e.g. in the USA), the app uses its public market data address, then CoinGecko.
- **USD, EUR, JPY, MXN, BRL, TRY and ARS** have their own pair on Binance (for USD it is BTC/USDT).
  On the chart, every currency except USD and ARS is calculated as below.
- **GBP, CHF, CNY, CAD, AUD, PLN and CZK** are calculated from the price in USD and the
  [reference rates of the European Central Bank](https://www.ecb.europa.eu/stats/policy_and_exchange_rates/euro_reference_exchange_rates/html/index.en.html).
  The ECB only publishes rates for 1 euro, so the app works out the dollar rate itself, e.g.
  USD/PLN = EUR/PLN ÷ EUR/USD. New rates come out on working days at about 16:00 CET, and the app
  asks for them at the first price check after that.
- **After an update** from version 1.1.14 or older, the app uses the last saved rates of the
  [National Bank of Poland](https://nbp.pl/en/) (NBP) until it gets the first ECB rates.

The data may be delayed or inaccurate, and it is not financial advice. The price of Bitcoin is very
volatile, and you make your decisions at your own risk. The CoinGecko API is the property of
CoinGecko, which is not liable for this app, its data or your decisions;
[its terms](https://www.coingecko.com/en/api_terms) apply to the data that comes from it.
The author of this app, not CoinGecko, is responsible for offering CoinGecko's data in it.

## Privacy

No account, no ads, no analytics. The app connects only to:

- **Binance** – the BTC price and its history for the chart,
- **CoinGecko** – a backup price source,
- **ECB** (European Central Bank) – exchange rates for currencies without a Binance pair and
  for the chart.

Like any website, these services see your IP address and what the app asks for, such as
the currency. Your thresholds and settings stay on your phone; Android backup is turned off
for this app.

## Permissions

| Permission | Why |
|---|---|
| Internet, network state | Download the price |
| Notifications | Alerts and the ongoing notification |
| Foreground service | Keep the ongoing notification and the real-time mode running |
| Exact alarms | Check the price on time |
| Run at startup | Resume monitoring and bring back alerts after a restart |
| Prevent phone from sleeping | Only during a check, so that the sound of an alert is not late |
| Ignore battery optimizations | Keep Android from stopping the checks in the background |

On first launch, a short wizard asks for those that need your consent and points to extra
battery settings on Xiaomi, Huawei/Honor, Oppo/Realme/OnePlus, Vivo and Samsung phones.

## Building

Requires JDK 17 and the Android SDK (platform 35).

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # unsigned release APK, shrunk with R8 (about 1.7 MB)
./gradlew testDebugUnitTest lintDebug
```

Add `-PtestRelease` to sign the release build with your local debug key for testing.

## How it was made

The app was built step by step in a conversation with Claude, and every commit is
co-authored by it. It was tested on a Pixel 6a (GrapheneOS), a Redmi 7 (LineageOS) and
a Xiaomi Pad Mini (HyperOS). The detailed documentation, test notes and the full change
history are in Polish in [docs/pl](docs/pl/README.md). Summary of changes:
[CHANGELOG.md](CHANGELOG.md).

## License

[GNU General Public License v3.0 or later](LICENSE)

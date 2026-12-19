# BTC Alert

A simple Android app that notifies you when the price of 1 BTC – in the fiat
currency of your choice – drops to your minimum or rises to your maximum.

All of the code was written by AI: Claude Opus 5.5 by Anthropic.
I wrote the prompts, tested the app on real phones, and so on ;-)

[Polski](README.pl.md)

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="270" alt="Main screen: current price, currency, minimum and maximum, price checks">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="270" alt="Settings: ongoing notification, hiding the price, appearance and language">
</p>
<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="420" alt="Alert: BTC dropped to your minimum, with the ongoing notification below">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="420" alt="The same alert after the price returns: BTC is back above your minimum">
</p>

## Features

- **Alerts** when the price drops to your minimum or rises to your maximum.
- **Price chart** from the last 24 hours to all the prices since August 2017, or any days picked
  from a calendar – with lines at your minimum and maximum, the price under your finger and
  full screen.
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

## Privacy

No account, no ads, no analytics. The app connects only to:

- **Binance** – the BTC price and its history for the chart,
- **CoinGecko** – a backup price source,
- **ECB** (European Central Bank) – exchange rates for currencies without a Binance pair and
  for the chart.

Your settings stay on your phone; Android backup is turned off for this app.

## Permissions

| Permission | Why |
|---|---|
| Internet, network state | Download the price |
| Notifications | Alerts and the ongoing notification |
| Foreground service | Keep the ongoing notification and the real-time mode running |
| Exact alarms | Check the price on time |
| Run at startup | Resume monitoring and bring back alerts after a restart |
| Ignore battery optimizations | Keep Android from stopping the checks in the background |

On first launch, a short wizard asks for these permissions and points to extra battery
settings on Xiaomi, Huawei/Honor, Oppo/Realme/OnePlus, Vivo and Samsung phones.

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

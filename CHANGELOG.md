# Changelog

Detailed notes for every test build (in Polish): [docs/pl/CHANGELOG.md](docs/pl/CHANGELOG.md).

## 1.2.11 – 2026-12-23

Changes since 1.2.9, made in test builds 1.2.10 and 1.2.11:

- Chart: the days picked from the calendar stay for an hour after you leave the chart. Opened again
  within that time, it shows them at once, with the dates at the top instead of “Range…”; tap the
  dates to change them. After a tap on a period, such as “24 h”, the calendar still has the days.
  Later the chart opens on the period last picked, as before.
- Chart: “Range…” is easier to notice. It now has the grey background of the price card and a small
  calendar icon instead of being a plain text in the corner; the picked dates have the same
  background. With a large font, long dates go below the title instead of breaking inside a number.
- Fix: two new dates typed in the calendar could leave “OK” inactive although both were right. When
  the new start was later than the old end, the start stayed marked as wrong also after the end was
  changed.
- Fix for a phone with its date set ahead by mistake. Exchange rates downloaded then stayed in use
  after the date was corrected, until that day (the same in 1.1.14 and older). And if the planned
  price check was lost after the correction, for example by “Force stop”, opening the app checked
  the price once, but did not plan the next checks.

## 1.2.9 – 2026-12-22

Changes since 1.1.14, made in test builds 1.2–1.2.9:

- Price chart: “Chart” on the price card shows the price of BTC in the currency of the card – from
  the last 24 hours to 5 years, everything since August 2017, or days picked from a calendar.
  With lines at your minimum and maximum while monitoring is on, the price and date under your
  finger, and full screen. One point of the line can stand for a whole week, so where the price
  got to your minimum or maximum and the line does not show it, a short mark does, with the
  lowest or highest price under your finger. A label of those lines that would hide the price
  moves along its line. In currencies other than USD and ARS every point is converted at the
  exchange rate of its own time. When a new chart cannot be downloaded, for example without
  internet, the last one stays for up to 24 hours, dimmed, with a message and the time of its price;
  a finger still shows any of its prices.
- Exchange rates come from the European Central Bank instead of the National Bank of Poland.
  New rates come out on working days at about 16:00 CET, and the app asks for them once, at the
  first price check after that; if they are late, again every 5 minutes until 17:00, then every
  hour until midnight; the chart keeps its file of past rates by the same rule. After the update
  your alerts keep working with the rates already on the phone (marked “NBP”) until the first new
  ones arrive.
  If the app cannot get a rate newer than a week, the price card says so in red. Android 14 and
  older do not know the issuer of the ECB website’s certificate, so the app carries that issuer’s
  root certificates and trusts them only for that website.
- “Save” first takes the old alerts off the list, then saves your minimum and maximum and checks
  the price. Until now an alert stayed there unchanged until a new one replaced it, even when its
  threshold was no longer set.
- Fix (Xiaomi HyperOS): in the night test of 19/20 December the sound of two alerts came 27 and 65
  seconds late, because HyperOS let the phone fall asleep right after the check. The app now keeps
  the phone awake by itself until the sound is played (new permission: prevent phone from sleeping).
- Fix: with a currency picked on the price card but not saved, “Refresh now” did not refresh the
  price in EUR, JPY, MXN, BRL, TRY and ARS, which comes from their own pairs on Binance.
- Fix: when the connection broke in the middle of an answer, the whole price check was lost, and
  in the real-time mode the exchange rates could stop refreshing. Now the app asks the next server.
- Fix: with Binance unavailable, the price in ARS came from CoinGecko, which converts pesos at
  a different rate (7% lower on 2026-12-19), so it could cause a false alert. Now the price in
  ARS comes only from Binance.
- A price from CoinGecko is marked “Powered by CoinGecko”, as its terms require.

## 1.1.14 – 2026-12-07

Changes since 1.1.12, made in test builds 1.1.13–1.1.14:

- Fix (Xiaomi HyperOS): with checks every 8 hours or less often and the ongoing notification
  turned off, an alert could disappear from the list overnight. HyperOS folds a notification
  6 hours after its last update and hides it when you unlock. While an alert is in the list, the
  app now posts it again every 4 hours – unchanged, silently, without checking the price and
  without moving the check schedule.
- When the price cannot be fetched because there is no internet (e.g. airplane mode), the app
  says “No internet – couldn't fetch the price” instead of a technical English error about the
  last price source.

## 1.1.12 – 2026-12-06

Changes since 1.1.9, made in test builds 1.1.10–1.1.12:

- An alert in the notification list now quietly gets the current price at each check, and its
  header shows the time of the last check. The time of the alert moves into the text:
  “23:47: 46,221 USD (threshold: 48,000 USD) · Now: 44,100 USD (13:07)”. Before, an alert from
  the night said “13 h” in the morning, as if the app had done nothing since. In the real-time
  mode the alert gets the price at most once a minute.
- Fix (Xiaomi HyperOS): when you unlock after many hours, HyperOS can fold older notifications,
  and they disappear from the list. An alert folded this way came back only with the ongoing
  notification turned on. Without it the alert stayed hidden, and no follow-up alert came either,
  because for the system it was still in the list. Now every check quietly updates the alert, which also brings it
  back, and with checks more often than every 6 hours HyperOS does not fold it at all.
- Fix: opening the app no longer delays alerts. Since 1.1.1 every opening restarted the check
  interval and never sent a follow-up alert, so with long intervals, opening the app often could
  push an alert back by hours. Now opening checks the price, can send the follow-up alert and
  leaves the background schedule as it is. If the next scheduled check is less than 5 minutes
  away, the opening replaces it.
- The price card shows “📉 BTC below your minimum” or “📈 BTC above your maximum” instead of
  “Current price” while monitoring, when the price is at or beyond your minimum or maximum –
  the same as the title of the ongoing notification.
- Failed checks are now visible:
  - in the app, next to the price source: “Last check failed 13:17 · next attempt 13:22”;
  - in the ongoing notification: “failed 13:17”;
  - with the ongoing notification turned off: a note in the alert on your list and, after
    3 failed background checks over 10 minutes, a silent “Couldn't check the price” notification
    that keeps the time of the next attempt up to date and disappears after the next successful
    check.
- Xiaomi HyperOS: an alert with sound could ring 1.5–4 minutes late at night, because the phone
  fell asleep before the system played the sound. After such an alert, with the screen off,
  the app now keeps the phone awake for 5 more seconds.
- The interval picker says that short drops and rises between checks may go unnoticed.

## 1.1.9 – 2026-11-30

First public release. Changes since 1.0, made in test builds 1.1–1.1.9:

- 14 currencies instead of 3, with the default one based on the phone's country.
  Changing the currency converts your minimum and maximum.
- 12 languages instead of 2.
- Periodic checks from every minute to once a week, every 5 minutes by default.
  The real-time mode is marked as not recommended because of battery and data use.
- The ongoing notification runs as a foreground service in every mode and shows
  the time of the last and next check.
- New options: “Also check after unlocking” and “Hide the price between min and max”.
- Alerts:
  - the notification title shows whether the price is below, above or within your range;
  - an alert in the list changes to “back above your minimum” or “dropped … again”;
  - follow-up alerts after dismissal, at most every 30 minutes;
  - a “Stop” button in every alert;
  - thresholds work exactly, without hidden margins.
- Alerts come back after a phone restart.
- Exact alarms on Android 13+ without asking for a permission.
- Fixes: Xiaomi HyperOS no longer hides the ongoing notification after unlocking,
  and unlock detection works on Pixel, GrapheneOS and LineageOS.
- Warnings in the app when the alert channel is off or Data Saver blocks background checks.
- The release build is shrunk with R8 to about 1.4 MB.

## 1.0 – 2026-11-26

First version, not published:

- alerts in USD, EUR or PLN;
- real-time checks (Binance WebSocket) or periodic checks;
- ongoing notification;
- permission wizard;
- Polish and English;
- system, light or dark theme.

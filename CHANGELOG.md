# Changelog

Detailed notes for every test build (in Polish): [docs/pl/CHANGELOG.md](docs/pl/CHANGELOG.md).

## 1.1.9 – 2026-11-30

First public release. Changes since 1.0, made in test builds 1.1–1.1.9:

- 14 currencies instead of 3, with the default one based on the phone's country.
  Changing the currency converts your minimum and maximum.
- 12 languages instead of 2.
- Periodic checks from every minute to once a week, every 5 minutes by default.
  The real-time mode is marked as not recommended because of battery and data use.
- The persistent notification runs as a foreground service in every mode and shows
  the time of the last and next check.
- New options: check the price on every unlock, and hide the price while it is
  between your minimum and maximum.
- Alerts:
  - the notification title shows whether the price is below, above or within your range;
  - an alert in the list changes to “back above your minimum” or “dropped … again”;
  - follow-up alerts after dismissal, at most every 30 minutes;
  - a “Stop” button in every alert;
  - thresholds work exactly, without hidden margins.
- Alerts come back after a phone restart.
- Exact alarms on Android 13+ without asking for a permission.
- Fixes: Xiaomi HyperOS no longer hides the persistent notification after unlocking,
  and unlock detection works on Pixel, GrapheneOS and LineageOS.
- Warnings in the app when the alert channel is off or Data Saver blocks background checks.
- The release build is shrunk with R8 to about 1.4 MB.

## 1.0 – 2026-11-26

First version, not published:

- alerts in USD, EUR or PLN;
- real-time checks (Binance WebSocket) or periodic checks;
- persistent notification;
- permission wizard;
- Polish and English;
- system, light or dark theme.

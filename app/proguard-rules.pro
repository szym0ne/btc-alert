# R8 rules for the release build (isMinifyEnabled = true in app/build.gradle.kts).
#
# None are needed so far:
# - JSON is read by org.json (part of Android), without reflection;
# - R8 keeps enum names stored in settings (e.g. the rate source), because name()
#   returns the original text;
# - OkHttp, coroutines and Compose have their own rules in their libraries;
# - services, receivers and activities from AndroidManifest.xml are kept automatically.
#
# If something stops working in the release build because of removed code, add a -keep rule here.

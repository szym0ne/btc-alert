# Reguły R8 dla wersji release (isMinifyEnabled = true w app/build.gradle.kts).
#
# Na razie żadne nie są potrzebne:
# - JSON jest czytany przez org.json (część Androida), bez refleksji;
# - nazwy enumów zapisane w ustawieniach (np. źródło kursu) R8 zachowuje, bo name()
#   zwraca oryginalny tekst;
# - OkHttp, coroutines i Compose mają własne reguły w swoich bibliotekach;
# - usługi, odbiorniki i aktywności z AndroidManifest.xml są zachowywane automatycznie.
#
# Jeśli w wersji release coś przestanie działać przez wycięty kod, dopisz tu regułę -keep.

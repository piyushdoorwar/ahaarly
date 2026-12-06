# The Anthropic SDK supplies its own Jackson and Kotlin reflection keep rules (R-02).
# OpenTelemetry ships the generated span classes. The AutoValue processor annotation is
# compile-time only and is not required on Android.
-dontwarn com.google.auto.value.AutoValue

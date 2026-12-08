# The Anthropic SDK supplies its own Jackson and Kotlin reflection keep rules (R-02).
# OpenTelemetry ships the generated span classes. The AutoValue processor annotation is
# compile-time only and is not required on Android.
-dontwarn com.google.auto.value.AutoValue

# firebase-components 16.1.0 (transitive via play-services-code-scanner) omits `<init>();`
# on ComponentRegistrar, causing R8 full mode to strip ML Kit registrar constructors.
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    <init>();
    public java.util.List getComponents();
}

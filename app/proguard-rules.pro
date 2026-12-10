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

# OB-06c: keep class and method names so crash and error frames in telemetry are readable.
# The source is public, so obfuscation hides nothing. Shrinking and optimisation still run;
# the release attaches mapping.txt to decode line numbers changed by inlining.
-dontobfuscate
# OB-06c: keep each exception class distinct. Without this R8 merges look-alike classes
# (all Anthropic HTTP errors became ConflictException), so telemetry named the wrong class.
-keepnames class * extends java.lang.Throwable

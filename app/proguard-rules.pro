# kotlinx.serialization / Room / Health Connect ship their own consumer rules.
# Keep stack traces readable in release crash reports.
-keepattributes SourceFile,LineNumberTable

# The Google code scanner (ML Kit) looks up its classes at runtime; R8 full mode removes parts it needs and
# GmsBarcodeScanning.getClient() then crashes with a NullPointerException. Only shows up in release builds.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }

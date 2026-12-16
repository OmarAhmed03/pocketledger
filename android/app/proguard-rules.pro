# PocketLedger release rules. JSON is manual (org.json), no reflection-based
# serialization. Keep ML Kit entry points; everything else can shrink.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

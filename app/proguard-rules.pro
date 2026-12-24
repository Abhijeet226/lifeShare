# ==============================================================================
# LifeShare Production ProGuard / R8 Rules
# Healthcare & Emergency Blood Banking Platform
# ==============================================================================

# Preserve source file names and line numbers for actionable crash stack traces
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# ------------------------------------------------------------------------------
# 1. GSON Serialization & Deserialization Model Keep Rules
# CRITICAL: Prevent R8 from obfuscating/stripping model fields matching backend JSON
# ------------------------------------------------------------------------------
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
    @com.google.gson.annotations.Expose <fields>;
}

-keep class com.example.abhijeet.bloodbank.data.model.** { *; }
-keepclassmembers class com.example.abhijeet.bloodbank.data.model.** { *; }

# Prevent Gson reflection warnings
-keepattributes Signature
-keepclassmembers enum * { *; }

# ------------------------------------------------------------------------------
# 2. OkHttp3 & Network Interceptors
# ------------------------------------------------------------------------------
-keepattributes Signature
-keepattributes *Annotation*
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**

# ------------------------------------------------------------------------------
# 3. Kotlin Coroutines & Serialization
# ------------------------------------------------------------------------------
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory { *; }
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler { *; }
-keepclassmembernames class kotlinx.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.**

# ------------------------------------------------------------------------------
# 4. OpenStreetMap Android (OSMDroid)
# ------------------------------------------------------------------------------
-keep class org.osmdroid.** { *; }
-keepclassmembers class org.osmdroid.** { *; }
-dontwarn org.osmdroid.**

# ------------------------------------------------------------------------------
# 5. ZXing QR Code Core & Embedded Barcode Scanner
# ------------------------------------------------------------------------------
-keep class com.google.zxing.** { *; }
-keep class com.journeyapps.barcodescanner.** { *; }
-dontwarn com.google.zxing.**
-dontwarn com.journeyapps.barcodescanner.**

# ------------------------------------------------------------------------------
# 6. Google Play Services & Firebase Messaging
# ------------------------------------------------------------------------------
-keep class com.google.android.gms.location.** { *; }
-keep class com.google.firebase.messaging.** { *; }
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**

# ------------------------------------------------------------------------------
# 7. AndroidX Biometric & Jetpack DataStore
# ------------------------------------------------------------------------------
-keep class androidx.biometric.** { *; }
-keep class androidx.datastore.** { *; }

# ------------------------------------------------------------------------------
# 8. Jetpack Compose Rules
# ------------------------------------------------------------------------------
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**

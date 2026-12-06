# Add project specific ProGuard rules here.
-keepattributes Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# Kotlin / Coroutines
-dontwarn kotlinx.coroutines.**
-keepclassmembers class kotlinx.coroutines.** { *; }

# Keep domain & serialization models if needed
-keep class com.example.domain.model.** { *; }

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

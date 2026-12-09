# --- Spotify App Remote: uses Gson mapper (Jackson mapper is optional and not bundled) ---
-dontwarn com.fasterxml.jackson.databind.**
-dontwarn com.spotify.base.annotations.**
-keep class com.spotify.protocol.types.** { *; }
-keep class com.spotify.protocol.mappers.gson.** { *; }
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod

# --- kotlinx.serialization ---
-keepclassmembers @kotlinx.serialization.Serializable class ** { *** Companion; }
-keepclasseswithmembers class ** { kotlinx.serialization.KSerializer serializer(...); }

# --- Retrofit interfaces ---
-keep,allowobfuscation interface * { @retrofit2.http.* <methods>; }
-dontwarn retrofit2.**
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

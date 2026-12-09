# --- Spotify App Remote SDK 0.8.0 (packaged by :app; these rules travel with :data:spotify) ---
# Protocol value types are (de)serialized reflectively by the SDK's Gson mapper.
-keep class com.spotify.protocol.types.** { *; }
-keep class * implements com.spotify.protocol.types.Item { *; }
-keep class com.spotify.protocol.mappers.gson.** { *; }
-keep class com.spotify.android.appremote.internal.DebugSpotifyLocator
-keep class com.spotify.android.appremote.internal.ReleaseSpotifyLocator
-keep class com.spotify.android.appremote.api.ConnectionParams$Builder { *; }
# Exceptions are matched by type in SpotifyFailure.classify.
-keep class com.spotify.android.appremote.api.error.** { *; }
-dontwarn com.spotify.android.appremote.api.ContentApi$ContentType
-dontwarn com.spotify.android.appremote.api.PlayerApi$StreamType
-dontwarn com.spotify.protocol.types.*
# Optional Jackson mapper is not bundled; the SDK uses Gson.
-dontwarn com.fasterxml.jackson.**

# --- Gson (used by the SDK mapper) ---
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-dontwarn sun.misc.**
-dontwarn com.spotify.base.annotations.**

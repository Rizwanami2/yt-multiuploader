# ==============================================================================
# ProGuard / R8 Rules — YT MultiUploader (Release Build Safety)
# ==============================================================================

# Preserve line numbers and source file names for readable crash stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve annotations, signatures, and generic types for Retrofit & Serialization
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations

# Explicit @Keep support
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Kotlinx Serialization: keep serializers & companion objects for all @Serializable DTOs
-keepclassmembers class kotlinx.serialization.json.** { *; }
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    *** write$Self(...);
}
-keepclassmembers class * extends kotlinx.serialization.internal.GeneratedSerializer { *; }

# Keep all YouTube Data API v3 DTOs, OAuth DTOs, Update DTOs, and Navigation keys
-keep class com.ytmultiuploader.app.data.remote.dto.** { *; }
-keep class com.ytmultiuploader.app.data.update.** { *; }
-keep class com.ytmultiuploader.app.domain.model.** { *; }
-keep class com.ytmultiuploader.app.ui.navigation.** { *; }

# Room entities and DAOs
-keep class com.ytmultiuploader.app.data.local.db.entity.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }

# Retrofit & OkHttp
-keepattributes Exceptions
-keep class retrofit2.** { *; }
-keep interface retrofit2.** { *; }
-keep class com.ytmultiuploader.app.data.remote.api.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**

# Keep Gson / Moshi reflection safety (in case transitive SDKs use them)
-keepattributes Signature
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Google Identity Services / Play Services Auth / Credential Manager
-keep class com.google.android.gms.auth.** { *; }
-keep class com.google.android.gms.common.api.Scope { *; }
-keep class androidx.credentials.** { *; }
-dontwarn com.google.android.gms.**

# WorkManager & Hilt Workers
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.ytmultiuploader.app.worker.** { *; }

# Strip verbose debug logs in release builds (never leak tokens or headers!)
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}

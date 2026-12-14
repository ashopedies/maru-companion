# Maru Release ProGuard / R8 Rules
# Preserves reflection-driven Firestore POJOs, Room entities/DAOs, Moshi/Retrofit models,
# ZXing scanner activity, and readable stack traces while enabling full R8 shrinking.

# Preserve stack trace metadata (usable with mapping.txt)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve annotations and generic signatures needed by Firestore, Room, Moshi, and Retrofit
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Keep classes explicitly marked with @androidx.annotation.Keep
-keep @androidx.annotation.Keep class * { *; }

# Firebase Firestore reflective document models (toObject / toObjects)
-keep @com.google.firebase.firestore.IgnoreExtraProperties class * {
    <init>(...);
    <fields>;
    <methods>;
}
-keepclassmembers class * {
    @com.google.firebase.firestore.DocumentId *;
    @com.google.firebase.firestore.PropertyName *;
    @com.google.firebase.firestore.ServerTimestamp *;
    @com.google.firebase.firestore.Exclude *;
}
-keep class com.example.domain.UserPreferences { *; }
-keep class com.example.domain.SavedCharacterDoc { *; }
-keep class com.example.domain.SimProfileDoc { *; }

# Room database & generated implementations
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase {
    <init>(...);
}

# Moshi / Retrofit reflection & codegen safety
-keep @com.squareup.moshi.JsonClass class * { *; }
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}
-keep class **JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
    public <init>(com.squareup.moshi.Moshi, java.lang.reflect.Type[]);
}
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

# ZXing barcode capture activity referenced via ScanOptions.setCaptureActivity(...)
-keep class com.example.ui.screens.BankCaptureActivity { *; }
-keep class com.journeyapps.barcodescanner.** { *; }

# Keep Kotlin Metadata only on classes that require reflective deserialization
-keep class kotlin.Metadata { *; }

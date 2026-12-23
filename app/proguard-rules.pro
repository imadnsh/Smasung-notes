# Preserve generic signatures, annotations, and stack trace line numbers
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# SamNotes AI models, Room entities & enums
-keep class com.example.ai.** { *; }
-keepclassmembers enum com.example.ai.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keep class com.example.data.db.** { *; }
-keepclassmembers enum com.example.data.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Room & SQLite
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }

# Firebase AI Logic & serialization reflection
-keep class com.google.firebase.ai.** { *; }
-keep interface com.google.firebase.ai.** { *; }
-keep class com.google.firebase.appcheck.** { *; }
-keep class com.google.android.recaptcha.** { *; }
-dontwarn com.google.android.recaptcha.**
-keep class androidx.datastore.** { *; }

# Keep kotlinx.serialization runtime metadata used by Firebase AI Logic
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Document suite & PDFBox-Android
-keep class com.example.data.docs.** { *; }
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn org.bouncycastle.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn com.gemalto.**


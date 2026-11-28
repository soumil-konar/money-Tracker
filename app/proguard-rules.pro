# Room internal tables and schemas
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
-keepclassmembers class com.moneytracker.app.data.db.** { *; }

# Data transfer models used in JSON parsing
-keepclassmembers class com.moneytracker.app.data.model.** { *; }
-keepclassmembers class com.moneytracker.app.ai.** { *; }

# Coroutines and SSL socket protocols
# (androidx.biometric ships its own consumer rules, so no blanket keep is needed.)
-keepclassmembers class * extends kotlinx.coroutines.** { *; }

# Strip verbose, debug, info and warning logs from release builds so ingestion details never
# reach logcat. Log.e is kept (messages carry no personal data) for crash diagnosis.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static boolean isLoggable(java.lang.String, int);
}

# Google AI Edge / Android AICore AIDL & Reflection interfaces
-dontwarn module-info
-keep class com.google.ai.edge.aicore.** { *; }
-keep interface com.google.ai.edge.aicore.** { *; }
-keep class com.google.android.apps.aicore.** { *; }
-keep interface com.google.android.apps.aicore.** { *; }
-keep class com.google.android.gms.internal.aicore.** { *; }
-keepclassmembers class * extends com.google.android.gms.internal.aicore.zzex {
  <fields>;
}

# Koin WorkManager: preserve Worker (Context, WorkerParameters) constructors
-keepclassmembers class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

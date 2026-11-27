# serialization / models
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keep class ua.outage.volyn.data.remote.** { *; }
-keep class ua.outage.volyn.data.local.entities.** { *; }
-keep class ua.outage.volyn.domain.model.** { *; }
-keep class kotlinx.serialization.** { *; }
-keep,includedescriptorclasses class ua.outage.volyn.**$$serializer { *; }

# Room
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# Koin / DI
-keep class org.koin.** { *; }
-dontwarn org.koin.**

# WorkManager custom WorkerFactory
-keep class ua.outage.volyn.worker.** { *; }
-keep class androidx.work.** { *; }
-dontwarn androidx.work.**

# Glance / AppWidget receivers
-keep class ua.outage.volyn.widget.** { *; }
-keep class androidx.glance.** { *; }
-dontwarn androidx.glance.**

# Kotlin coroutines
-dontwarn kotlinx.coroutines.**

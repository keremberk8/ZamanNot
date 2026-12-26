# ZamanNot R8 / ProGuard rules
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Keep Android entry points and background components
-keep class com.zamannot.app.ZamanNotApplication { *; }
-keep class com.zamannot.app.MainActivity { *; }
-keep class com.zamannot.app.service.** { *; }
-keep class com.zamannot.app.widget.** { *; }

# Keep Room entities, DAOs, database and generated _Impl classes
-keep class com.zamannot.app.data.db.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class **_Impl { *; }

# Keep domain models & JSON serialization metadata
-keep class com.zamannot.app.domain.** { *; }
-keepclassmembers class kotlinx.serialization.json.** { *; }

# Optional TLS/crypto provider warnings from OkHttp
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

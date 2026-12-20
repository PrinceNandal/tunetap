# kotlinx.serialization: keep generated serializers for our DTOs.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class org.tunetap.** {
    *** Companion;
}
-keepclasseswithmembers class org.tunetap.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Shizuku: newProcess is private and called reflectively (PhoneAudioAccess).
-keep class rikka.shizuku.Shizuku { *** newProcess(...); }
-keep class rikka.shizuku.ShizukuRemoteProcess { *; }

# kotlinx.serialization: keep generated serializers for our DTOs.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class org.tunetap.** {
    *** Companion;
}
-keepclasseswithmembers class org.tunetap.** {
    kotlinx.serialization.KSerializer serializer(...);
}

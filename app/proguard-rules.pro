# Keep kotlinx.serialization classes for R8 minification
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class com.seansun.shentiejingsuan.** {
    *;
}
-keep @kotlinx.serialization.Serializable class com.seansun.shentiejingsuan.** { *; }
-keepclassmembers class com.seansun.shentiejingsuan.**$$serializer { *; }
-keepclassmembers class com.seansun.shentiejingsuan.**$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}

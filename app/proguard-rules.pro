# Keep JNI native bridge methods and class intact
-keep class dev.margbug.mydouyin.core.CoreBridge { *; }

# Keep kotlinx.serialization models & serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class dev.margbug.mydouyin.data.model.** { *; }
-keepclassmembers class dev.margbug.mydouyin.data.model.** { *; }

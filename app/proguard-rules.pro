# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.watchwatcher.app.**$$serializer { *; }
-keepclassmembers class com.watchwatcher.app.** { *** Companion; }
-keepclasseswithmembers class com.watchwatcher.app.** { kotlinx.serialization.KSerializer serializer(...); }

# jsoup optional re2j dependency
-dontwarn com.google.re2j.**
# OkHttp platform adapters
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

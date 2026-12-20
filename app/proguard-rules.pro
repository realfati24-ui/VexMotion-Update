# Jejak crash yang terbaca: nomor baris dipertahankan, nama berkas disamarkan.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization (aturan resmi): kelas @Serializable milik VEXMOTION dan serializer-nya.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.vexmotion.**$$serializer { *; }
-keepclassmembers class com.vexmotion.** { *** Companion; }
-keepclasseswithmembers class com.vexmotion.** { kotlinx.serialization.KSerializer serializer(...); }

# Room, Hilt, dan Compose membawa aturan konsumen sendiri.
-dontwarn javax.annotation.**

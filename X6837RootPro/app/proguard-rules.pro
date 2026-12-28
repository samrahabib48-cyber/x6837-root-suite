# Keep Compose annotations and Kotlin metadata safe for R8
-keepattributes *Annotation*
-keepattributes Signature,InnerClasses,EnclosingMethod
-keep class kotlin.Metadata { *; }
-dontwarn kotlin.**
-dontwarn kotlinx.**

# Keep MainActivity & FileProvider
-keep class com.x6837.rootpro.MainActivity { *; }
-keep class com.x6837.rootpro.MainViewModel { *; }
-keep class androidx.core.content.FileProvider { *; }

# Regras do R8 para o release.
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers @kotlinx.serialization.Serializable class ** { *** Companion; *; }
-keepclasseswithmembers class ** { kotlinx.serialization.KSerializer serializer(...); }
# PdfBox-Android (fontes e recursos carregados por reflexão)
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn com.gemalto.jp2.**
# Ponte JavaScript do extrator de artigos (WebView)
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }

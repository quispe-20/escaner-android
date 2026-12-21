# Librerías con JNI, reflexión o recursos internos: se conservan completas.
-keep class org.opencv.** { *; }
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
-keep class com.tom_roush.** { *; }
-keep class com.google.zxing.** { *; }
-keep class net.zetetic.** { *; }
-dontwarn com.tom_roush.**
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-dontwarn javax.annotation.**
-dontwarn org.slf4j.**
# Mensajes de error legibles en los informes de fallos.
-keepattributes SourceFile,LineNumberTable

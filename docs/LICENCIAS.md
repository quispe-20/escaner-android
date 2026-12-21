# Dependencias y licencias

| Dependencia | Versión | Uso | Licencia |
|---|---|---|---|
| OpenCV (`org.opencv:opencv`) | 4.12.0 | Bordes, perspectiva, filtros | Apache 2.0 |
| Tesseract4Android (`cz.adaptech.tesseract4android`) | 4.9.0 | OCR (Tesseract 5 + Leptonica) | Apache 2.0 (Leptonica: BSD-2) |
| tessdata_fast (spa, eng) | main | Modelos OCR | Apache 2.0 |
| PdfBox-Android (`com.tom-roush:pdfbox-android`) | 2.0.27.0 | Crear, editar, cifrar y comprimir PDF | Apache 2.0 |
| ZXing core | 3.5.3 | Códigos QR y de barras | Apache 2.0 |
| AndroidX (Core, Lifecycle, Activity, Fragment, Navigation, Room, DataStore, CameraX, Biometric, DocumentFile, ExifInterface) | varias | Base de la app | Apache 2.0 |
| Jetpack Compose + Material 3 | BOM 2024.12.01 | Interfaz | Apache 2.0 |
| Hilt / Dagger | 2.53.1 | Inyección de dependencias | Apache 2.0 |
| Kotlin + Coroutines | 2.1.0 / 1.9.0 | Lenguaje | Apache 2.0 |
| Coil | 2.7.0 | Miniaturas | Apache 2.0 |
| SQLCipher for Android (`net.zetetic:sqlcipher-android`) | 4.6.1 | Cifrado de la base de datos | BSD (Community Edition) |
| WorkManager | 2.10.0 | Copia automática | Apache 2.0 |

Ninguna dependencia incluye publicidad, analítica ni pagos. El manifiesto elimina el permiso de Internet, y el flujo de CI falla si algún componente lo vuelve a añadir.

Descartadas: Google ML Kit (envía métricas de uso a Google), Apache POI (≈15 MB), SDK de nube de terceros.

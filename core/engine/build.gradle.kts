import java.net.URI

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "pe.ecop.escaner.engine"
    compileSdk = 35

    defaultConfig {
        minSdk = 29
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    androidResources {
        // Los modelos de Tesseract se copian tal cual; comprimirlos no ahorra y retrasa la copia.
        noCompress += "traineddata"
    }
}

/**
 * Descarga los modelos OCR (tessdata_fast, licencia Apache 2.0) de español e inglés
 * si no están en assets. Se ejecuta antes de compilar, en CI y en Android Studio.
 */
val downloadTessdata by tasks.registering {
    val dir = file("src/main/assets/tessdata")
    val langs = listOf("spa", "eng", "osd")
    outputs.dir(dir)
    doLast {
        dir.mkdirs()
        langs.forEach { lang ->
            val target = File(dir, "$lang.traineddata")
            if (!target.exists() || target.length() < 100_000) {
                val url = "https://github.com/tesseract-ocr/tessdata_fast/raw/main/$lang.traineddata"
                logger.lifecycle("Descargando $url")
                URI(url).toURL().openStream().use { input -> target.outputStream().use { input.copyTo(it) } }
            }
        }
    }
}
tasks.named("preBuild") { dependsOn(downloadTessdata) }

dependencies {
    implementation(project(":core:domain"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.exifinterface)
    api(libs.opencv)
    api(libs.pdfbox.android)
    api(libs.tesseract4android)
    api(libs.zxing.core)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.javax.inject)
    testImplementation(libs.junit)
}

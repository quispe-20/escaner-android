plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "pe.ecop.escaner"
    compileSdk = 35

    defaultConfig {
        // Identificador propio. Cambiarlo después de instalar obliga a reinstalar (se pierden los datos).
        applicationId = "pe.ecop.escaner"
        minSdk = 29
        targetSdk = 35
        versionCode = 3
        versionName = "1.1.0"
        // Solo ARM64: reduce el tamaño del APK cuando entren OpenCV y los motores OCR.
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        // Clave fija incluida en el repositorio para versiones de desarrollo: así cada APK de
        // GitHub Actions se instala encima del anterior sin perder documentos.
        // NO usar para distribuir públicamente; la versión release tendrá su propia clave privada.
        create("compartida") {
            storeFile = rootProject.file("keystore/compartida-debug.jks")
            storePassword = "android"
            keyAlias = "escaner"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("compartida")
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
        }
        release {
            // R8 reduce Compose e iconos; OpenCV, Tesseract, PdfBox y ZXing se conservan completos
            // (usan JNI y reflexión) mediante proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Temporal hasta crear la clave release privada (Fase 7).
            signingConfig = signingConfigs.getByName("compartida")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":core:ui"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.core)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.coil.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.work)

    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}

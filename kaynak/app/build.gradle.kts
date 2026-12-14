import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "tr.akillikumanda"
    compileSdk = 35

    defaultConfig {
        applicationId = "tr.akillikumanda"
        minSdk = 24
        targetSdk = 35
        versionCode = 4
        versionName = "1.2.1"
    }

    // İmza bilgileri kaynak/keystore.properties dosyasından okunur (depoya girmez).
    // Dosya yoksa Android'in hata ayıklama anahtarıyla imzalanır.
    val signProps = Properties().apply {
        rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
    }
    signingConfigs {
        if (signProps.getProperty("storeFile") != null) create("tv") {
            storeFile = file(signProps.getProperty("storeFile"))
            storePassword = signProps.getProperty("storePassword")
            keyAlias = signProps.getProperty("keyAlias")
            keyPassword = signProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("tv") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // Telefonla okutulacak QR kodu için (Video Yakala'da da kullanılan çekirdek kütüphane)
    implementation("com.google.zxing:core:3.5.3")
}

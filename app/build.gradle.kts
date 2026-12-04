import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Eigener Signaturschlüssel (angelegt mit signing/create-key.ps1). Liegt nur auf diesem PC.
val signingProps = rootProject.file("signing/keystore.properties")
val releaseSigning: Properties? = signingProps.takeIf { it.exists() }?.let { f ->
    Properties().apply { f.reader(Charsets.UTF_8).use { load(it) } }
}

android {
    namespace = "de.eh.kalo"
    compileSdk = 37

    defaultConfig {
        applicationId = "de.eh.kalo"
        minSdk = 28
        targetSdk = 37
        versionCode = 2
        versionName = "0.2.0"
    }

    signingConfigs {
        if (releaseSigning != null) {
            create("release") {
                storeFile = rootProject.file("signing/" + releaseSigning.getProperty("storeFile"))
                storePassword = releaseSigning.getProperty("storePassword")
                keyAlias = releaseSigning.getProperty("keyAlias")
                keyPassword = releaseSigning.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Ohne signing/keystore.properties entsteht eine unsignierte APK (nicht installierbar).
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")

    // Weg 1: direkte Anbindung an die Google-Kalender-API (Anmeldung über Google Play-Dienste)
    implementation("com.google.android.gms:play-services-auth:22.0.0")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    // Echte org.json-Implementierung für Unit-Tests (die android.jar enthält nur Platzhalter).
    testImplementation("org.json:json:20250517")
}

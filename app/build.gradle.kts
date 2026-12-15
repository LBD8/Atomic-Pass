plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "local.atomicpass"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "local.atomicpass"
        minSdk = 34
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = false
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

dependencies {
    implementation(project(":core:crypto"))
    implementation(platform(libs.androidx.compose.bom))
    implementation("androidx.navigation:navigation-compose:${libs.versions.navigation.get()}")
    implementation(libs.material.icons.extended)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)

    // DataStore (ajustes no secretos)
    implementation(libs.androidx.datastore.preferences)

    // Biometría
    implementation(libs.androidx.biometric)

    // SQLCipher para Android (base de datos cifrada)
    implementation("net.zetetic:sqlcipher-android:${libs.versions.sqlcipher.get()}")
    implementation("androidx.sqlite:sqlite-android:${libs.versions.sqliteAndroid.get()}")

    // TOTP: escáner QR local (sin servicios de red)
    implementation(libs.zxing.core)

    // Cámara (fase 4): vista previa y análisis de QR.
    // Se excluye camera-video (grabación, no se usa): arrastra media3 y su
    // permiso ACCESS_NETWORK_STATE, innecesario en una app sin red.
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view) {
        exclude(group = "androidx.camera", module = "camera-video")
        exclude(group = "androidx.media3")
    }

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
}

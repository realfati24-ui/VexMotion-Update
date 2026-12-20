import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Kunci penandatanganan dibaca dari keystore.properties (lokal) atau variabel lingkungan VEX_* (CI). Jangan pernah di-commit.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signing(prop: String, env: String): String? = keystoreProps.getProperty(prop) ?: System.getenv(env)

android {
    namespace = "com.vexmotion.app"
    defaultConfig {
        applicationId = "com.vexmotion.app"
        targetSdk = 35
        versionCode = (findProperty("vex.versionCode") as? String)?.toInt() ?: 1
        versionName = (findProperty("vex.versionName") as? String) ?: "0.0.0"
    }
    buildFeatures { compose = true }

    signingConfigs {
        create("release") {
            signing("storeFile", "VEX_KEYSTORE_FILE")?.let { storeFile = rootProject.file(it) }
            storePassword = signing("storePassword", "VEX_KEYSTORE_PASSWORD")
            keyAlias = signing("keyAlias", "VEX_KEY_ALIAS")
            keyPassword = signing("keyPassword", "VEX_KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug" // bisa dipasang berdampingan dengan versi rilis
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val rel = signingConfigs.getByName("release")
            if (rel.storeFile != null) {
                signingConfig = rel
            } else {
                logger.warn("VEXMOTION: keystore belum diatur, APK release TIDAK ditandatangani dan tidak bisa dipasang. Lihat docs/RELEASE.md.")
            }
        }
    }

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
}

dependencies {
    implementation(project(":editor"))
    implementation(project(":project"))
    implementation(project(":export"))
    implementation(project(":media"))
    implementation(project(":ui-components"))
    implementation(project(":core"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.androidx.navigation.compose)
    ksp(libs.hilt.compiler)
}

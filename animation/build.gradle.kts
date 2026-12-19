plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.vexmotion.animation"
}

dependencies {
    implementation(project(":core"))
}

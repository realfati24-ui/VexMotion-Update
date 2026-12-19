plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.vexmotion.media"
}

dependencies {
    implementation(project(":core"))
}

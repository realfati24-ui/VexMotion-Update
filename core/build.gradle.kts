plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.vexmotion.core"
}

dependencies {
    implementation(project(":core"))
    api(libs.coroutines.android)
    testImplementation(libs.junit)
}

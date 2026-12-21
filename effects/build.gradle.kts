plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.vexmotion.effects"
}

dependencies {
    implementation(project(":core"))
    api(project(":animation"))
    implementation(libs.serialization.json)

    testImplementation(libs.junit)
}

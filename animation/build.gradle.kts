plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
}

android { namespace = "com.vexmotion.animation" }

dependencies {
    implementation(project(":core"))
    implementation(libs.serialization.json)

    testImplementation(libs.junit)
}

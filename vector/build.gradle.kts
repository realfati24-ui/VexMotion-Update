plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
}

android { namespace = "com.vexmotion.vector" }

dependencies {
    implementation(libs.serialization.json)

    testImplementation(libs.junit)
}

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android { namespace = "com.vexmotion.timeline" }

dependencies {
    implementation(project(":animation"))
    implementation(project(":vector"))
    implementation(project(":text"))
    implementation(project(":effects"))
    implementation(project(":project"))
    implementation(project(":core"))

    testImplementation(libs.junit)
}

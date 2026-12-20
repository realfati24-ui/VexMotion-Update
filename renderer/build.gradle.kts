plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android { namespace = "com.vexmotion.renderer" }

dependencies {
    implementation(project(":effects"))
    implementation(project(":animation"))
    implementation(project(":vector"))
    implementation(project(":text"))
    implementation(project(":media"))
    implementation(project(":core"))
}

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.vexmotion.export"
}

dependencies {
    implementation(project(":renderer"))
    implementation(project(":audio"))
    implementation(project(":media"))
    implementation(project(":core"))
}

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)$
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.vexmotion.editor"
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":timeline"))
    implementation(project(":renderer"))
    implementation(project(":effects"))
    implementation(project(":animation"))
    implementation(project(":media"))
    implementation(project(":audio"))
    implementation(project(":ui-components"))
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
}

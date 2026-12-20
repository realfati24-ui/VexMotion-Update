plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.vexmotion.editor"
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":timeline"))
    implementation(project(":project"))
    implementation(project(":renderer"))
    implementation(project(":effects"))
    implementation(project(":animation"))
    implementation(project(":vector"))
    implementation(project(":text"))
    implementation(project(":media"))
    implementation(project(":audio"))
    implementation(project(":ui-components"))
    implementation(project(":core"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)
}

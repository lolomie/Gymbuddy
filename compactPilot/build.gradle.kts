plugins { id("com.android.application") }
val syntheticLab = providers.gradleProperty("compactPilotSynthetic").orNull == "true"
android {
    namespace = "de.gymos.compactpilot"
    compileSdk = 36
    defaultConfig {
        applicationId = "de.gymos.compactpilot"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "diagnostic"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { buildConfig = true }
    defaultConfig { buildConfigField("boolean", "SYNTHETIC_LAB", syntheticLab.toString()) }
    if (syntheticLab) packaging { jniLibs { excludes += "**/*.so" } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
java { toolchain { languageVersion.set(JavaLanguageVersion.of(21)) } }
// No release variant. Never linked into the normal GYM.OS application.
androidComponents { beforeVariants(selector().withBuildType("release")) { it.enable = false } }
dependencies {
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.13.1")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}

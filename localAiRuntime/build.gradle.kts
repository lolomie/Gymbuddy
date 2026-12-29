plugins { id("com.android.library") }

android {
    namespace = "de.gymos.deviceai"
    compileSdk = 36
    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Java-only, behind a runtime-only dependency in :app. Never expose the newer
    // Kotlin metadata from this SDK on the app's Kotlin/Hilt compile classpath.
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.20.0")
}

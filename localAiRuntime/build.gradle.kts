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

// This AAR version was published as Java 21 bytecode. Compile only the optional
// service with JDK 21, but emit Java 17 app-compatible bytecode. No global
// Gradle/AGP/Kotlin changes and no Java 21 requirement for the standard APK.
java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

dependencies {
    // Java-only, behind a runtime-only dependency in :app. Never expose the newer
    // Kotlin metadata from this SDK on the app's Kotlin/Hilt compile classpath.
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.13.1")
    testImplementation("junit:junit:4.13.2")
}

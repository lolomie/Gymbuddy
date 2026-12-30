import java.net.URI
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
}

val withLocalAi = providers.gradleProperty("localAiRuntime").orNull == "true"
val withAppearancePreview = providers.gradleProperty("appearancePreview").orNull == "true"
// Translation QA resources enter only deliberately requested debug builds.
val withLocalePilot = providers.gradleProperty("localePilot").orNull == "true"
val withOnlineKnowledgePreview = providers.gradleProperty("onlineKnowledgePreview").orNull == "true"
val withCrewContract = providers.gradleProperty("crewContractTest").orNull == "true"
val crewUrl = providers.gradleProperty("crewUrl").orNull.orEmpty()
require(!withCrewContract || crewUrl == "https://127.0.0.1:8443/v1")
require(crewUrl.isEmpty() || crewUrl.matches(Regex("https://[a-zA-Z0-9.-]+(:[0-9]+)?/v1")))
val withPush = providers.gradleProperty("crewPush").orNull=="true"
require(!withPush || crewUrl.isNotEmpty())
val localConfig = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
val coachUrl = localConfig.getProperty("coachUrl", "").trim()
require(localConfig.getProperty("coachAppSecret", "").isBlank()) {
    "coachAppSecret aus local.properties entfernen. Persönlichen Testzugang in der App erzeugen."
}
val coachConfigured = coachUrl.isNotEmpty()
require(!withCrewContract || (!coachConfigured && !withPush && !withLocalAi && !withLocalePilot && !withOnlineKnowledgePreview && !withAppearancePreview)) {
    "CREW contract test is isolated from cloud coach, push and native inference."
}
if (coachConfigured) {
    val uri = runCatching { URI(coachUrl) }.getOrNull()
    require(uri?.scheme == "https" && uri.host != null && uri.userInfo == null &&
        uri.rawQuery == null && uri.rawFragment == null && uri.port in listOf(-1, 443)) {
        "coachUrl muss eine HTTPS-Endpunkt-URL ohne Zugangsdaten, Query oder Fragment sein."
    }
}

fun javaString(value: String) = buildString {
    append('"')
    for (ch in value) {
        if (ch == '\\' || ch == '"') append('\\')
        append(ch)
    }
    append('"')
}

android {
    sourceSets["debug"].java.srcDir(if (withPush) "src/withPush/java" else "src/noPush/java")
    if (withLocalePilot) sourceSets["debug"].res.srcDir("src/localePilot/res")
    if (crewUrl.isNotEmpty()) sourceSets["debug"].res.srcDir("src/crew/res")
    sourceSets["release"].java.srcDir("src/noPush/java")
    if (withPush) {
        sourceSets["debug"].manifest.srcFile("src/withPush/AndroidManifest.xml")
    } else if (crewUrl.isNotEmpty()) sourceSets["debug"].manifest.srcFile("src/crew/AndroidManifest.xml")
    else if (coachConfigured) sourceSets["debug"].manifest.srcFile("src/onlineCoach/AndroidManifest.xml")
    buildTypes {
        getByName("debug") {
            buildConfigField("String", "CREW_URL", javaString(crewUrl))
            buildConfigField("boolean", "CREW_CONTRACT_TEST", withCrewContract.toString())
            buildConfigField("String", "COACH_URL", javaString(coachUrl))
            buildConfigField("boolean", "LOCALE_PILOT", withLocalePilot.toString())
            buildConfigField("boolean", "APPEARANCE_PREVIEW", withAppearancePreview.toString())
            buildConfigField("boolean", "ONLINE_KNOWLEDGE_PREVIEW", withOnlineKnowledgePreview.toString())
        }
        getByName("release") {
            buildConfigField("String", "CREW_URL", javaString(""))
            buildConfigField("boolean", "CREW_CONTRACT_TEST", "false")
            buildConfigField("String", "COACH_URL", javaString(""))
            buildConfigField("boolean", "LOCALE_PILOT", "false")
            buildConfigField("boolean", "APPEARANCE_PREVIEW", "false")
            buildConfigField("boolean", "ONLINE_KNOWLEDGE_PREVIEW", "false")
        }
    }
    namespace = "de.gymos"
    compileSdk = 36
    defaultConfig {
        applicationId = "de.gymos"
        buildConfigField("boolean", "LOCAL_AI_RUNTIME", withLocalAi.toString())
        minSdk = 26
        targetSdk = 35
        versionCode = 25
        versionName = "5.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    if (withLocalAi) runtimeOnly(project(":localAiRuntime"))
    if (withPush) debugImplementation("com.google.firebase:firebase-messaging:24.1.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    val bom = platform("androidx.compose:compose-bom:2025.05.01")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.exifinterface:exifinterface:1.4.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    ksp("androidx.room:room-compiler:2.7.1")
    implementation("com.google.dagger:hilt-android:2.56.2")
    ksp("com.google.dagger:hilt-compiler:2.56.2")
    implementation("androidx.health.connect:connect-client:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(bom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

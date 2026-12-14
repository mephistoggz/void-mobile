import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Optional release key: signing/signing.properties with storeFile, storePassword, keyAlias, keyPassword.
val signingFile = rootProject.file("signing/signing.properties")
val signingProps = Properties().apply { if (signingFile.exists()) signingFile.inputStream().use { load(it) } }

val translationPreview = providers.gradleProperty("translationPreview").orNull == "true"
val arm64Only = translationPreview || providers.gradleProperty("arm64Only").orNull == "true"

android {
    namespace = "app.nocturne"
    compileSdk = 35

    defaultConfig {
        applicationId = if (translationPreview) "app.nocturne.translationpreview" else "app.mephware.voidmusic"
        if (arm64Only) ndk.abiFilters.add("arm64-v8a")
        minSdk = 26
        targetSdk = 35
        versionCode = 10
        versionName = if (translationPreview) "1.4.0-preview.1" else "1.4.0"
        // Where the app looks for a newer version: a small file that names it and the address of its APK.
        buildConfigField(
            "String", "UPDATE_URL",
            if (translationPreview) "\"\"" else "\"https://raw.githubusercontent.com/mephistoggz/void-mobile/main/updates.json\"",
        )
    }
    signingConfigs {
        if (signingFile.exists()) {
            create("release") {
                storeFile = rootProject.file("signing/" + signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        release {
            // Shrinking only drops unused icons; see proguard-rules.pro.
            isMinifyEnabled = true
            proguardFiles("proguard-rules.pro")
            signingConfig = if (translationPreview) signingConfigs.getByName("debug") else signingConfigs.findByName("release")
        }
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    packaging {
        if (arm64Only) jniLibs.useLegacyPackaging = true
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES", "META-INF/*.kotlin_module")
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
    lint { checkReleaseBuilds = false; abortOnError = false }
}

tasks.withType<Test>().configureEach {
    // Live network checks only run when asked for: ./gradlew test -Plive
    systemProperty("nocturne.live", if (project.hasProperty("live")) "1" else "")
    // Screenshots of every screen, written to app/build/shots: ./gradlew testDebugUnitTest -Pshots
    systemProperty("nocturne.shots", if (project.hasProperty("shots")) "1" else "")
    // A folder of raw songs to try transitions on, for listening to the result: ./gradlew testDebugUnitTest -Plab=/path
    systemProperty("nocturne.lab", (project.findProperty("lab") as String?) ?: "")
    systemProperty("nocturne.pairs", (project.findProperty("pairs") as String?) ?: "")
    systemProperty("roborazzi.test.record", "true")
    systemProperty("robolectric.graphicsMode", "NATIVE")
    systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
    systemProperty("robolectric.dependency.repo.id", "central-mirror")
    maxHeapSize = "3g"
    testLogging { showStandardStreams = true }
}

dependencies {
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("com.google.mlkit:language-id:17.0.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")

    val composeBom = platform("androidx.compose:compose-bom:2025.04.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.6.1")
    implementation("androidx.media3:media3-session:1.6.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.6.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("sh.calvin.reorderable:reorderable:2.4.3")
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.32.2")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.32.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}

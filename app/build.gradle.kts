import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("androidx.baselineprofile")
}

android {
    namespace = "com.moneytracker.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.moneytracker.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.2.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
    }

    // Release signing comes from a gitignored keystore.properties in the repo root, or from
    // environment variables in CI. Without either, release builds are left unsigned rather
    // than falling back to the public debug key.
    val keystoreProps = Properties()
    val keystorePropsFile = rootProject.file("keystore.properties")
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { stream -> keystoreProps.load(stream) }
    }
    fun signingValue(propKey: String, envKey: String): String? =
        (keystoreProps.getProperty(propKey) ?: System.getenv(envKey))?.takeIf { it.isNotBlank() }
    val releaseStoreFile = signingValue("storeFile", "MT_KEYSTORE_PATH")
    val releaseStorePassword = signingValue("storePassword", "MT_KEYSTORE_PASSWORD")
    val releaseKeyAlias = signingValue("keyAlias", "MT_KEY_ALIAS")
    val releaseKeyPassword = signingValue("keyPassword", "MT_KEY_PASSWORD")
    val hasReleaseSigning = listOf(releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword)
        .all { it != null }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // -Pmt.debugSignRelease=true is an explicit opt-in for Baseline Profile and benchmark
            // runs on an emulator, which need an installable release-like APK. Never use it for
            // APKs you distribute.
            signingConfig = when {
                hasReleaseSigning -> signingConfigs.getByName("release")
                project.hasProperty("mt.debugSignRelease") -> signingConfigs.getByName("debug")
                else -> null
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("playStore") {
            dimension = "distribution"
            buildConfigField("Boolean", "SMS_INGESTION_ENABLED", "false")
        }
        create("sideload") {
            dimension = "distribution"
            buildConfigField("Boolean", "SMS_INGESTION_ENABLED", "true")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        // Known issues live in lint-baseline.xml (created by the "Lint Baseline" workflow). Once that
        // file exists, lint fails the build on any NEW error; until then it only reports.
        // The baseline is only configured when the file exists: pointing lint at a missing file makes
        // it create the file and fail the build. The workflow passes -Pmt.recordLintBaseline to do that.
        val lintBaselineFile = file("lint-baseline.xml")
        val recordingBaseline = project.hasProperty("mt.recordLintBaseline")
        if (lintBaselineFile.exists() || recordingBaseline) baseline = lintBaselineFile
        abortOnError = lintBaselineFile.exists() && !recordingBaseline
        checkReleaseBuilds = false
    }
}

baselineProfile {
    // Saves generated profiles into src/main/generated/baselineProfiles
    saveInSrc = true
    automaticGenerationDuringBuild = false
    // One profile for both flavors (they share almost all code): src/main/generated/baselineProfiles
    mergeIntoMain = true
}

dependencies {
    baselineProfile(project(":baselineprofile"))

    implementation(project(":core:model"))
    implementation(project(":core:parser"))
    implementation(project(":core:database"))
    implementation(project(":core:ai"))

    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.navigation:navigation-compose:2.8.2")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    implementation("androidx.room:room-paging:2.6.1")
    implementation("androidx.paging:paging-runtime-ktx:3.3.2")
    implementation("androidx.paging:paging-compose:3.3.2")
    implementation("androidx.fragment:fragment-ktx:1.8.4")
    implementation("androidx.biometric:biometric:1.2.0-alpha05")
    implementation("androidx.glance:glance-appwidget:1.1.0")
    implementation("androidx.glance:glance-material3:1.1.0")
    implementation("com.google.android.play:review-ktx:2.0.2")
    implementation("com.google.ai.edge.aicore:aicore:0.0.1-exp02")
    implementation("io.insert-koin:koin-android:3.5.6")
    implementation("io.insert-koin:koin-androidx-compose:3.5.6")
    implementation("io.insert-koin:koin-androidx-workmanager:3.5.6")

    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("org.json:json:20231013")
    testImplementation("org.xerial:sqlite-jdbc:3.46.0.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("app.cash.paparazzi")
}
android {
    namespace = "com.pocketledger"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.pocketledger"
        minSdk = 26
        targetSdk = 34
        versionCode = 7
        versionName = "0.3.0"
        manifestPlaceholders["appLabel"] = "My Companion"
        ndk {
            abiFilters += "arm64-v8a"
            // Emulators on CI are x86_64: gradle :app:connectedDebugAndroidTest -Pe2e
            if (project.hasProperty("e2e")) abiFilters += "x86_64"
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        create("release") {
            // Signing credentials come from environment variables (CI secrets)
            // or an untracked signing.properties next to this project.
            // Never commit a keystore or passwords. Without credentials the
            // release build falls back to the debug key (local testing only).
            val propsFile = rootProject.file("signing.properties")
            val props = Properties()
            if (propsFile.exists()) propsFile.inputStream().use { props.load(it) }
            fun cred(env: String, key: String) = System.getenv(env) ?: props.getProperty(key)
            val store = cred("KEYSTORE_PATH", "storeFile")
            if (store != null) {
                storeFile = file(store)
                storePassword = cred("KEYSTORE_PASSWORD", "storePassword")
                keyAlias = cred("KEY_ALIAS", "keyAlias")
                keyPassword = cred("KEY_PASSWORD", "keyPassword")
            }
        }
    }
    buildTypes {
        debug {
            // Test builds install next to the released app, with their own data.
            applicationIdSuffix = ".test"
            manifestPlaceholders["appLabel"] = "Companion Test"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (System.getenv("KEYSTORE_PATH") != null ||
                    rootProject.file("signing.properties").exists())
                signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true }
    lint {
        // False positives: bundled lint Kotlin (2.0) cannot read Kotlin 2.3 metadata,
        // so it infers Unit returns for remember { } blocks that return values.
        disable += "RememberReturnType"
    }
    testOptions { unitTests.all {
        // Paparazzi screenshot tests share the unit-test task, but no recorded
        // snapshots are committed, so they only run when asked for:
        //   gradle :app:recordPaparazziDebug -Pscreenshots
        if (project.hasProperty("screenshots")) {
            it.maxHeapSize = "2g"
        } else {
            it.maxHeapSize = "512m"
            it.exclude("**/ScreenshotTest*")
        }
    } }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}
kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}
dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(bom)
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // On-device receipt OCR (bundled model, works offline, no Play services needed).
    implementation("com.google.mlkit:text-recognition:16.0.1")
    androidTestImplementation(bom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // real org.json for JVM unit tests
}

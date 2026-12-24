plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.umbette.nozzleguardian"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.bestagonlab.nozzleguardian"
        minSdk = 26
        targetSdk = 36
        versionCode = 22
        versionName = "1.7.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release signing: provide the upload keystore via env (CI secrets) for Play Console.
    // Without it, release builds fall back to the debug key (sideload/testing only).
    val releaseKeystore = System.getenv("NG_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("NG_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("NG_KEY_ALIAS")
                keyPassword = System.getenv("NG_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        all {
            // Pro is free for everyone until the one-time purchase goes on sale (closed testing,
            // so testers and Play reviewers reach every feature). Set to false when billing launches.
            buildConfigField("boolean", "PRO_FREE_DURING_TESTING", "true")
        }
        debug {
            // Sideload/self-hosted build: exposes opt-in telemetry and self-hosted sync.
            buildConfigField("boolean", "SELF_HOSTED_SYNC", "true")
        }
        release {
            // Play Store build: no network data leaves the device except printer LAN traffic.
            buildConfigField("boolean", "SELF_HOSTED_SYNC", "false")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "release" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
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
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.play.billing.ktx)
    implementation(libs.androidx.fragment.ktx)

    debugImplementation(libs.androidx.ui.tooling)
    testImplementation(libs.junit)
}

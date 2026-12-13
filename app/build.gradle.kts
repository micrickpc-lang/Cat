plugins {
    id("com.android.application") version "9.5.2"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
}

val geckoVersion = "162.0.20261204170453"

android {
    namespace = "dev.cat.browser"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "dev.cat.browser"
        minSdk = 28
        targetSdk = 36
        versionCode = 4
        versionName = "0.4.0"
        buildConfigField("String", "GECKO_VERSION", "\"$geckoVersion\"")
        testInstrumentationRunner = "dev.cat.browser.PrivacyAuditInstrumentation"
    }

    buildTypes {
        create("privacyAudit") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".audit"
            matchingFallbacks += "debug"
        }
    }
    testBuildType = "privacyAudit"

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.activity:activity-compose:1.12.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.mozilla.geckoview:geckoview:$geckoVersion")

    testImplementation("junit:junit:4.13.2")
}

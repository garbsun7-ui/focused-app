plugins {
    id("com.android.application")
}

android {
    namespace = "com.garbsun.focused"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.garbsun.focused"
        minSdk = 28
        targetSdk = 35
        versionCode = 7
        versionName = "2.5.1"

        val certSha = System.getenv("EXPECTED_CERT_SHA256") ?: ""
        buildConfigField("String", "EXPECTED_CERT_SHA256", "\"$certSha\"")
        buildConfigField("String", "VERSION_CHECK_URL", "\"https://garbsun7-ui.github.io/focused-app/version.json\"")
    }

    signingConfigs {
        create("release") {
            val ksPath = System.getenv("RELEASE_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildFeatures {
        buildConfig = true
        resValues = true
    }

    flavorDimensions += "edition"
    productFlavors {
        create("free") {
            dimension = "edition"
            buildConfigField("boolean", "IS_PRO_VERSION", "false")
            resValue("string", "app_name", "Focused")
        }
        create("pro") {
            dimension = "edition"
            applicationIdSuffix = ".pro"
            buildConfigField("boolean", "IS_PRO_VERSION", "true")
            resValue("string", "app_name", "Focused Pro")
        }
    }

    buildTypes {
        release {
            val ksPath = System.getenv("RELEASE_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    "freeImplementation"("com.google.android.gms:play-services-ads:23.6.0")
}

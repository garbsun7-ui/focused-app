plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.garbsun.focused"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.garbsun.focused"
        minSdk = 28
        targetSdk = 35
        versionCode = 2
        versionName = "2.0.0"
    }

    buildFeatures {
        buildConfig = true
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
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    "freeImplementation"("com.google.android.gms:play-services-ads:23.6.0")
}

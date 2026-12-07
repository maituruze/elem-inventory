plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

// 后端地址：优先取 -PAPI_BASE_URL=...，其次环境变量，最后为占位地址
val apiBaseUrl = (project.findProperty("API_BASE_URL") as String?)
    ?: System.getenv("API_BASE_URL")
    ?: "https://your-domain.com/api/"

android {
    namespace = "com.example.component_management_system"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "com.example.component_management_system"
        minSdk = 24
        targetSdk = 36
        versionCode = 10306
        versionName = "1.3.6"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
    }

    // 发布签名：通过 -P 或环境变量提供，仓库不保存任何密钥
    signingConfigs {
        val storePath = (project.findProperty("ELEM_STORE_FILE") as String?)
            ?: System.getenv("ELEM_STORE_FILE")
        if (!storePath.isNullOrBlank()) {
            create("release") {
                storeFile = file(storePath)
                storePassword = (project.findProperty("ELEM_STORE_PASSWORD") as String?)
                    ?: System.getenv("ELEM_STORE_PASSWORD")
                keyAlias = (project.findProperty("ELEM_KEY_ALIAS") as String?)
                    ?: System.getenv("ELEM_KEY_ALIAS")
                keyPassword = (project.findProperty("ELEM_KEY_PASSWORD") as String?)
                    ?: System.getenv("ELEM_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.constraintlayout)
    implementation("androidx.drawerlayout:drawerlayout:1.2.0")
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
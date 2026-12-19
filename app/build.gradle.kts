plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.vaultchat.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.vaultchat.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 140
        versionName = "1.4.0"

        // نطاق وهمي آمن تُخدم منه ملفات التطبيق من assets (التطبيق يتوقعه: appassets...)
        buildConfigField("String", "ASSET_HOST", "\"appassets.androidplatform.net\"")
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    signingConfigs {
        // وقّع بمفتاحك الخاص: ضع المسار/كلمات السر في gradle.properties أو متغيرات البيئة.
        create("release") {
            val ks = System.getenv("VAULT_KEYSTORE")
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("VAULT_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("VAULT_KEY_ALIAS")
                keyPassword = System.getenv("VAULT_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (System.getenv("VAULT_KEYSTORE") != null) signingConfig = signingConfigs.getByName("release")
        }
        debug { isDebuggable = true }
    }

    androidResources {
        // لا تضغط ملفات الصوت حتى يعمل التقديم (Range) بسرعة
        noCompress += listOf("mp3", "m4a", "wav")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.biometric:biometric:1.1.0")

    // ===== النسخة الأصلية (Native) =====
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    // ضغط الفيديو قبل الإرسال (ترميز H.264 بالعتاد)
    val media3 = "1.5.1"
    implementation("androidx.media3:media3-common:$media3")
    implementation("androidx.media3:media3-transformer:$media3")
    implementation("androidx.media3:media3-effect:$media3")

    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-database")
    implementation("com.google.firebase:firebase-messaging")
}

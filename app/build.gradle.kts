import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.sovit.vidwall"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.sovit.vidwall"
        minSdk = 29
        targetSdk = 36
        versionCode = 13
        versionName = "1.5.1"
    }

    // 로컬 keystore.properties(커밋 금지)에서 릴리즈 서명 정보 로드
    val ksProps = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    signingConfigs {
        if (ksProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(ksProps.getProperty("storeFile"))
                storePassword = ksProps.getProperty("storePassword")
                keyAlias = ksProps.getProperty("keyAlias")
                keyPassword = ksProps.getProperty("keyPassword")
            }
        }
    }

    flavorDimensions += "store"
    productFlavors {
        // Play Store build: Google Play Billing (consumable in-app product).
        create("play") {
            dimension = "store"
            buildConfigField("boolean", "DIRECT_PAY", "false")
        }
        // GitHub direct APK build: PayApp checkout via the credit worker (no Play Billing).
        create("github") {
            dimension = "store"
            buildConfigField("boolean", "DIRECT_PAY", "true")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    lint {
        // adaptive-icon 은 v26 폴더에 있어야 AAPT 가 리소스를 찾는다(폴더를 mipmap-anydpi 로 옮기면 링크 실패).
        disable += "ObsoleteSdkInt"
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.00"))
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    add("playImplementation", "com.android.billingclient:billing-ktx:8.3.0")
    // Play In-App Review (별점 흐름, 2.0.2 = 택시 in_app_review 핀 버전과 동일)
    implementation("com.google.android.play:review-ktx:2.0.2")

    testImplementation("junit:junit:4.13.2")
}

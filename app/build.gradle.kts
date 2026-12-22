plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "nl.frankkie.commodorephonelabs"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "nl.frankkie.commodorephonelabs"
        minSdk = 35
        targetSdk = 37
        val baseVersionName = "1.0"
        val ciBuildNumber = (
                providers.environmentVariable("APP_BUILD_NUMBER").orNull?.toIntOrNull()
                    ?: providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.toIntOrNull()
                )?.takeIf { it > 0 }
        versionCode = ciBuildNumber ?: 1
        versionName =
            if (ciBuildNumber != null) "$baseVersionName-build.$ciBuildNumber" else baseVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val keystorePath = providers.environmentVariable("RELEASE_KEYSTORE_PATH").orNull
            val keystorePassword = providers.environmentVariable("RELEASE_KEYSTORE_PASSWORD").orNull
            val keyAliasName = providers.environmentVariable("RELEASE_KEY_ALIAS").orNull
            val keyPass = providers.environmentVariable("RELEASE_KEY_PASSWORD").orNull

            if (!keystorePath.isNullOrBlank()) {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                keyAlias = keyAliasName
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        release {
            val hasReleaseKeystore = !providers.environmentVariable("RELEASE_KEYSTORE_PATH").orNull.isNullOrBlank()
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.zxing.core)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
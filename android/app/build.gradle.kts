plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "pl.kadr.player"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.android"
        minSdk = 36
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.hls)
    implementation(libs.androidx.media3.dash)
    implementation(libs.coroutines.android)
    implementation(libs.coil.core)
    implementation(libs.coil.network)
    implementation(libs.newpipe) {
        exclude(group = "org.mozilla", module = "rhino-engine")
    }
    implementation(libs.okhttp)
    implementation(libs.retrofit.core)
    implementation(libs.retrofit.scalars)
    testImplementation(libs.junit)
    testImplementation(libs.json)
}

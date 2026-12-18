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

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    debugImplementation("com.squareup.retrofit2:retrofit:3.0.0")
    debugImplementation("com.squareup.retrofit2:converter-scalars:3.0.0")
}

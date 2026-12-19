plugins {
    id("com.android.application")
}

android {
    namespace = "ge.shizo.curtaintetris"
    compileSdk = 34

    defaultConfig {
        applicationId = "ge.shizo.curtaintetris"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

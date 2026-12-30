plugins { id("com.android.application") }

android {
    namespace = "app.appy.board"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.appy.board"
        minSdk = 23
        targetSdk = 36
        versionCode = 2
        versionName = "1.0.0"
    }
    buildFeatures { buildConfig = true }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Unsigned on purpose: whoever builds it signs it with their own key.
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
    lint { abortOnError = true }
}

dependencies { testImplementation("junit:junit:4.13.2") }

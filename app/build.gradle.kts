plugins {
    id("com.android.application")
}

android {
    namespace = "dev.appfriction"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.appfriction"
        minSdk = 35 // PackageInstaller.requestArchive is Android 15+
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Signed with the local debug key so it installs over the debug build;
            // swap for a real keystore before this ever leaves your device.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// No dependencies: plain Android framework only.

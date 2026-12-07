plugins {
    id("com.android.application")
}

android {
    namespace = "com.chronoforge.elektronika"
    compileSdk = 36

    defaultConfig {
        // Префикс пакета должен совпадать с установленным приложением ChronoForge на часах.
        // Если позже переименуешь пакет ChronoForge на com.chronoforge.app — поменяй префикс и здесь.
        applicationId = "com.vlad.watchfacehub.watchfacepush.elektronika"
        minSdk = 36
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/com/android/build/gradle/app-metadata.properties",
                "META-INF/version-control-info.textproto",
                "META-INF/*.version"
            )
        }
    }
}

plugins {
    id("com.android.application")
}

android {
    namespace = "com.vlad.watchfacehub.watchfacepush.casio_a168"
    compileSdk = 36

    defaultConfig {
        // Обязательный формат имени пакета для Watch Face Push:
        // <package_приложения>.watchfacepush.<имя_циферблата>
        applicationId = "com.vlad.watchfacehub.watchfacepush.casio_a168"
        minSdk = 36
        targetSdk = 36
        versionCode = 3
        versionName = "3.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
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

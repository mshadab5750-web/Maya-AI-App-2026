import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val localProperties = Properties().apply {
    val propertiesFile = rootProject.file("local.properties")
    if (propertiesFile.isFile) propertiesFile.inputStream().use { load(it) }
}
val backendBaseUrl = providers.gradleProperty("mayaBackendUrl")
    .orElse(localProperties.getProperty("mayaBackendUrl") ?: "https://api.example.com")
    .get()
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")
    .replace("\n", "")

android {
    namespace = "com.mayaassistant"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mayaassistant"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "BACKEND_BASE_URL", "\"$backendBaseUrl\"")
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

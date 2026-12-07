plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.cities"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.cities"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        // Clé de debug versionnée : tous les APK (locaux et CI) ont la même signature,
        // ce qui permet d'installer une nouvelle version par-dessus l'ancienne sans perdre la progression.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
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
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // Captures d'écran (Robolectric) : seulement avec ./gradlew testDebugUnitTest -Pscreenshots
                if (!project.hasProperty("screenshots")) it.exclude("**/screenshot/**")
                it.systemProperty("screenshots.dir", rootProject.file("docs/screenshots").absolutePath)
                project.findProperty("mapsDir")?.let { d -> it.systemProperty("maps.dir", d.toString()) }
                // Dépôt Maven utilisé par Robolectric pour télécharger l'image Android (facultatif).
                project.findProperty("robolectricRepo")?.let { u -> it.systemProperty("robolectric.dependency.repo.url", u.toString()) }
            }
        }
    }
    sourceSets {
        // La liste des villes générée par tools/build_cities.py est embarquée telle quelle.
        getByName("main").assets.srcDirs("../data")
        getByName("test").resources.srcDirs("../data")
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.maplibre.gl:android-sdk:11.8.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.robolectric:robolectric:4.14.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

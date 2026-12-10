import java.util.Properties

plugins {
    id("com.android.application")
}

// ── Variant ──────────────────────────────────────────────────────────────
// Starts in English on first launch and shows a language selection screen.
val appLabel = "Video → Audio"
val appId = "app.videotoaudio.offline"
val defaultLanguage = "en"
val languagePickerOnFirstStart = true

// Optionaler eigener Signaturschlüssel über keystore.properties im Projektordner
// (storeFile, storePassword, keyAlias, keyPassword). Die Datei gehört nicht ins Repository.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}

android {
    namespace = "de.offlinekonverter.videotomp3"
    compileSdk = 35
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = appId
        minSdk = 24
        targetSdk = 35
        versionCode = 5
        versionName = "5.0"

        resValue("string", "app_name", appLabel)
        buildConfigField("String", "DEFAULT_LANGUAGE", "\"$defaultLanguage\"")
        buildConfigField("boolean", "LANGUAGE_PICKER_ON_FIRST_START", languagePickerOnFirstStart.toString())

        ndk {
            abiFilters += setOf("arm64-v8a")
        }

        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=none"
            }
        }

    }

    buildFeatures {
        buildConfig = true
        resValues = true
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        create("release") {
            if (keystoreProps.isNotEmpty()) {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Ohne keystore.properties wird mit dem lokalen Debug-Schlüssel signiert.
            signingConfig = if (keystoreProps.isNotEmpty()) signingConfigs.getByName("release")
                            else signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        jniLibs.useLegacyPackaging = false
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    // Kein FFmpeg: Der MP3-Encoder (LAME) wird nativ mitgebaut,
    // Audio wird über Androids MediaCodec dekodiert. Keine Online-Dienste.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
}

// Bildschirmfotos für die README nur auf Wunsch: gradlew testReleaseUnitTest -Pscreenshots=true
tasks.withType<Test>().configureEach {
    systemProperty("screenshots", project.findProperty("screenshots") ?: "false")
    systemProperty("screenshots.dir", rootProject.file("screenshots").absolutePath)
}

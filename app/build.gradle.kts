import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.services)
    alias(libs.plugins.firebase.crashlytics)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}
val uploadStoreFilePath: String? =
    keystoreProperties.getProperty("storeFile") ?: System.getenv("UPLOAD_STORE_FILE")
val hasReleaseKeystore: Boolean =
    !uploadStoreFilePath.isNullOrBlank() && rootProject.file(uploadStoreFilePath).exists()

android {
    namespace = "com.mbinfoware.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mbinfoware.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 3
        versionName = "2.1.0"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (hasReleaseKeystore) {
            create("releaseConfig") {
                storeFile = rootProject.file(checkNotNull(uploadStoreFilePath))
                storePassword = keystoreProperties.getProperty("storePassword")
                    ?: System.getenv("UPLOAD_STORE_PASSWORD").orEmpty()
                keyAlias = keystoreProperties.getProperty("keyAlias")
                    ?: System.getenv("UPLOAD_KEY_ALIAS").orEmpty()
                keyPassword = keystoreProperties.getProperty("keyPassword")
                    ?: System.getenv("UPLOAD_KEY_PASSWORD").orEmpty()
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debugConfig")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("releaseConfig")
            } else {
                logger.warn(
                    "WARNING: keystore.properties / UPLOAD_STORE_FILE not configured yet. " +
                        "Configure a private upload keystore before uploading bundleRelease to Google Play."
                )
                signingConfigs.getByName("debugConfig")
            }
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)

    // Firebase Cloud Database, Google Auth, Functions, Messaging, Crashlytics, AI Logic & App Check
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.auth)
    implementation(libs.firebase.functions)
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.ai)
    implementation(libs.firebase.appcheck.playintegrity)
    implementation(libs.firebase.appcheck.recaptcha)
    debugImplementation(libs.firebase.appcheck.debug)
    implementation(libs.play.app.update.ktx)
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.coil.compose)
    implementation(libs.okhttp)

    // Local JVM Unit Testing
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
}

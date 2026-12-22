import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.services)
}

/** A setting from `-PNAME=...`, `~/.gradle/gradle.properties` or the environment, in that order. */
fun config(name: String, default: String = ""): String =
    (findProperty(name) as String?)?.takeIf { it.isNotBlank() }
        ?: System.getenv(name)?.takeIf { it.isNotBlank() }
        ?: default

/** A Java/Kotlin string literal for BuildConfig. */
fun quoted(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val apiUrl = config("SANATAN_API_URL")
val keystorePath = config("ANDROID_KEYSTORE_PATH")

// The GitHub repository whose latest stable release the app updates itself from ("owner/name").
// SANATAN_SELF_UPDATE=false builds an app that never updates itself and does not ask for the right to
// install apps, which is what a build for Google Play needs. (A blank value cannot switch it off, because
// config() treats blank as "not set".)
val selfUpdate = !config("SANATAN_SELF_UPDATE", "true").equals("false", ignoreCase = true)
val updateRepo = if (selfUpdate) config("SANATAN_UPDATE_REPO", "thesanatanai/sanatan-android") else ""

android {
    namespace = "com.sanatanai.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.sanatanai.android"
        minSdk = 26
        targetSdk = 36
        versionCode = config("APP_VERSION_CODE", "1").toInt()
        versionName = config("APP_VERSION_NAME", "1.0.0")

        buildConfigField("String", "SITE_URL", quoted(config("SANATAN_SITE_URL", "https://sanatan.shivam.click")))
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", quoted(config("GOOGLE_WEB_CLIENT_ID")))
        buildConfigField("String", "UPDATE_REPO", quoted(updateRepo))
    }

    signingConfigs {
        if (keystorePath.isNotBlank()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = config("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = config("ANDROID_KEY_ALIAS")
                keyPassword = config("ANDROID_KEY_PASSWORD").ifBlank { config("ANDROID_KEYSTORE_PASSWORD") }
            }
        }
    }

    buildTypes {
        debug {
            // 10.0.2.2 is the host machine as seen from the Android emulator.
            buildConfigField("String", "API_URL", quoted(apiUrl.ifBlank { "http://10.0.2.2:8080" }))
            // A debug build is signed with a different key, so Android would refuse a release APK over it.
            buildConfigField("boolean", "UPDATES_ENABLED", "false")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("String", "API_URL", quoted(apiUrl))
            buildConfigField("boolean", "UPDATES_ENABLED", updateRepo.isNotBlank().toString())
            if (keystorePath.isNotBlank()) signingConfig = signingConfigs.getByName("release")
        }
    }

    sourceSets {
        // Without the updater, take back the install permissions that the main manifest declares for it.
        if (!selfUpdate) getByName("release").manifest.srcFile("src/noSelfUpdate/AndroidManifest.xml")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// A release without an API address would ship an app that cannot sign anyone in.
val requireApiUrl by tasks.registering {
    doLast {
        if (apiUrl.isBlank()) {
            throw GradleException(
                "SANATAN_API_URL is not set. Pass -PSANATAN_API_URL=https://your-api-host or set it as an environment variable.",
            )
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(requireApiUrl) }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)

    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)

    testImplementation(libs.junit)
}

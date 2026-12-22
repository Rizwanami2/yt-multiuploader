import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    // NOTE: AGP 9.0+ includes built-in Kotlin support; do NOT apply org.jetbrains.kotlin.android.
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.androidx.room)
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use(::load)
}

val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        // Strip optional UTF-8 BOM if written by PowerShell Set-Content
        val cleanText = file.readText(Charsets.UTF_8).removePrefix("\uFEFF")
        cleanText.reader().use(::load)
    }
}

fun escapeBuildConfigString(value: String): String =
    value.replace("\\", "\\\\").replace("\"", "\\\"")

fun signingValue(propKey: String, envKey: String): String? =
    System.getenv(envKey)?.takeIf { it.isNotBlank() }
        ?: keystoreProps.getProperty(propKey)?.takeIf { it.isNotBlank() }

val webClientIdDefault = escapeBuildConfigString(localProps.getProperty("WEB_CLIENT_ID", "").trim())
val tokenExchangeEndpointDefault = escapeBuildConfigString(
    localProps.getProperty("TOKEN_EXCHANGE_ENDPOINT", "").trim()
)
val rawAndroidClientId = (
    System.getenv("ANDROID_OAUTH_CLIENT_ID")?.takeIf { it.isNotBlank() }
        ?: (project.findProperty("androidOAuthClientId") as? String)?.takeIf { it.isNotBlank() }
        ?: localProps.getProperty("ANDROID_OAUTH_CLIENT_ID", "")
    ).trim()
val androidClientIdDefault = escapeBuildConfigString(rawAndroidClientId)
val oauthRedirectScheme = if (rawAndroidClientId.endsWith(".apps.googleusercontent.com")) {
    "com.googleusercontent.apps." + rawAndroidClientId.removeSuffix(".apps.googleusercontent.com")
} else {
    "com.ytmultiuploader.oauth-unconfigured"
}
val githubOwnerDefault = escapeBuildConfigString(
    (project.findProperty("githubOwner") as? String ?: "Rizwanami2").trim()
)
val githubRepoDefault = escapeBuildConfigString(
    (project.findProperty("githubRepo") as? String ?: "yt-multiuploader").trim()
)

val appVersionCode = (project.findProperty("versionCode") as? String)?.toIntOrNull()
    ?: System.getenv("APP_VERSION_CODE")?.toIntOrNull()
    ?: 10000
val appVersionName = (project.findProperty("versionName") as? String)?.takeIf { it.isNotBlank() }
    ?: System.getenv("APP_VERSION_NAME")?.takeIf { it.isNotBlank() }
    ?: "1.0.0"

android {
    namespace = "com.ytmultiuploader.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.ytmultiuploader.app"
        minSdk = 26
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Optional backend-assisted offline refresh configuration (NO client secrets ever stored in APK).
        buildConfigField("String", "DEFAULT_WEB_CLIENT_ID", "\"$webClientIdDefault\"")
        buildConfigField("String", "DEFAULT_TOKEN_EXCHANGE_ENDPOINT", "\"$tokenExchangeEndpointDefault\"")
        buildConfigField("String", "DEFAULT_ANDROID_CLIENT_ID", "\"$androidClientIdDefault\"")
        buildConfigField("String", "OAUTH_REDIRECT_SCHEME", "\"$oauthRedirectScheme\"")
        buildConfigField("String", "GITHUB_REPO_OWNER", "\"$githubOwnerDefault\"")
        buildConfigField("String", "GITHUB_REPO_NAME", "\"$githubRepoDefault\"")
        manifestPlaceholders["oauthRedirectScheme"] = oauthRedirectScheme
    }

    val releaseStoreFilePath = signingValue("storeFile", "RELEASE_STORE_FILE")
    val releaseStorePassword = signingValue("storePassword", "RELEASE_STORE_PASSWORD")
    val releaseKeyAlias = signingValue("keyAlias", "RELEASE_KEY_ALIAS")
    val releaseKeyPassword = signingValue("keyPassword", "RELEASE_KEY_PASSWORD")

    signingConfigs {
        if (releaseStoreFilePath != null &&
            releaseStorePassword != null &&
            releaseKeyAlias != null &&
            releaseKeyPassword != null
        ) {
            create("release") {
                val rawFile = File(releaseStoreFilePath)
                storeFile = if (rawFile.isAbsolute) rawFile else rootProject.file(releaseStoreFilePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ""
            isDebuggable = true
            // Use the exact same permanent keystore for debug too when available,
            // so debug <-> release upgrades preserve Room DB & OAuth SHA-1!
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
        aidl = false
        shaders = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)

    // Core Android & AppCompat (for per-app locales API 26+)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    // Jetpack Compose & Material 3
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // Navigation 3
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)

    // Hilt DI + WorkManager integration
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    ksp(libs.androidx.hilt.compiler)

    // Room DB
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // WorkManager (resumable foreground uploads + daily safe update check)
    implementation(libs.androidx.work.runtime.ktx)

    // DataStore Preferences
    implementation(libs.androidx.datastore.preferences)

    // Networking & JSON Serialization
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)
    implementation(libs.kotlinx.serialization.json)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    // Image loading (Coil 3)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    // Authentication (Credential Manager + GIS AuthorizationClient)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.google.identity.googleid)
    implementation(libs.play.services.auth)

    // Unit Testing
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.google.truth)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.androidx.test.core)

    // Instrumented Testing
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.core)
}

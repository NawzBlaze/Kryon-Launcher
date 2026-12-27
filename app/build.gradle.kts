import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.isFile) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}
val releaseStoreFilePath = System.getenv("KRYON_KEYSTORE_PATH")
    ?: keystoreProperties.getProperty("storeFile")
val releaseStorePassword = System.getenv("KRYON_KEYSTORE_PASSWORD")
    ?: keystoreProperties.getProperty("storePassword")
val releaseKeyAlias = System.getenv("KRYON_KEY_ALIAS")
    ?: keystoreProperties.getProperty("keyAlias")
val releaseKeyPassword = System.getenv("KRYON_KEY_PASSWORD")
    ?: keystoreProperties.getProperty("keyPassword")
/**
 * Version numbers are read out of `KryonVersion.kt` instead of being typed here as well.
 * A regex over a source file is crude, but the alternative — two hand-maintained copies —
 * is exactly the drift that let an APK claim one version while the User-Agent core
 * modules send claimed another.
 */
val kryonVersionSource = rootProject.file(
    "core/model/src/main/kotlin/com/kryon/launcher/core/model/KryonVersion.kt"
)
require(kryonVersionSource.isFile) { "KryonVersion.kt not found at $kryonVersionSource" }
val kryonVersionText = kryonVersionSource.readText()

fun kryonVersionField(name: String): String {
    val pattern = Regex("const val " + name + " = \"([^\"]+)\"")
    val match = pattern.find(kryonVersionText)
    requireNotNull(match) { "KryonVersion.$name is missing from KryonVersion.kt" }
    return match.groupValues[1]
}

val kryonVersionName: String = kryonVersionField("VERSION_NAME")
val kryonVersionCode: Int = Regex("const val VERSION_CODE = (\\d+)")
    .find(kryonVersionText)?.groupValues?.get(1)?.toInt()
    ?: error("KryonVersion.VERSION_CODE is missing from KryonVersion.kt")

val hasReleaseSigning = !releaseStoreFilePath.isNullOrBlank() &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank() &&
    rootProject.file(releaseStoreFilePath).isFile

android {
    namespace = "com.kryon.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.kryon.launcher"
        minSdk = 26
        targetSdk = 35
        // One source of truth for the version (see KryonVersion): the APK metadata, the
        // User-Agent core modules send, and the release workflow's marker check all
        // read the same two constants.
        versionCode = kryonVersionCode
        versionName = kryonVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            // Debug builds install as com.kryon.launcher.debug so a CI/local debug APK
            // can never collide with a release install: same package ID + different
            // signing key is exactly the "App not installed as package conflicts with
            // an existing package" failure users hit. Namespace/BuildConfig stay
            // com.kryon.launcher; only the installed applicationId gets the suffix.
            applicationIdSuffix = ".debug"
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
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    // Lint is the cheapest source of real Android bugs (NewApi on minSdk 26, missing
    // permissions, unused resources, broken Parcelables) and until now it was never
    // run. It stays blocking for release builds — the artefact users install — while
    // CI runs it in advisory mode until the first report comes back clean.
    lint {
        abortOnError = true
        checkReleaseBuilds = true
        checkTestSources = true
        // Version-bump advice is not a defect; dependency upgrades are a deliberate,
        // separate change (see the toolchain finding in docs/PRODUCTION_READINESS.md).
        disable += listOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable")
        textReport = true
        htmlReport = true
        xmlReport = true
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:performance"))
    implementation(project(":core:auth"))
    implementation(project(":core:skins"))
    implementation(project(":core:modplatform"))
    implementation(project(":core:instances"))
    implementation(project(":core:installer"))
    implementation(project(":core:runtime"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)

    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}

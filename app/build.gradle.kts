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
val hasReleaseSigning = !releaseStoreFilePath.isNullOrBlank() &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank() &&
    file(releaseStoreFilePath).isFile

// QA signing: a separate, non-production key so QA builds (1) install beside the real app and
// (2) update over each other, since Android only allows an in-place update when the signing
// certificate matches. Supplied by CI from GitHub Secrets and written to a temp file outside the
// repository; nothing here is ever committed. The keystore path/alias/password names differ from
// the release ones on purpose so a QA key can never be mistaken for a production key.
val qaStoreFilePath = System.getenv("KRYON_QA_KEYSTORE_PATH")
    ?: keystoreProperties.getProperty("qaStoreFile")
val qaStorePassword = System.getenv("KRYON_QA_KEYSTORE_PASSWORD")
    ?: keystoreProperties.getProperty("qaStorePassword")
val qaKeyAlias = System.getenv("KRYON_QA_KEY_ALIAS")
    ?: keystoreProperties.getProperty("qaKeyAlias")
val qaKeyPassword = System.getenv("KRYON_QA_KEY_PASSWORD")
    ?: keystoreProperties.getProperty("qaKeyPassword")
val hasQaSigning = !qaStoreFilePath.isNullOrBlank() &&
    !qaStorePassword.isNullOrBlank() &&
    !qaKeyAlias.isNullOrBlank() &&
    !qaKeyPassword.isNullOrBlank() &&
    file(qaStoreFilePath).isFile

android {
    namespace = "com.kryon.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.kryon.launcher"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "0.6.0-rc1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
        if (hasQaSigning) {
            create("qa") {
                storeFile = file(qaStoreFilePath!!)
                storePassword = qaStorePassword
                keyAlias = qaKeyAlias
                keyPassword = qaKeyPassword
            }
        }
    }

    // Two flavors instead of an applicationIdSuffix: the QA package id has to be a fixed constant
    // (com.kryon.launcher.qa) so every future QA APK keeps updating in place, and a suffix on the
    // debug build type would have produced com.kryon.launcher.debug instead. The production flavor
    // keeps the existing id untouched, which is what makes this installable alongside the user's
    // real app without Android treating it as an update.
    flavorDimensions += "channel"
    productFlavors {
        create("production") {
            dimension = "channel"
            applicationId = "com.kryon.launcher"
            // Reported in the diagnostics ZIP so a report states which side of the pointer-tagging
            // experiment it came from. Production keeps the platform default; the attribute is
            // deliberately absent from the production manifest (see app/src/qa/AndroidManifest.xml).
            buildConfigField("String", "NATIVE_HEAP_POINTER_TAGGING", "\"default\"")
        }
        create("qa") {
            dimension = "channel"
            applicationId = "com.kryon.launcher.qa"
            // Must agree with app/src/qa/AndroidManifest.xml. QaManifestExperimentTest and the CI
            // aapt2 check both fail the build if these two drift apart.
            buildConfigField("String", "NATIVE_HEAP_POINTER_TAGGING", "\"false\"")
            // The "qa" source set overrides strings.xml so the icon reads "Kryon QA" on the home
            // screen; otherwise two identical "Kryon Launcher" labels would be indistinguishable
            // from the real app the user is trying not to disturb.
            versionNameSuffix = "-qa"
        }
        // Same experiment, different package id.
        //
        // The pointer-tagging build is signed with an ephemeral per-runner key, so it can never
        // update over an existing com.kryon.launcher.qa install. Rather than ask anyone to
        // uninstall (which would delete their instances, settings and downloaded runtimes), this
        // flavor ships the identical opt-out under its own application id. Android treats it as a
        // separate app: it installs alongside, and neither app can see or overwrite the other's
        // data.
        //
        // The id is declared absolutely, not derived with an applicationIdSuffix.
        //
        // The first attempt here used `applicationIdSuffix = ".ptrtag"` and assumed it would be
        // appended to the qa flavor's id. It was not: with a single flavor dimension, flavors are
        // alternatives rather than layers, so the ptrTag variant never includes the qa flavor at
        // all. It inherited defaultConfig's com.kryon.launcher and built
        // com.kryon.launcher.ptrtag -- an id that installs fine and is not the one on the label.
        // CI read the real id out of the APK and caught it. Declaring the id outright removes the
        // guesswork, and QaManifestExperimentTest pins this literal so it cannot drift.
        create("ptrTag") {
            dimension = "channel"
            applicationId = "com.kryon.launcher.qa.ptrtag"
            buildConfigField("String", "NATIVE_HEAP_POINTER_TAGGING", "\"false\"")
            versionNameSuffix = "-ptrtag"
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
            // No applicationIdSuffix: the flavor decides the id. A suffix here would have turned the
            // QA debug build into com.kryon.launcher.qa.debug, breaking the fixed QA id.
            //
            // Signing a build type rather than the qa flavor is deliberate: AGP resolves a variant's
            // signing config from the build type first, so this is unambiguous. The consequence is
            // that the production flavor's debug build is signed with the QA key too - acceptable,
            // because that artifact is a development build and was previously signed with an
            // ephemeral per-runner debug key that could never be updated over either. The production
            // release build type and the production application id are untouched.
            if (hasQaSigning) {
                signingConfig = signingConfigs.getByName("qa")
            }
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

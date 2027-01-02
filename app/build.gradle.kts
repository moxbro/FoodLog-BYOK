import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.google.services) apply false
}

// Optional release signing: put storeFile/storePassword/keyAlias/keyPassword into keystore.properties.
val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

// "personal" is the private build with cloud sync (Firebase); "store" is the public one without any of it.
// The public source export does not contain src/personal, so that variant is only set up when it exists.
val hasPersonal = file("src/personal").isDirectory
if (hasPersonal) apply(plugin = libs.plugins.google.services.get().pluginId)

android {
    // The AI instructions for the meal import live next to the other tools and are bundled as an asset.
    sourceSets["main"].assets.srcDir("../tools/ki-skill")
    namespace = "de.mox.foodlog"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "de.mox.foodlog"
        minSdk = 28
        targetSdk = 37
        versionCode = 79
        versionName = "0.9.64"
        manifestPlaceholders["connectScheme"] = "foodlog-private"
    }

    flavorDimensions += "edition"
    productFlavors {
        if (hasPersonal) create("personal") { dimension = "edition" }
        create("store") {
            dimension = "edition"
            applicationId = "de.mox.foodlog"
            versionCode = 2
            versionName = "1.1.0"
            manifestPlaceholders["connectScheme"] = "foodlog-byok"
        }
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // No commit id of the build machine inside the package.
            vcsInfo.include = false
            // Falls back to the debug key so a private build stays installable without a keystore.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.health.connect)
    if (hasPersonal) "personalImplementation"(platform(libs.firebase.bom))
    if (hasPersonal) "personalImplementation"(libs.firebase.auth)
    if (hasPersonal) "personalImplementation"(libs.firebase.firestore)
    if (hasPersonal) "personalImplementation"(libs.androidx.credentials)
    if (hasPersonal) "personalImplementation"(libs.androidx.credentials.play)
    if (hasPersonal) "personalImplementation"(libs.googleid)
    implementation(libs.play.services.code.scanner)
    // Replaces the outdated 1.0.0 the scanner pulls in (flagged by Play).
    implementation(libs.androidx.fragment)
    // Health Connect and others pull in old Guava versions with published security advisories.
    constraints { implementation(libs.guava) }
    testImplementation(libs.junit)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// The store build has no Firebase project, so the google-services step is skipped for it.
tasks.matching { it.name.startsWith("processStore") && it.name.endsWith("GoogleServices") }.configureEach { enabled = false }

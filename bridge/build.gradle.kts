import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

/**
 * Loads the signing credentials from the file named by `keystore.properties` in the untracked `local.properties`, the
 * same key as the app: the remote control permission of the app has protection level `signature`. Returns null on
 * machines without them, e.g. CI, which then build unsigned.
 */
fun loadSigningProperties(): Properties? {
    val localFile = rootProject.file("local.properties")
    if (!localFile.exists()) return null

    val local = Properties().apply { localFile.inputStream().use(::load) }
    val signingFile = local.getProperty("keystore.properties")?.let(rootProject::file) ?: return null
    if (!signingFile.exists()) return null

    return Properties().apply { signingFile.inputStream().use(::load) }
}

/** The package of the Smart Sunrise app this bridge talks to; a debug bridge talks to the debug app only. */
val appPackage = "de.sununtouch.smartsunrise"

android {
    namespace = "de.sununtouch.smartsunrise.bridge"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "de.sununtouch.smartsunrise.bridge"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "TARGET_APP_ID", "\"$appPackage\"")
        manifestPlaceholders["targetAppId"] = appPackage
    }

    signingConfigs {
        loadSigningProperties()?.let { signing ->
            create("release") {
                storeFile = rootProject.file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    dependenciesInfo {
        includeInApk = false
    }

    buildTypes {
        // "Debug <-> Debug" (smart-sunrise#82): the debug bridge has a package of its own and talks only to the debug
        // app, so a test build never reaches the release app with the real alarms.
        debug {
            applicationIdSuffix = ".debug"
            buildConfigField("String", "TARGET_APP_ID", "\"$appPackage.debug\"")
            manifestPlaceholders["targetAppId"] = "$appPackage.debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Robolectric accesses JDK internals that recent JDKs no longer expose by default.
            it.jvmArgs("--add-opens=java.base/jdk.internal.access=ALL-UNNAMED")
            // The contract test reads the shared example files, which are no source of this module.
            it.inputs.dir(rootProject.layout.projectDirectory.dir("docs/remote-protocol/examples"))
                .withPropertyName("protocolExamples")
                .withPathSensitivity(PathSensitivity.RELATIVE)
        }
    }
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}

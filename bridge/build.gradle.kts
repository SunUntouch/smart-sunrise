import java.util.Properties
import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.detekt)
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

/**
 * The version name, the same as the app's from `gradle.properties`: one tag releases both apps, and F-Droid reads the
 * version of both from that file.
 */
val appVersionName: String = providers.gradleProperty("appVersionName").orNull
    ?: throw GradleException("gradle.properties needs appVersionName, e.g. appVersionName=1.0.0")

/**
 * The version code, checked as in `app/build.gradle.kts`: major * 10000 + minor * 100 + patch, and `appVersionCode` in
 * `gradle.properties` must match it.
 */
val appVersionCode: Int = run {
    val parts = Regex("""(\d+)\.(\d+)\.(\d+)""").matchEntire(appVersionName)?.destructured?.toList()
        ?.map { it.toInt() }
        ?: throw GradleException("appVersionName \"$appVersionName\" must have the form X.Y.Z, e.g. 1.0.0")
    val (major, minor, patch) = parts
    if (minor > 99 || patch > 99) {
        throw GradleException("appVersionName \"$appVersionName\": minor and patch must each be at most 99")
    }
    val expected = major * 10000 + minor * 100 + patch
    val written = providers.gradleProperty("appVersionCode").orNull
    if (written != expected.toString()) {
        throw GradleException("gradle.properties needs appVersionCode=$expected for version $appVersionName, but has $written")
    }
    expected
}

/**
 * The languages of the bridge app, read from `locales_config.xml`. Only these go into the APK: the texts of a language that is
 * still being translated can wait in the source without showing up half translated, see "Adding a language" in
 * `docs/development.md`.
 */
val shippedLanguages: List<String> = run {
    val config = layout.projectDirectory.file("src/main/res/xml/locales_config.xml")
    // A language in a comment is held back, for Android as well.
    val text = providers.fileContents(config).asText.get().replace(Regex("(?s)<!--.*?-->"), "")
    Regex("""<locale\s+android:name\s*=\s*["']([^"']+)["']""").findAll(text)
        .map { it.groupValues[1] }
        // The filter wants a tag with a region or a script in the form of the folder names, such as b+pt+BR for pt-BR.
        .map { tag -> if ('-' in tag) "b+" + tag.replace('-', '+') else tag }
        .toList()
        .ifEmpty { throw GradleException("$config names no language") }
}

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
        versionCode = appVersionCode
        versionName = appVersionName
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
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        localeFilters += shippedLanguages
    }

    lint {
        // A language may be translated in part, Android then shows the English text. Lint cannot ask for a complete
        // German only, so TranslationsTest of the app does that, for both apps.
        disable += "MissingTranslation"
        // A language that is not in locales_config.xml yet is still being translated and left out of the APK.
        disable += "UnusedTranslation"
        // A translation must not break a text with placeholders or counts. Most of these are errors by default already;
        // they are named so that they stay errors.
        error += listOf(
            "StringFormatInvalid",
            "StringFormatMatches",
            "StringFormatCount",
            "MissingQuantity",
            "ImpliedQuantity",
            "ExtraTranslation",
        )
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Robolectric accesses JDK internals that recent JDKs no longer expose by default.
            it.jvmArgs("--add-opens=java.base/jdk.internal.access=ALL-UNNAMED")
            // The CI keeps only its log: without the message a test that fails once in a while cannot be traced.
            it.testLogging.exceptionFormat = TestExceptionFormat.FULL
            // The contract test reads the shared example files, which are no source of this module.
            it.inputs.dir(rootProject.layout.projectDirectory.dir("docs/remote-protocol/examples"))
                .withPropertyName("protocolExamples")
                .withPathSensitivity(PathSensitivity.RELATIVE)
            // The screenshots (see ui/BridgeScreenshotTest.kt) only run with -Pscreenshots, as in the app.
            if (project.hasProperty("screenshots")) {
                val screenshotDir = layout.buildDirectory.dir("screenshots").get().asFile
                it.systemProperty("screenshots", "true")
                it.systemProperty("screenshotDir", screenshotDir.path)
                it.outputs.dir(screenshotDir)
                it.outputs.upToDateWhen { false }
            } else {
                it.exclude("**/*ScreenshotTest*")
            }
        }
    }
}

// Static analysis, see detektAll in the build.gradle.kts of the project
detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    basePath.set(rootProject.projectDir)
}

dependencies {
    detektPlugins(libs.detekt.compose.rules)
    // The screen of D2 (smart-sunrise#88): the same Compose and AndroidX artifacts and versions as the app.
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
}

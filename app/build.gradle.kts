import java.util.Properties
import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.detekt)
}

/**
 * Loads the signing credentials from the file named by `keystore.properties` in the untracked
 * `local.properties`. Returns null on machines without them, e.g. CI, which then build unsigned.
 */
fun loadSigningProperties(): Properties? {
    val localFile = rootProject.file("local.properties")
    if (!localFile.exists()) return null

    val local = Properties().apply { localFile.inputStream().use(::load) }
    val signingFile = local.getProperty("keystore.properties")?.let(::file) ?: return null
    if (!signingFile.exists()) return null

    return Properties().apply { signingFile.inputStream().use(::load) }
}

/** The version name, kept in `gradle.properties` together with the version code, the one place to change for a release. */
val appVersionName: String = providers.gradleProperty("appVersionName").orNull
    ?: throw GradleException("gradle.properties needs appVersionName, e.g. appVersionName=1.0.0")

/**
 * The version code, which has to be major * 10000 + minor * 100 + patch, so 1.0.0 is 10000 and every higher version
 * gets a higher code. Stops the build for any other form of the name, and if `appVersionCode` in `gradle.properties`
 * does not match it. F-Droid reads the code from there, as it cannot calculate it from the name.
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
 * The languages of the app, read from `locales_config.xml`. Only these go into the APK: the texts of a language that is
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
    namespace = "de.sununtouch.smartsunrise"
    // 37.1: Compose BOM 2026.12.00 (foundation/animation 1.13) requires compiling against API 37.1.
    // targetSdk stays at 37, so runtime behaviour is unchanged.
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "de.sununtouch.smartsunrise"
        minSdk = 26
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName
        // The bridge app of the remote control, see the queries of the manifest. A debug build talks to a debug bridge.
        manifestPlaceholders["bridgePackage"] = "de.sununtouch.smartsunrise.bridge"
    }

    signingConfigs {
        loadSigningProperties()?.let { signing ->
            create("release") {
                storeFile = file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    // The list of libraries that the plugin puts into the signing block is encrypted for Google Play only. F-Droid
    // rejects an APK that contains it. An app bundle keeps it.
    dependenciesInfo {
        includeInApk = false
    }

    buildTypes {
        // A package of its own, so that a test build installs next to the release app with the real alarms and never
        // replaces it. The namespace, and so the classes and R, stay the same. The release build is unchanged.
        debug {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["bridgePackage"] = "de.sununtouch.smartsunrise.bridge.debug"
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

    // The language can be chosen in the app (Android 13 and later), so an app bundle must keep every language in the
    // base APK instead of installing only the one of the system.
    bundle {
        language {
            enableSplit = false
        }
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
            // ManualTest reads the user manual, which is no source of the app: without this input a change of the
            // text alone would leave the test task up to date (or take it from the build cache) and skip the test.
            it.inputs.dir(rootProject.layout.projectDirectory.dir("docs/manual"))
                .withPropertyName("manual")
                .withPathSensitivity(PathSensitivity.RELATIVE)
            // The texts of the bridge app are an input too: the manual names them in bold as well.
            it.inputs.dir(rootProject.layout.projectDirectory.dir("bridge/src/main/res"))
                .withPropertyName("bridgeTexts")
                .withPathSensitivity(PathSensitivity.RELATIVE)
            // TranslationsTest also reads the languages that do not go into the APK yet.
            it.inputs.dir(layout.projectDirectory.dir("src/main/res"))
                .withPropertyName("appTexts")
                .withPathSensitivity(PathSensitivity.RELATIVE)
            // The screenshot matrix (see ui/screenshot/Screenshots.kt) only runs with -Pscreenshots, so the normal
            // check and the CI stay as fast as before.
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

room {
    schemaDirectory("$projectDir/schemas")
}

// Static analysis, see detektAll in the build.gradle.kts of the project
detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    basePath.set(rootProject.projectDir)
}

dependencies {
    detektPlugins(libs.detekt.compose.rules)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.datastore.preferences)
    ksp(libs.androidx.room.compiler)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
}

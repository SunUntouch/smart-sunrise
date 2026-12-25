plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.detekt) apply false
}

// Static analysis of both apps in one call: ./gradlew detektAll
// These are the tasks with type resolution. The plain `detekt` task runs without it and misses rules such as
// SuspendFunSwallowedCancellation or UnusedImport. Rules: config/detekt/detekt.yml, old findings:
// <module>/detekt-baseline-*.xml, reports: <module>/build/reports/detekt/.
tasks.register("detektAll") {
    group = "verification"
    description = "Runs detekt with type resolution over the main and test code of :app and :bridge"
    dependsOn(":app:detektDebug", ":app:detektDebugUnitTest", ":bridge:detektDebug", ":bridge:detektDebugUnitTest")
}

extension {
    name = "extensions/accuweather.mpe"
}

android {
    namespace = "app.mtndalepatches.extension"
    buildFeatures { buildConfig = true }
    sourceSets.getByName("main").java.srcDir("../../shared/settings-backup/src/main/java")
    defaultConfig {
        // The oldest Android the patched app runs on.
        minSdk = 29
        buildConfigField("String", "PATCH_BUNDLE_VERSION", "\"${rootProject.providers.gradleProperty("version").get()}\"")
    }
    compileSdk = 36
    buildToolsVersion = "36.0.0"
}

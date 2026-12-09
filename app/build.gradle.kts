plugins {
    id("com.android.application") version "8.9.2"
    id("org.jetbrains.kotlin.android") version "2.1.20"
}

android {
    namespace = "com.philipthamm.crimp360"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.philipthamm.crimp360"
        minSdk = 33
        targetSdk = 35
        versionCode = providers.gradleProperty("crimp360VersionCode").map(String::toInt).orElse(1).get()
        versionName = providers.gradleProperty("crimp360VersionName").orElse(providers.gradleProperty("crimp360Version")).get()
    }

    buildFeatures.buildConfig = true

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources.noCompress += "glb"
}

kotlin {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250107")
}

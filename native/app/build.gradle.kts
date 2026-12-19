import java.util.Properties

plugins {
    id("com.google.devtools.ksp")
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.gitlab.arturbosch.detekt")
}

val metadata = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}

android {
    namespace = "ru.dram.tabel.nativeapp"
    compileSdk = 36
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = metadata.getProperty("applicationId")
        minSdk = metadata.getProperty("minSdk").toInt()
        targetSdk = 35
        versionCode = metadata.getProperty("versionCode").toInt()
        versionName = metadata.getProperty("versionName")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        create("rc") {
            initWith(getByName("release"))
            applicationIdSuffix = metadata.getProperty("debugSuffix")
            versionNameSuffix = "-rc02"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
        debug {
            applicationIdSuffix = metadata.getProperty("debugSuffix")
            versionNameSuffix = "-rc02-debug"
        }
    }
    sourceSets["androidTest"].assets.srcDir("schemas")
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("detekt.yml"))
    autoCorrect = providers.gradleProperty("format").isPresent
}

dependencies {
    val compose = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(compose)
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.room:room-ktx:2.7.2")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("net.zetetic:sqlcipher-android:4.22.0") {
        // Use the SupportSQLite API and Kotlin runtime supplied by Room and the project.
        exclude(group = "androidx.sqlite")
        exclude(group = "org.jetbrains.kotlin")
    }
    ksp("androidx.room:room-compiler:2.7.2")
    androidTestImplementation("androidx.room:room-testing:2.7.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    detektPlugins("io.gitlab.arturbosch.detekt:detekt-formatting:1.23.7")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(compose)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}

tasks.withType<Test>().configureEach {
    inputs.files(rootProject.file("reference/parity.cjs"), rootProject.file("../assets/js/logic.js"))
    systemProperty("ranking.reference", rootProject.file("reference/parity.cjs").absolutePath)
}

ksp {
    arg("room.schemaLocation", file("schemas").absolutePath)
}

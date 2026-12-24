plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// GitHub geeft elke bouw een hoger nummer. Zo weet Android welke versie nieuwer is.
val bouwnummer = System.getenv("THUIS_BOUW")?.toIntOrNull() ?: 1

// De sleutel komt van GitHub Secrets. Hij staat nooit in deze map.
val sleutelBestand: String? = System.getenv("THUIS_SLEUTEL")

android {
    namespace = "nl.thuis.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "nl.thuis.app"
        minSdk = 28
        targetSdk = 34
        versionCode = bouwnummer
        versionName = "0.$bouwnummer"
        buildConfigField("String", "GITHUB", "\"lola-cola432/thuis\"")
    }

    buildFeatures { buildConfig = true }

    signingConfigs {
        if (sleutelBestand != null) {
            create("uitgave") {
                storeFile = file(sleutelBestand)
                storeType = "PKCS12"
                // Dit wachtwoord is niet geheim. Het sleutelbestand zelf is dat wel.
                storePassword = "thuis-sleutel"
                keyAlias = "thuis"
                keyPassword = "thuis-sleutel"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Zonder sleutel (testen): ondertekend met een wegwerpsleutel.
            signingConfig = signingConfigs.findByName("uitgave") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging { resources.excludes += listOf("kotlin/**", "META-INF/**", "DebugProbesKt.bin") }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.id", "google-kopie")
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        }
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

// Met opzet geen extra bibliotheken in de app zelf: zo blijft hij klein.
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
}

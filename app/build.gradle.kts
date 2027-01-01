import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.novatube"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.novatube.tv"
        minSdk = 23
        targetSdk = 35
        versionCode = 34
        versionName = "2.0.11"
    }

    buildTypes {
        release {
            // Ohne Minify: NewPipeExtractor (Rhino) braucht sonst eigene Regeln, und der Build soll sicher laufen.
            isMinifyEnabled = false
            isShrinkResources = false
            // Mit dem Debug-Schlüssel signiert, damit die APK direkt per Sideload installierbar ist.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // NewPipeExtractor nutzt Java-Zeit-APIs, die auf Android < 13 nachgereicht werden müssen.
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    // Unit-Tests laufen auf dem Build-Rechner: Android-Klassen liefern dort Standardwerte statt Fehler.
    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/INDEX.LIST",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/*.kotlin_module",
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    // Spielt das Baseline-Profil (src/main/baseline-prof.txt) beim ersten Start ein. Bei Sideload nötig,
    // weil Google Play das Profil sonst nicht verteilt.
    implementation(libs.androidx.profileinstaller)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons.core)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ui)

    implementation(libs.coil.compose)
    implementation(libs.okhttp)
    implementation(libs.tvprovider)
    implementation(libs.coroutines.android)

    implementation(libs.newpipe.extractor)

    // QR-Code für die Handy-Fernbedienung (reine Java-Bibliothek)
    implementation("com.google.zxing:core:3.5.3")
    // Tests (nur reine Logik, laufen im Build mit)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

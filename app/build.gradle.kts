plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Llave de firma fuera del código. Sin ella, la app se firma con la llave de pruebas.
val llave = System.getenv("WSTICKERS_LLAVE")?.let(::file)?.takeIf { it.exists() }

android {
    // No cambiar el identificador: Android la instalaría como otra app y WhatsApp perdería los paquetes.
    namespace = "com.wstickers.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.wstickers.app"
        resourceConfigurations += "es"
        minSdk = 26
        targetSdk = 35
        versionCode = 13
        versionName = "0.13"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        if (llave != null) create("personal") {
            storeFile = llave
            storePassword = System.getenv("WSTICKERS_CLAVE")
            keyAlias = "wstickers"
            keyPassword = System.getenv("WSTICKERS_CLAVE")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (llave != null) "personal" else "debug")
        }
    }
    // WhatsApp lee estos archivos directo del APK: no se pueden comprimir.
    androidResources { noCompress += listOf("webp", "opus", "m4a", "png", "ogg") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true // lo exige NewPipeExtractor antes de Android 13
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    dependenciesInfo { includeInApk = false }
    packaging { resources { excludes += listOf("META-INF/*.version", "META-INF/**/LICENSE*", "kotlin/**", "DebugProbesKt.bin",
        // Definiciones y traducciones de librerías que la app no usa.
        "google/protobuf/**", "**/*.proto", "org/mozilla/javascript/resources/Messages_*.properties") } }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.systemProperty("roborazzi.test.record", "true") }
    }
}

dependencies {
    // Solo la base de Compose, sin Material, para que la app pese poco.
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.9.3")

    // Recorta siluetas. El modelo lo baja y lo ejecuta Google Play en el teléfono.
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")

    // Busca y trae videos de YouTube. Es GPL: ver youtube/LEEME.md.
    implementation(project(":youtube"))
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.4")

    testImplementation(files("../youtube/libs/extractor-v0.27.2.jar"))
    testImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.32.2")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.32.2")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}

// NewPipeExtractor se compiló con un Kotlin más nuevo; las pruebas usan sus clases, que son de Java.
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().matching { "UnitTest" in it.name }
    .configureEach { compilerOptions.freeCompilerArgs.add("-Xskip-metadata-version-check") }

plugins { `java-library` }

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

// NewPipeExtractor v0.27.2 (GPL-3.0) y su lector de JSON, compilados desde su código: ver LEEME.md.
dependencies {
    implementation(files("libs/extractor-v0.27.2.jar", "libs/nanojson.jar"))
    implementation("org.jsoup:jsoup:1.24.1")
    implementation("com.google.code.findbugs:jsr305:3.0.2")
    implementation("com.google.protobuf:protobuf-javalite:4.37.0")
    implementation("org.mozilla:rhino:1.8.1")
    implementation("org.mozilla:rhino-engine:1.8.1")
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.0.21")
}

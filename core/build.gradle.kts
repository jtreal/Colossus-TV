// Modified for Colossus TV on 2026-12-26. See NOTICE and LICENSE.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}

dependencies {
    api(libs.okio)
    implementation(libs.moshi)
    implementation(libs.xz)
    implementation(libs.zxing.core)
    compileOnly(libs.xmlpull)

    testImplementation(libs.junit)
    testImplementation(libs.kxml2)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

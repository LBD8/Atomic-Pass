plugins {
    kotlin("jvm")
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    implementation(libs.bouncy.castle)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}

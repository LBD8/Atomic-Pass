plugins {
    kotlin("jvm")
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    implementation(libs.bouncy.castle)
    implementation(libs.kotlinx.serialization.json)

    // Fase 7: importación/exportación.
    // commons-csv: parseo y escritura CSV (RFC 4180) sin servicios de red.
    implementation(libs.commons.csv)
    // protobuf-javalite: runtime Lite para decodificar el payload de
    // migración de Google Authenticator (sin codegen, ver OtpauthMigration).
    implementation(libs.protobuf.javalite)

    testImplementation(libs.junit)
}

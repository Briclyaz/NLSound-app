plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_26
    targetCompatibility = JavaVersion.VERSION_26
}

dependencies {
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.junit)
}

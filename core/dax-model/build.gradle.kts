plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    val jvmOverride = (project.findProperty("jvmTargetOverride") as String?)?.toIntOrNull()
    val javaVer = if (jvmOverride != null) JavaVersion.toVersion(jvmOverride) else JavaVersion.VERSION_26
    sourceCompatibility = javaVer
    targetCompatibility = javaVer
}

dependencies {
    api(libs.kotlinx.serialization.json)
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.junit)
}

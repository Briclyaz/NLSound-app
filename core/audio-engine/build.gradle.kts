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
    api(project(":core:smartpa-engine"))
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

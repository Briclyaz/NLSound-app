plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    val jvmOverride = (project.findProperty("jvmTargetOverride") as String?)?.toIntOrNull()
    if (jvmOverride != null) {
        sourceCompatibility = JavaVersion.toVersion(jvmOverride)
        targetCompatibility = JavaVersion.toVersion(jvmOverride)
    } else {
        sourceCompatibility = JavaVersion.VERSION_26
        targetCompatibility = JavaVersion.VERSION_26
    }
}

dependencies {
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

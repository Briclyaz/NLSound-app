import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}

subprojects {
    // Local override for running unit tests on older JDKs (e.g. -PjvmTargetOverride=21)
    val jvmTargetOverride = (findProperty("jvmTargetOverride") as String?)?.toIntOrNull()

    tasks.withType<JavaCompile>().configureEach {
        if (jvmTargetOverride != null) {
            sourceCompatibility = jvmTargetOverride.toString()
            targetCompatibility = jvmTargetOverride.toString()
        }
    }

    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions {
            // Allow overriding the JVM target for local test runs on older JDKs
            // (project default is JVM 26); e.g. -PjvmTargetOverride=21
            jvmTarget.set(JvmTarget.valueOf(
                jvmTargetOverride?.let { "JVM_$it" } ?: "JVM_26"
            ))
            freeCompilerArgs.addAll(
                "-Xfull-value-classes",
                "-Xno-param-assertions",
                "-Xno-call-assertions",
                "-Xno-receiver-assertions",
            )
        }
    }
}

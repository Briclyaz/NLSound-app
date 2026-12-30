import com.android.build.api.variant.HostTestBuilder

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.nlsound.core.root"
    compileSdk {
        version = release(libs.versions.compileSdkMajor.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }
    buildToolsVersion = libs.versions.buildTools.get()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        val jvmOverride = (project.findProperty("jvmTargetOverride") as String?)?.toIntOrNull()
        if (jvmOverride != null) {
            sourceCompatibility = JavaVersion.toVersion(jvmOverride)
            targetCompatibility = JavaVersion.toVersion(jvmOverride)
        } else {
            sourceCompatibility = JavaVersion.VERSION_26
            targetCompatibility = JavaVersion.VERSION_26
        }
    }
}

androidComponents {
    beforeVariants(selector().withBuildType("release")) { variant ->
        variant.hostTests[HostTestBuilder.UNIT_TEST_TYPE]?.enable = true
    }
}

dependencies {
    api(project(":core:dax-model"))
    api(project(":core:audio-engine"))
    api(libs.libsu.core)
    api(libs.libsu.service)
    api(libs.libsu.nio)
    implementation(libs.kotlinx.coroutines.android)
    api(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

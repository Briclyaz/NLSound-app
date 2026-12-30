import com.android.build.api.variant.HostTestBuilder
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val localKeystoreProps = Properties().apply {
    val propsFile = rootProject.file("keystore.properties")
    if (propsFile.isFile) {
        propsFile.inputStream().use { load(it) }
    }
}

val localTelemetryProps = Properties().apply {
    listOf("local.properties", "telemetry.properties").forEach { fileName ->
        val propsFile = rootProject.file(fileName)
        if (propsFile.isFile) {
            propsFile.inputStream().use { load(it) }
        }
    }
}

fun resolveSigningValue(envName: String, propName: String): String? {
    return System.getenv(envName)?.takeIf { it.isNotBlank() }
        ?: localKeystoreProps.getProperty(propName)?.takeIf { it.isNotBlank() }
}

fun resolveTelemetryValue(envName: String, vararg propNames: String): String {
    providers.environmentVariable(envName).orNull?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    providers.gradleProperty(envName).orNull?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    for (propName in propNames) {
        localTelemetryProps.getProperty(propName)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    }
    return ""
}

fun escapeBuildConfigString(value: String): String =
    value.replace("\\", "\\\\").replace("\"", "\\\"")

val aptabaseAppKey = resolveTelemetryValue("APTABASE_APP_KEY", "appKey", "aptabase.appKey")
val aptabaseHost = resolveTelemetryValue("APTABASE_HOST", "host", "aptabase.host")

val releaseStorePath = resolveSigningValue("SIGNING_KEYSTORE_PATH", "storeFile")
val releaseStorePassword = resolveSigningValue("SIGNING_KEYSTORE_PASSWORD", "storePassword")
val releaseKeyAlias = resolveSigningValue("SIGNING_KEY_ALIAS", "keyAlias")
val releaseKeyPassword = resolveSigningValue("SIGNING_KEY_PASSWORD", "keyPassword")
val hasReleaseSigning = !releaseStorePath.isNullOrBlank() &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

val ciVersionCode = System.getenv("APP_VERSION_CODE")?.toIntOrNull()
val ciVersionName = System.getenv("APP_VERSION_NAME")?.takeIf { it.isNotBlank() }

android {
    namespace = "com.nlsound.app"
    compileSdk {
        version = release(libs.versions.compileSdkMajor.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }
    buildToolsVersion = libs.versions.buildTools.get()

    defaultConfig {
        applicationId = "com.nlsound.app"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = ciVersionCode ?: 200
        versionName = ciVersionName ?: "2.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "APTABASE_APP_KEY", "\"${escapeBuildConfigString(aptabaseAppKey)}\"")
        buildConfigField("String", "APTABASE_HOST", "\"${escapeBuildConfigString(aptabaseHost)}\"")

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    androidResources {
        localeFilters += listOf("en", "ru", "zh-rCN")
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        // Local release-like APK for iteration, signed with the debug key.
        create("releaseFast") {
            initWith(getByName("release"))
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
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

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/*.version",
                "META-INF/androidx/**/LICENSE.txt",
                "META-INF/kotlin-project-structure-metadata.json",
                "META-INF/com/android/build/gradle/app-metadata.properties",
                "META-INF/org/jetbrains/kotlinx/**",
                "kotlin/*.kotlin_builtins",
                "kotlin/**/*.kotlin_builtins",
                "**/*.kotlin_metadata",
                "DebugProbesKt.bin",
            )
        }
    }
}

androidComponents {
    beforeVariants(selector().withBuildType("releaseFast")) { variant ->
        variant.enableLint = false
    }
    beforeVariants(selector().withBuildType("release")) { variant ->
        variant.hostTests[HostTestBuilder.UNIT_TEST_TYPE]?.enable = true
    }
}

composeCompiler {
    includeSourceInformation = false
    includeTraceMarkers = false
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose_compiler_config.conf"))
}

kotlin {
    compilerOptions {
        val jvmOverride = (project.findProperty("jvmTargetOverride") as String?)?.toIntOrNull()
        jvmTarget.set(if (jvmOverride != null) JvmTarget.fromTarget(jvmOverride.toString()) else JvmTarget.JVM_26)
        freeCompilerArgs.addAll(
            "-Xfull-value-classes",
            "-Xno-param-assertions",
            "-Xno-call-assertions",
            "-Xno-receiver-assertions"
        )
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":core:dax-model"))
    implementation(project(":core:audio-engine"))
    implementation(project(":core:root-engine"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.foundation)

    implementation(libs.androidx.room3.runtime)
    ksp(libs.androidx.room3.compiler)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    debugImplementation(libs.androidx.compose.ui.tooling)

    constraints {
        implementation(libs.androidx.annotation)
        implementation(libs.androidx.annotation.experimental)
        implementation(libs.androidx.autofill)
        implementation(libs.androidx.collection)
        implementation(libs.androidx.compose.animation)
        implementation(libs.androidx.compose.runtime)
        implementation(libs.androidx.concurrent.futures)
        implementation(libs.androidx.customview.poolingcontainer)
        implementation(libs.androidx.graphics.shapes)
        implementation(libs.androidx.navigationevent.compose)
        implementation(libs.androidx.profileinstaller)
        implementation(libs.androidx.savedstate)
        implementation(libs.androidx.sqlite)
        implementation(libs.androidx.sqlite.async)
        implementation(libs.androidx.sqlite.framework)
        implementation(libs.androidx.startup.runtime)
        implementation(libs.androidx.tracing)
        implementation(libs.androidx.versionedparcelable)
        implementation(libs.androidx.window)
        implementation(libs.androidx.window.core)
        implementation(libs.jetbrains.annotations)
        implementation(libs.jspecify)
    }

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

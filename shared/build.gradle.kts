import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.sqldelight)
}

kotlin {
    android {
        namespace = "io.github.thyselfapp.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        // Packages composeResources into the app; off by default in the KMP library plugin.
        androidResources {
            enable = true
        }
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
        // Runs commonTest on the JVM as part of `check`.
        withHostTest {}
    }

    // Off by default: iOS needs macOS with Xcode. See gradle.properties.
    if (providers.gradleProperty("thyself.ios").orNull == "true") {
        iosArm64()
        iosSimulatorArm64()
        sourceSets.iosMain.dependencies {
            implementation(libs.sqldelight.native.driver)
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            // Its types are in the session's public API.
            api(libs.kotlinx.datetime)
            // Its Flow and scope types are in the store's public API.
            api(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.sqldelight.coroutines)
        }
        androidMain.dependencies {
            implementation(libs.sqldelight.android.driver)
            // How hard a backup's passphrase is to guess.
            implementation(libs.nbvcxz)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
        // The tests' database. It brings native libraries, so it stays out of the app.
        getByName("androidHostTest").dependencies {
            implementation(libs.sqldelight.sqlite.driver)
        }
    }
}

sqldelight {
    databases {
        create("ThyselfDatabase") {
            packageName = "io.github.thyselfapp.db"
            // Each released schema is kept as a .db file here, and migrations are checked against them.
            schemaOutputDirectory = file("src/commonMain/sqldelight/databases")
            verifyMigrations = true
        }
    }
}

compose.resources {
    packageOfResClass = "io.github.thyselfapp.shared.resources"
}

// Some tests read source files and the app's resources as text. As inputs, a change to one runs the tests again.
tasks.withType<Test>().configureEach {
    val sources = fileTree("src") {
        include("**/*.kt", "**/*.xml")
        // The schema task writes here, and no test reads it.
        exclude("commonMain/sqldelight/**")
    }
    inputs.files(sources, fileTree("../androidApp/src/main"))
        .withPropertyName("filesReadByTests")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

/*
 * Copyright (c) 2025 Olivier Patry
 *
 * Permission is hereby granted, free of charge, to any person obtaining
 * a copy of this software and associated documentation files (the "Software"),
 * to deal in the Software without restriction, including without limitation
 * the rights to use, copy, modify, merge, publish, distribute, sublicense,
 * and/or sell copies of the Software, and to permit persons to whom the Software
 * is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
 * OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 * IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY
 * CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT,
 * TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE
 * OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

plugins {
    alias(libs.plugins.jetbrains.kotlin.multiplatform)
    alias(libs.plugins.jetbrains.kotlin.serialization)
    alias(libs.plugins.jetbrains.kotlin.compose.compiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.compose.hot.reload)
    alias(libs.plugins.androidx.room)
    alias(libs.plugins.android.kotlin.multiplatform.library)
}

compose.resources {
    publicResClass = false
    packageOfResClass = "net.opatry.tasks.resources"
    generateResClass = auto
}

val ciBuild = (findProperty("ci") as? String).toBoolean()

kotlin {
    jvm()

    jvmToolchain(21)

    android {
        namespace = "net.opatry.tasks"
        compileSdk {
            version = release(libs.versions.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.minSdk.get().toInt()

        // required for Compose resources to be packaged
        androidResources.enable = true

        withHostTest {}

        // useful to allow using commonTest in Android instrumentation tests
        withDeviceTestBuilder {
            sourceSetTreeName = "test"
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }

    compilerOptions {
        // Common compiler options applied to all Kotlin source sets
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets.all {
        languageSettings.optIn("kotlin.time.ExperimentalTime")
    }

    sourceSets {
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.appcompat)

            implementation(libs.play.services.auth)
            implementation(libs.play.review)
            implementation(libs.androidx.datastore.preferences)
            implementation(libs.kotlinx.coroutines.play.services)

            // FIXME debug deps?
            implementation(libs.androidx.ui.tooling)
        }

        jvmMain.dependencies {
            implementation(project(":google:oauth-http"))
        }

        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)

            api(libs.kotlinx.datetime)
            implementation(libs.bundles.ktor.client)
            implementation(libs.slf4j.nop)
            implementation(project(":google:oauth"))
            implementation(project(":google:tasks"))

            implementation(libs.androidx.room.runtime)
            implementation(libs.androidx.sqlite.bundled)

            implementation(libs.jetbrains.compose.ui.tooling.preview)

            implementation(libs.jetbrains.compose.runtime)
            implementation(libs.jetbrains.compose.foundation)
            implementation(libs.jetbrains.compose.ui)
            implementation(libs.jetbrains.compose.material3)
            api(libs.jetbrains.compose.components.resources)
            implementation(libs.jetbrains.compose.material3.adaptive.navigation.suite)
            implementation(libs.compose.m3.adaptive)
            implementation(libs.compose.m3.adaptive.layout)
            implementation(libs.compose.m3.adaptive.navigation)
            implementation(libs.bundles.coil)

            implementation(libs.jetbrains.lifecycle.runtime.compose)
            implementation(libs.jetbrains.lifecycle.viewmodel.compose)
            implementation(libs.jetbrains.navigation3.ui)
            implementation(libs.jetbrains.navigationevent.compose)

            implementation(dependencies.platform(libs.koin.bom))
            implementation(libs.koin.core)
            implementation(libs.koin.core.viewmodel)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)

            implementation(libs.about.libraries.core)

            implementation(project(":tasks-core"))

            implementation(project(":lucide-icons"))

            if (ciBuild) {
                implementation(libs.ktor.monitor.logging.no.op)
            } else {
                implementation(libs.ktor.monitor.logging)
            }
        }

        commonTest.dependencies {
            implementation(kotlin("test"))

            implementation(libs.jetbrains.compose.ui.test)

            implementation(libs.ktor.client.mock)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.androidx.room.runtime)
            implementation(libs.androidx.room.testing)

            implementation(libs.koin.test)
        }

        jvmTest.dependencies {
            implementation(compose.desktop.currentOs)

            implementation(libs.bundles.mockito)
        }

        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.test.core)
            implementation(libs.androidx.test.runner)
            implementation(libs.androidx.ui.test.manifest)
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
    generateKotlin = true
}

dependencies {
    add("kspJvm", libs.androidx.room.compiler)
    add("kspAndroid", libs.androidx.room.compiler)

    add("androidRuntimeClasspath", libs.jetbrains.compose.ui.tooling)
}

tasks.withType<Test>().configureEach {
    if (name == "testAndroidHostTest") {
        exclude("**/ui/**", "**/data/**")
    }
}

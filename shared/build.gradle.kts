import org.gradle.kotlin.dsl.support.serviceOf

plugins {
    id(id = "shared")
    alias(notation = libs.plugins.kotlin.multiplatform)
    alias(notation = libs.plugins.kotlin.serialization)
    alias(notation = libs.plugins.android.library)
    alias(notation = libs.plugins.sentry)
    alias(notation = libs.plugins.kover)
}

/** Unpacks the Skia web runtime (skiko.mjs and skiko.wasm) the wasm test bundle imports, from the skiko variant of the wasm test classpath. */
val unpackTestSkikoRuntimeForWasmJs = tasks.register<Sync>(name = "unpackTestSkikoRuntimeForWasmJs") {
    val archives = serviceOf<ArchiveOperations>()
    val skikoRuntime = configurations.getByName("wasmJsTestRuntimeClasspath").incoming.artifactView {
        withVariantReselection()
        lenient(true)
        attributes { attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class.java, "skiko-runtime")) }
    }.files
    from(skikoRuntime.elements.map { files -> files.map { it.asFile }.filter { it.isFile && it.extension == "jar" }.map { archives.zipTree(it) } })
    include("skiko.mjs", "skiko.wasm")
    into(layout.buildDirectory.dir("skikoRuntime/wasmJsTest"))
}

kotlin {
    val (iosTargets, webTargets) = configureMultiplatformTargets(binary = false)

    sourceSets {
        val commonMain = getByName("commonMain") {
            dependencies {
                implementation(dependencyNotation = libs.bundles.shared.common)
            }
        }

        getByName("commonTest") {
            dependencies {
                implementation(dependencyNotation = projects.sharedTest)
                implementation(dependencyNotation = libs.bundles.shared.common.test)
            }
        }

        getByName("androidMain") {}

        val appleMain = create("appleMain") {
            dependsOn(other = commonMain)
        }
        iosTargets.forEach { iosTarget ->
            sourceSets.getByName("${iosTarget.name}Main").dependsOn(other = appleMain)
        }

        getByName("desktopMain") {}

        getByName("desktopTest") {}

        val webMain = create("webMain") {
            dependsOn(commonMain)
        }
        webTargets.forEach { webTarget ->
            sourceSets.getByName("${webTarget.name}Main").dependsOn(other = webMain)
        }

        getByName("wasmJsTest") {
            resources.srcDir(unpackTestSkikoRuntimeForWasmJs)
        }
    }
}

android {
    namespace = "$appId.shared"
    compileSdk { version = androidCompileSdk() }
    defaultConfig {
        minSdk = androidMinSdk
    }
    compileOptions {
        sourceCompatibility = javaVersion
        targetCompatibility = javaVersion
    }
}

kover {
    reports {
        filters {
            excludes {
                annotatedBy(
                    "kotlinx.serialization.Serializable",
                    "$appId.test.ExcludeFromTesting",
                )
                classes("**$**")
            }
        }
        total {
            html { onCheck = true }
            log { onCheck = true }
            verify {
                onCheck = true
                rule {
                    bound { minValue = 90 }
                }
            }
        }
    }
}

tasks.register("testSharedAndReport") {
    group = "verification"
    description = "Runs all shared tests and generates a Kover coverage report."

    dependsOn("test")
    finalizedBy("koverHtmlReport", "koverVerify")
}

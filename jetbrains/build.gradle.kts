import com.google.protobuf.gradle.id
import org.jetbrains.intellij.platform.gradle.TestFrameworkType

fun properties(key: String): String = providers.gradleProperty(key).get()

plugins {
    kotlin("jvm") version "1.9.25"
    id("org.jetbrains.intellij.platform") version "2.1.0"
    id("com.google.protobuf") version "0.9.4"
}

group = properties("pluginGroup")
version = properties("pluginVersion")

repositories {
    mavenCentral()
    intellijPlatform { defaultRepositories() }
}

kotlin {
    jvmToolchain(properties("javaVersion").toInt())
}

dependencies {
    intellijPlatform {
        create(properties("platformType"), properties("platformVersion"))
        instrumentationTools()
        pluginVerifier()
        zipSigner()
        testFramework(TestFrameworkType.Platform)
        // Terminal plugin gives us TerminalToolWindowManager.createLocalShellWidget,
        // used by IntellijIdeWorkspace.executeInTerminal. Bundled with every
        // IntelliJ Platform IDE since 2020.3, so no external download cost.
        bundledPlugin("org.jetbrains.plugins.terminal")
    }

    // gRPC
    implementation("io.grpc:grpc-netty-shaded:1.65.1")
    implementation("io.grpc:grpc-protobuf:1.65.1")
    implementation("io.grpc:grpc-stub:1.65.1")
    implementation("io.grpc:grpc-services:1.65.1")
    compileOnly("org.apache.tomcat:annotations-api:6.0.53") // @Generated for protoc
    implementation("com.google.protobuf:protobuf-java:3.25.3")
    implementation("com.google.protobuf:protobuf-java-util:3.25.3")

    // Kotlin coroutines for async glue
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")

    // Logging — IntelliJ already provides slf4j; we just use its Logger
    // (no slf4j-api here to avoid version conflicts)

    // Tests
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.3")
    testImplementation("io.grpc:grpc-testing:1.65.1")
    testImplementation("org.assertj:assertj-core:3.26.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.10.3")
}

intellijPlatform {
    pluginConfiguration {
        name = properties("pluginName")
        version = properties("pluginVersion")
        ideaVersion {
            sinceBuild = properties("pluginSinceBuild")
            untilBuild = properties("pluginUntilBuild")
        }
    }
    pluginVerification {
        ides { recommended() }
    }
}

protobuf {
    protoc {
        artifact = "com.google.protobuf:protoc:3.25.3"
    }
    plugins {
        id("grpc") {
            artifact = "io.grpc:protoc-gen-grpc-java:1.65.1"
        }
    }
    generateProtoTasks {
        all().forEach { task ->
            task.plugins { id("grpc") {} }
        }
    }
}

sourceSets {
    main {
        proto {
            // Reuse proto definitions from the monorepo root.
            srcDir(rootProject.file("../proto"))
        }
    }
}

/**
 * Generate a fresh FileDescriptorSet ourselves and place it on the classpath.
 *
 * `proto/descriptor_set.pb` checked into the monorepo is produced by an
 * unrelated tooling chain whose binary format has historically not round-tripped
 * through protobuf-java. The protobuf-gradle-plugin already shells out to
 * `protoc` for code generation; we add one extra invocation to emit a
 * `FileDescriptorSet` that we know we can parse.
 */
val generateProtoDescriptor by tasks.registering {
    val protoDir = rootProject.file("../proto")
    val outDir = layout.buildDirectory.dir("generated/resources/proto")
    val outFile = outDir.map { it.file("descriptor_set.pb") }
    inputs.dir(protoDir)
    outputs.file(outFile)

    dependsOn("extractIncludeProto", "extractProto")

    doLast {
        // Use the same protoc the protobuf plugin downloaded for codegen.
        val protocExec = configurations.getByName("protobufToolsLocator_protoc")
            .singleFile
        outFile.get().asFile.parentFile.mkdirs()
        val protoFiles = protoDir.walkTopDown()
            .filter { it.isFile && it.extension == "proto" }
            .map { it.relativeTo(protoDir).path }
            .toList()
        val wellKnownDir = layout.buildDirectory.dir("extracted-include-protos/main").get().asFile
        exec {
            workingDir = protoDir
            commandLine(
                listOf(
                    protocExec.absolutePath,
                    "--include_imports",
                    "--descriptor_set_out=${outFile.get().asFile.absolutePath}",
                    "-I", ".",
                    "-I", wellKnownDir.absolutePath,
                ) + protoFiles
            )
        }
    }
}

sourceSets.main {
    resources.srcDir(layout.buildDirectory.dir("generated/resources"))
}

tasks.named("processResources") { dependsOn(generateProtoDescriptor) }

/**
 * Copy webview-ui/build/ (the standalone-platform Vite bundle) into the plugin
 * resources under /webview/. Run `PLATFORM=standalone npm run build:webview`
 * from the repo root first; if the bundle is absent we emit a warning and
 * skip — the plugin still loads, the tool window just shows a placeholder.
 */
val copyWebviewAssets by tasks.registering(Copy::class) {
    val webviewBuild = rootProject.file("../webview-ui/build")
    onlyIf {
        if (webviewBuild.isDirectory) true
        else { logger.warn("webview-ui/build/ not found — skipping. Run 'PLATFORM=standalone npm run build:webview' to bundle the UI."); false }
    }
    from(webviewBuild)
    into(layout.buildDirectory.dir("generated/resources/webview"))
}

tasks.named("processResources") { dependsOn(copyWebviewAssets) }

/**
 * Copy `dist-standalone/` (cline-core daemon + node_modules + ripgrep binary)
 * into the plugin resources under `/cline-core/`. The plugin's launcher
 * resolves this path at runtime, falling back to the user-configured
 * `clineCorePath` if the bundle isn't there. Run
 * `npm run compile-standalone` first; missing bundles emit a warning and
 * downgrade to host-only mode.
 *
 * Excludes:
 *  - `extension/` symlink (development convenience pointing at the repo root)
 *  - `standalone.zip` (intermediate archive)
 */
val copyClineCore by tasks.registering(Copy::class) {
    val coreBuild = rootProject.file("../dist-standalone")
    onlyIf {
        if (coreBuild.isDirectory && coreBuild.resolve("cline-core.js").isFile) true
        else { logger.warn("dist-standalone/ not found — plugin will boot in host-only mode. Run 'npm run compile-standalone' to bundle cline-core."); false }
    }
    from(coreBuild) {
        exclude("extension")
        exclude("standalone.zip")
    }
    into(layout.buildDirectory.dir("generated/resources/cline-core"))
}

tasks.named("processResources") { dependsOn(copyClineCore) }

tasks {
    test {
        useJUnitPlatform()
        testLogging {
            events("passed", "skipped", "failed")
            showStandardStreams = false
        }
    }

    /**
     * Forward `-PclineDevtools=true` from the Gradle invocation into the
     * sandbox IDE's JVM as `-Dcline.devtools=true`. Using a Gradle project
     * property (`-P…`) instead of a system property (`-D…`) avoids two
     * footguns:
     *   1. The Gradle daemon caches system properties across invocations,
     *      so a stale `-Dcline.devtools=false` from an earlier run can leak
     *      into the IDE even when the user re-invokes without the flag.
     *   2. `-D…` set at the Gradle CLI lives only on the build JVM; reaching
     *      the IDE JVM requires explicit `runIde { systemProperty(...) }`
     *      forwarding anyway.
     *
     * Usage:
     *   ./gradlew runIde -PclineDevtools=true
     */
    runIde {
        val devtools = providers.gradleProperty("clineDevtools").orNull
        if (devtools != null) {
            systemProperty("cline.devtools", devtools)
        }
    }

    wrapper {
        gradleVersion = "8.10"
        distributionType = Wrapper.DistributionType.BIN
    }

    // Skip plugin verification by default — opt-in with `-PrunPluginVerifier=true`
    verifyPlugin {
        onlyIf { providers.gradleProperty("runPluginVerifier").orNull == "true" }
    }
}

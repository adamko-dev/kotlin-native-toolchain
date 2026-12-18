<picture>
  <img alt="Kotlin Native Toolchain" src="./media/banner.svg" style="margin: 1em">
</picture>

The Kotlin Native Toolchain Gradle plugin installs the tools required for Kotlin/Native development.
For example, installing `clang` for compiling C/C++ code to be compatible with Kotlin/Native.

It is easy to use, and cache-friendly.
<!-- TODO 'cache-friendly' means dependencies are downloaded via Gradle, so are cached by Gradle. -->

## Motivation

TL;DR: Compile C code to be used in Kotlin/Native code.

So, you have a C library that you want to use in Kotlin/Native code.
Unfortunately, the distributed library was compiled with newer compilation tools
that are incompatible with Kotlin/Native. So you need to compile the C code yourself.
However, you can't find the specific versions of the required tools!

Kotlin/Native gets around this by installing the specific compatible tools required to build C.
You can download them yourself, but then you need to install them correctly, and the files can be quite large so it's
slow to download them.

That's where Kotlin Native Toolchain comes in.

- Cacheable downloads.
- (list other benefits).

K/N uses C compilation tools (for example, `gcc` and `clang`), and specific versions of these tools are required.
Installing older versions of these tools on a machine is sometimes challenging.

<!-- TODO Grammar: 'K/N's solution is a pre-packaged ...'. -->
The default solution is a pre-packaged distribution of the required tools, named 'kotlin-native-prebuilt'.
Each K/N target and Kotlin version has a variant of the prebuilt distribution.
Kotlin Gradle plugin provisions distributions into `~/.konan/`, by default.
The default install tool (see [`org.jetbrains.kotlin:kotlin-native-utils`][DependencyDownloader.kt])
is not cache-friendly, and is quite tightly integrated into KGP.

Other Gradle plugins could rely on KGP to provision a kotlin-native-prebuilt distribution,
however, relying on KGP causes unnecessary coupling with K/N compilation, commonizer, and cinterop tasks.
It's hard to get the coupling right.
Problems manifest in strange compilation errors, (because KGP hasn't provisioned kotlin-native-prebuilt yet),
or IntelliJ import errors (because it's hard to trigger KGP's provisioning).

## Usage

#### Requirements

<!-- TODO Gradle 9.3+ is not enforced in code. Verify the minimum, or add a check. -->

- Gradle 9.3+
- Kotlin 2.0.0+ (Versions of kotlin-native-prebuilt prior to 2.0.0 were not published to Maven Central.)

#### Using in a project

Kotlin Native Toolchain is a Gradle plugin and can be applied to a project as follows:

```kotlin
// build.gradle.kts
import dev.adamko.kntoolchain.kotlinNativePrebuiltDependencies

plugins {
  id("dev.adamko.kotlin-native-toolchain") version "x.x.x"
}

repositories {
  kotlinNativePrebuiltDependencies()
}
```

The installed toolchain can be obtained using `knToolchain.provisionInstallation()`,
which returns a `Provider<ProvisionedKnToolchain>`.
`ProvisionedKnToolchain` contains the `installationDir`, `konanDataDir`, and the path to `runKonan`. **Important**: the
`Provider` must only be evaluated in the task execution phase.

<!-- TODO Document how the Kotlin version is chosen: defaults to the KGP version on the classpath (`project.properties`). If KGP is absent or the version is unknown, `version` is unset. Show `kotlinNativePrebuiltDistribution { version = ... }`. -->

The version is configurable. The version defaults to the latest stable Kotlin (based on KNT's awareness).
If Kotlin Gradle plugin is available, the KGP version is used.

<!-- TODO Document `compileTargets` (on the spec and on `ProvisionedKnToolchain`). -->
<!-- TODO Document the `knToolchain.runKonan()` shortcut. -->
<!-- TODO Two near-identical examples with no explanation. The first prints `{...}` braces copied from tests. Keep one, explain `inputs.dir(...)`. Show `import kotlin.io.path.*` (needed for `invariantSeparatorsPathString`). -->
<!-- TODO `inputs.dir(knToolchain.map { it.installationDir })` evaluates the provider when the task graph is calculated, contradicting the 'execution phase only' warning above. Fix the example or the warning. -->

```kotlin
val knToolchainUser by tasks.registering {
  val knToolchain = knToolchain.provisionInstallation()

  doLast {
    val knToolchain = knToolchain.get()
    println("knToolchain dir: {" + knToolchain.installationDir.invariantSeparatorsPathString + "}")
  }
}
```

```kotlin
val knToolchainUser by tasks.registering {
  val knToolchain = knToolchain.provisionInstallation()
  inputs.dir(knToolchain.map { it.installationDir })

  doLast {
    val knToolchain = knToolchain.get()
    println("knToolchain dir: " + knToolchain.installationDir.invariantSeparatorsPathString)
  }
}
```

#### Using in settings

The `dev.adamko.kotlin-native-toolchain` plugin can also be applied as a Settings plugin,
in a `settings.gradle.kts` file.

This has several advantages:

1. The `kotlinNativePrebuiltDependencies()` repository will be automatically added in
   `dependencyResolutionManagement {}`.

<!-- TODO False: `KnToolchainSettingsExtension` has no properties. `baseInstallDir` exists only on the project extension. Either add it to the settings extension, or fix the docs. -->
<!-- TODO Settings extension is registered as `knToolchains`, but the accessor and docs use `knToolchain`. Groovy DSL users can't find `knToolchain {}`. -->

2. The base installation directory can be configured via the `knToolchain {}` DSL.

<!-- TODO Name the task (`checkKnToolchains`), and mention it's wired into the root `check` task. 'install distributions' -> 'installed distributions'. -->

3. The plugin will register a task that will verify the checksums of the install distributions.

## Configuration

<!-- TODO 'configured using the settings plugin DSL' is false (see above). Project DSL: `knToolchain.baseInstallDir`. -->
<!-- TODO State the default location (`<gradle user home>/caches/kn-toolchains`). -->
The location of the installation directory can be configured using the settings plugin DSL,
or via the environment variable `KN_TOOLCHAINS_DIR`.

[DependencyDownloader.kt]: https://github.com/JetBrains/kotlin/blob/v2.1.21/native/utils/src/org/jetbrains/kotlin/konan/util/DependencyDownloader.kt

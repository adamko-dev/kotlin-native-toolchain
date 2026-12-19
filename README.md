<picture>
  <img alt="Kotlin Native Toolchain" src="./media/banner.svg" style="margin: 1em">
</picture>

A Gradle plugin that downloads and installs a Kotlin/Native `kotlin-native-prebuilt` distribution, including the toolchain dependencies (`clang`, `llvm-ar`, sysroots, etc.) for the selected compile targets.

Use it to compile C/C++ code that is compatible with Kotlin/Native, without depending on the Kotlin Gradle Plugin (KGP).

Downloads go through Gradle dependency resolution, so they are cached by Gradle.

## Requirements

- Gradle 9.3+
- Kotlin/Native 2.0.0+ (earlier `kotlin-native-prebuilt` versions are not on Maven Central)

## Setup

Plugin ID: `dev.adamko.kotlin-native-toolchain`. It can be applied to settings, projects, or both.

### Settings (recommended)

```kotlin
// settings.gradle.kts
plugins {
  id("dev.adamko.kotlin-native-toolchain") version "x.x.x"
}

dependencyResolutionManagement {
  repositories {
    mavenCentral() // kotlin-native-prebuilt distributions
  }
}
```

The settings plugin:

- adds the `kotlinNativePrebuiltDependencies()` repository to `dependencyResolutionManagement`,
- registers `checkKnToolchains` in the root project (wired into `check`), which verifies the checksums of installed toolchains.

It does not apply the plugin to projects. Apply it in each project that needs a toolchain.

### Project

```kotlin
// build.gradle.kts
import dev.adamko.kntoolchain.kotlinNativePrebuiltDependencies
import dev.adamko.kntoolchain.tools.data.KnCompileTarget

plugins {
  id("dev.adamko.kotlin-native-toolchain") // add `version "x.x.x"` if not applied in settings
}

// Only needed if the settings plugin isn't applied.
repositories {
  mavenCentral()
  kotlinNativePrebuiltDependencies()
}

knToolchain {
  kotlinNativePrebuiltDistribution {
    // Required: no targets are selected by default.
    compileTargets = setOf(KnCompileTarget.LinuxX64)
  }
}
```

## Using the toolchain

```kotlin
import kotlin.io.path.invariantSeparatorsPathString

val useToolchain by tasks.registering {
  val toolchain = knToolchain.provisionInstallation()

  doLast {
    // Evaluating the provider downloads and installs the toolchain, if needed.
    val tc = toolchain.get()
    println(tc.runKonan.invariantSeparatorsPathString)
  }
}
```

- `knToolchain.provisionInstallation()` returns `Provider<ProvisionedKnToolchain>`.
- `knToolchain.runKonan()` returns `Provider<Path>`, a shortcut for the `run_konan` script.
- **Only evaluate these providers during task execution** (e.g. in `doLast {}`, or a task action), because evaluating them downloads files. Passing them into task properties (`Property<Path>`) is fine.

`ProvisionedKnToolchain` properties:

- `buildPlatform`: the platform the toolchain runs on.
- `compileTargets`: the targets the toolchain was provisioned for.
- `konanDataDir`: the base directory of all installed distributions. Set `KONAN_DATA_DIR` to this.
- `installationDir`: the directory of this distribution.
- `runKonan`: path to `bin/run_konan` (`bin/run_konan.bat` on Windows).

Run the bundled tools with `run_konan <tool> <tool args>`, and set the `KONAN_DATA_DIR` environment variable:

```text
run_konan clang clang <konan target name> -c foo.c
run_konan llvm llvm-ar -r libfoo.a foo.o
```

On Windows, invoke `run_konan.bat` through `cmd.exe /c`.

See [`examples/c-compile-example`](examples/c-compile-example) for a complete example, compiling a C library for several K/N targets and using it with cinterop.

## Configuration

`knToolchain.kotlinNativePrebuiltDistribution`:

- `compileTargets`: no default, must be set, e.g. `setOf(KnCompileTarget.LinuxX64)` or `KnCompileTarget.allTargets`.
- `version`: defaults to the K/N version from the `kotlin.native.version` Gradle property, or from KGP if it's on the classpath. Otherwise `KnpVersion.latestRelease`.
- `buildPlatform`: defaults to the current host.

If the detected K/N version isn't supported by the plugin, the build fails. Set `version` explicitly, e.g. `version = KnpVersion.V2_3_0`, or update the plugin. `KnpVersion.allVersions` lists the supported versions.

`knToolchain.baseInstallDir`: where toolchains are installed, shared between projects. Defaults to the `KN_TOOLCHAINS_DIR` environment variable if set, otherwise `<user cache dir>/kn-toolchains`. The user cache dir is `$XDG_CACHE_HOME` if set (on any OS), otherwise:

- Linux: `~/.cache/`
- macOS: `~/Library/Caches/`
- Windows: `%APPDATA%/Caches/`

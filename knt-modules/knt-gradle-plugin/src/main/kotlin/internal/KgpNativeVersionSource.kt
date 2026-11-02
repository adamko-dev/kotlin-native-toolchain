package dev.adamko.kntoolchain.internal

import dev.adamko.kntoolchain.internal.utils.info
import java.util.*
import javax.inject.Inject
import org.gradle.api.logging.Logger
import org.gradle.api.logging.Logging
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.gradle.kotlin.dsl.of

/**
 * Detect the Kotlin/Native version used by the Kotlin Gradle Plugin.
 *
 * The version is determined, in order, from:
 *
 * 1. The `kotlin.native.version` Gradle property.
 *    KGP uses it to override the K/N version independently of the KGP version
 *    (see KGP `org.jetbrains.kotlin.gradle.internal.properties.NativeProperties`).
 * 2. The `kotlin.native.version` property in KGP's `project.properties` resource,
 *    which is KGP's default K/N version.
 *
 * This is best-effort. If the version can't be determined, the provider is absent.
 *
 * Use [KgpNativeVersionSource.Companion.kgpNativeVersion] to get a new instance.
 */
// TODO Detect if K/N compilation runs via the Kotlin Build Tools API (BTA), and if so use BTA's compiler version.
//      As of KGP 2.5.20-dev, BTA has no Native toolchain (only JVM, JS/Wasm, ABI validation, CRI),
//      and KGP only has `kotlin.js.runViaBuildToolsApi` and `kotlin.wasm.runViaBuildToolsApi`.
//      Possible future signals (guesses based on existing naming):
//      - a `kotlin.native.runViaBuildToolsApi` Gradle property (read via `providers.gradleProperty`, no KGP classes needed),
//      - a BTA `NativePlatformToolchain`, available via `KotlinToolchains.getToolchain(...)` on KGP's classloader.
//      Note: `KotlinTopLevelExtension.compilerVersion` (experimental, KGP 2.2.0+) only affects BTA platforms, not K/N.
internal abstract class KgpNativeVersionSource
@Inject
internal constructor() : ValueSource<String, KgpNativeVersionSource.Parameters> {

  interface Parameters : ValueSourceParameters {
    /**
     * Optional user defined Kotlin/Native version.
     *
     * Source: Gradle property `kotlin.native.version`
     */
    val kotlinNativeVersion: Property<String>
  }

  override fun obtain(): String? {
    val kotlinNativeVersion = parameters.kotlinNativeVersion.orNull

    val version: String? = if (kotlinNativeVersion != null) {
      kotlinNativeVersion
    } else {
      loadFromKgpProjectProperties()
    }

    logger.info { "KgpNativeVersionSource: $version" }
    return version
  }

  private fun loadFromKgpProjectProperties(): String? {
    // The resource is looked up via KNT's classloader, which may not see KGP
    // (e.g. if KNT is applied in settings, and KGP in a project buildscript).
    // This is accepted, because this source is best-effort.
    // Another jar's `project.properties` may be found instead, but it is unlikely to
    // contain `kotlin.native.version`, so the result is absent rather than incorrect.
    val classLoader = KgpNativeVersionSource::class.java.classLoader
    val inputStream = classLoader.getResourceAsStream(PROJECT_PROPERTIES_FILE_NAME)
    if (inputStream == null) {
      logger.info { "KgpNativeVersionSource: $PROJECT_PROPERTIES_FILE_NAME not found" }
      return null
    }

    val props = Properties()
    inputStream.use { props.load(it) }
    return props.getProperty("kotlin.native.version")
  }

  companion object {
    private const val PROJECT_PROPERTIES_FILE_NAME = "project.properties"
    private const val KOTLIN_NATIVE_VERSION_GRADLE_PROPERTY = "kotlin.native.version"

    private val logger: Logger = Logging.getLogger(KgpNativeVersionSource::class.java)

    // TODO Unknown versions: callers map the result onto `KnpVersion.allVersions`, and fall back to `KnpVersion.latestRelease`
    //      if there is no match. That silently provisions a toolchain that doesn't match KGP.
    //      If a version is detected but unknown, warn or fail with a clear error instead of falling back.
    //      This also applies to the user-defined `kotlin.native.version` Gradle property:
    //      a typo (e.g. `2.3.O`) or a version newer than KNT's data is replaced by `latestRelease` without notice,
    //      so an explicit user choice is ignored, and KGP may compile with a different K/N version than KNT provisions.
    fun ProviderFactory.kgpNativeVersion(): Provider<String> {
      return of(KgpNativeVersionSource::class) { spec ->
        spec.parameters.kotlinNativeVersion.set(gradleProperty(KOTLIN_NATIVE_VERSION_GRADLE_PROPERTY))
      }
    }
  }
}

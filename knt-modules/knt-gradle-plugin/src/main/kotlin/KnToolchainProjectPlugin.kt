package dev.adamko.kntoolchain

import dev.adamko.kntoolchain.KnToolchainProjectExtension.Companion.EXTENSION_NAME
import dev.adamko.kntoolchain.internal.KgpNativeVersionSource.Companion.kgpNativeVersion
import dev.adamko.kntoolchain.internal.KnToolchainsDirSource.Companion.knToolchainsDir
import dev.adamko.kntoolchain.internal.KnpDependenciesCoordsSpec.Companion.knpDependenciesCoordsSpec
import dev.adamko.kntoolchain.internal.KnpDependencyIvyCoordinates
import dev.adamko.kntoolchain.internal.KnpDistributionConfigurations
import dev.adamko.kntoolchain.internal.KnpDistributionDependencyCoordsSource.Companion.kotlinNativePrebuiltToolchainDependencySpec
import dev.adamko.kntoolchain.internal.utils.CACHE_DIR_TAG_FILENAME
import dev.adamko.kntoolchain.tools.data.KnBuildPlatform
import dev.adamko.kntoolchain.tools.data.KnpVersion
import java.io.File
import javax.inject.Inject
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.Dependency
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.kotlin.dsl.create

/**
 * Installs a Kotlin/Native prebuilt distribution, including all dependencies.
 */
abstract class KnToolchainProjectPlugin
@Inject
internal constructor(
  private val objects: ObjectFactory,
  private val providers: ProviderFactory,
) : Plugin<Project> {

  override fun apply(project: Project) {
    val extension = createKnToolchainExtension(
      project = project,
    )

    val knpConfigurations = KnpDistributionConfigurations(
      project = project,
    )

    configureKotlinNativePrebuiltTool(
      project = project,
      knpToolchainExtension = extension,
      knpConfigurations = knpConfigurations,
    )
  }

  internal fun createKnToolchainExtension(project: Project): KnToolchainProjectExtension {
    return project.extensions.create<KnToolchainProjectExtension>(EXTENSION_NAME).apply {

      baseInstallDir.convention(providers.knToolchainsDir())
      checksumsDir.convention(baseInstallDir.dir("checksums"))

      val currentOs = providers.systemProperty("os.name").map { osName ->
        when {
          osName.startsWith("Win")   -> KnBuildPlatform.OsFamily.Windows
          osName.startsWith("Linux") -> KnBuildPlatform.OsFamily.Linux
          osName.startsWith("Mac")   -> KnBuildPlatform.OsFamily.MacOs
          else                       -> error("Unknown OS: $osName")
        }
      }

      val currentArch = providers.systemProperty("os.arch").map { arch ->
        when (arch) {
          "amd64"   -> KnBuildPlatform.OsArch.X86_64
          "x86_64"  -> KnBuildPlatform.OsArch.X86_64
          "aarch64" -> KnBuildPlatform.OsArch.AArch64
          else      -> error("Unknown arch: $arch")
        }
      }

      kotlinNativePrebuiltDistribution.buildPlatform.convention(
        providers.zip(currentOs, currentArch) { os, arch ->
          KnBuildPlatform.allPlatforms.firstOrNull { platform ->
            platform.family == os && platform.arch == arch
          } ?: error("Unknown platform: $os/$arch")
        }
      )
      kotlinNativePrebuiltDistribution.version.convention(
        providers.kgpNativeVersion()
          .map { kgpNativeVersion ->
            val knpVersion = KnpVersion.allVersions.firstOrNull { it.version == kgpNativeVersion }
            if (knpVersion == null) {
              error(
                "Kotlin Native Toolchain does not support detected Kotlin/Native version '$kgpNativeVersion' " +
                    "(from the `kotlin.native.version` Gradle property, or the Kotlin Gradle Plugin).\n" +
                    "Supported versions: ${KnpVersion.allVersions.joinToString { it.version }}.\n" +
                    "Either set a supported version explicitly " +
                    "(e.g. `knToolchain.kotlinNativePrebuiltDistribution.version = KnpVersion.${KnpVersion.latestRelease.name}`), " +
                    "or update Kotlin Native Toolchain."
              )
            }
            knpVersion
          }
          .orElse(KnpVersion.latestRelease)
      )

      kotlinNativePrebuiltDistribution.coordinates.convention(
        providers.kotlinNativePrebuiltToolchainDependencySpec(
          buildPlatform = kotlinNativePrebuiltDistribution.buildPlatform,
          version = kotlinNativePrebuiltDistribution.version,
        )
      )

      kotlinNativePrebuiltDistribution.relativePathToRunKonan.convention(
        kotlinNativePrebuiltDistribution.buildPlatform.map { platform ->
          if (platform.family == KnBuildPlatform.OsFamily.Windows) "bin/run_konan.bat" else "bin/run_konan"
        }
      )

      kotlinNativePrebuiltDistribution.installFileExcludes.convention(
        setOf(
          "*/license/**",
          "*/licenses/**",
          "*/cache/**",
          "*/caches/**",
          "*/source/**",
          "*/sources/**",
          "*/NOTICE",
          "**/${CACHE_DIR_TAG_FILENAME}",
        )
      )
    }
  }

  private fun configureKotlinNativePrebuiltTool(
    project: Project,
    knpToolchainExtension: KnToolchainProjectExtension,
    knpConfigurations: KnpDistributionConfigurations,
  ) {

    val kotlinNativePrebuiltDependency: Provider<Dependency> =
      knpToolchainExtension.kotlinNativePrebuiltDistribution.coordinates.map { coords ->
        project.dependencies.create(coords)
      }

    knpConfigurations.knpDistribution.configure { c ->
      c.defaultDependencies { dependencies ->
        dependencies.addLater(kotlinNativePrebuiltDependency)
      }
    }

    knpToolchainExtension.kotlinNativePrebuiltDistribution.sourceArchive.convention(
      knpConfigurations.knpDistribution()
    )

    val knpPrebuiltDependencies: Provider<List<Dependency>> =
      providers.knpDependenciesCoordsSpec(
        knpSpec = knpToolchainExtension.kotlinNativePrebuiltDistribution,
      ).map { coords ->
        coords.map { knpDependency ->
          val coord = KnpDependencyIvyCoordinates.of(knpDependency)
          project.dependencies.create(coord.notation) {
            val coordArtifact = coord.artifact
            if (coordArtifact != null) {
              // If `coord.artifact` is present, it indicates module != artifact.
              // We must specify the artifact; otherwise Gradle assumes the
              // artifact name is the same as the module name.
              // Must clear artifacts first https://github.com/gradle/gradle/issues/33781
              artifacts.clear()
              artifact { artifact ->
                artifact.name = coordArtifact
                artifact.extension = coord.extension
                artifact.type = coord.extension
                artifact.classifier = coord.classifier
              }
            }
          }
        }
      }

    knpConfigurations.knpDistributionDependencies.configure { c ->
      c.defaultDependencies { dependencies ->
        dependencies.addAllLater(knpPrebuiltDependencies)
      }
    }

    knpToolchainExtension.kotlinNativePrebuiltDistribution.sourceDependencies.from(
      knpConfigurations.knpDistributionDependenciesResolver
    )
  }

  @IgnorableReturnValue
  private fun RegularFileProperty.convention(file: Provider<File>): RegularFileProperty =
    convention(objects.fileProperty().fileProvider(file))
}

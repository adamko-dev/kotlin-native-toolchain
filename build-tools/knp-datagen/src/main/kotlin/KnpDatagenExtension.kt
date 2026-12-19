package dev.adamko.kntoolchain.tools

import javax.inject.Inject
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider

abstract class KnpDatagenExtension
@Inject
internal constructor() {

  abstract val dataDir: DirectoryProperty

  internal val knpVariantsDataFile: Provider<RegularFile>
    get() = dataDir.file("KotlinNativePrebuiltVariants.json")

  /**
   * The committed `konan.properties` files and their metadata,
   * synced from the output of [dev.adamko.kntoolchain.tools.tasks.KonanPropertiesDownloadTask].
   */
  internal val konanPropertiesDir: Provider<Directory>
    get() = dataDir.dir("konan-properties")

  /**
   * The committed report, synced from the output of [dev.adamko.kntoolchain.tools.tasks.KonanDependenciesReportTask].
   */
  internal val konanDependenciesReportFile: Provider<RegularFile>
    get() = dataDir.file("KonanDependenciesReport.json")

  /**
   * The committed generated data, synced from the output of [dev.adamko.kntoolchain.tools.tasks.KnpDataGenTask].
   *
   * Contains a `kotlin` source directory and a `resources` directory.
   */
  abstract val generatedKnpDependenciesDataDir: DirectoryProperty

  /**
   * Re-discover the available kotlin-native-prebuilt distributions, and update [knpVariantsDataFile].
   */
  abstract val regenerateData: Property<Boolean>

  /**
   * Allow updating [generatedKnpDependenciesDataDir], [konanDependenciesReportFile], and [konanPropertiesDir]
   * if they differ from the generated data.
   * Otherwise, the build fails.
   *
   * Defaults to the Gradle property `knpDataAllowUpdate`.
   * Otherwise, `true` if [regenerateData] is enabled or when not running on CI.
   */
  abstract val allowUpdate: Property<Boolean>
}

package dev.adamko.kntoolchain.tools.tasks

import dev.adamko.kntoolchain.tools.internal.KonanDependenciesWorker
import dev.adamko.kntoolchain.tools.internal.datamodel.KonanDependenciesReport
import dev.adamko.kntoolchain.tools.internal.datamodel.KonanPropertiesMetadata
import dev.adamko.kntoolchain.tools.internal.datamodel.Platform
import dev.adamko.kntoolchain.tools.internal.json
import dev.adamko.kntoolchain.tools.internal.utils.checkSha256ChecksumContent
import java.nio.file.Path
import javax.inject.Inject
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.outputStream
import kotlin.io.path.readText
import kotlinx.serialization.json.encodeToStream
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.*
import org.gradle.api.tasks.PathSensitivity.RELATIVE
import org.gradle.kotlin.dsl.submit
import org.gradle.workers.WorkerExecutor

/**
 * Produces a [KonanDependenciesReport] file containing all required Konan dependencies.
 *
 * The dependencies must be installed into the `.konan` data dir.
 *
 * The dependencies are computed from the `konan.properties` files downloaded by [KonanPropertiesDownloadTask].
 * This task is slow, so it should only be run when the source data has changed
 * (e.g. when there's a new Kotlin version, or the knp-datagen code has changed).
 * No other task depends on it.
 * Run [KonanDependenciesReportSyncTask] to update the committed report.
 */
@CacheableTask
abstract class KonanDependenciesReportTask
@Inject
internal constructor(
  private val workers: WorkerExecutor,
) : DefaultTask() {

  /**
   * JSON data of Konan dependencies.
   *
   * See [KonanDependenciesReport].
   */
  @get:OutputFile
  abstract val reportFile: RegularFileProperty

  /**
   * The `konan.properties` file of each kotlin-native-prebuilt distribution,
   * and a [KonanPropertiesMetadata] file describing them.
   *
   * Produced by [KonanPropertiesDownloadTask].
   */
  @get:InputDirectory
  @get:PathSensitive(RELATIVE)
  abstract val konanPropertiesDir: DirectoryProperty

  /**
   * Individual results, per knp dist.
   *
   * Individual files produced by [KonanDependenciesWorker].
   * Will be aggregated into a single file [reportFile].
   */
  @LocalState
  protected val dataDir: Path =
    temporaryDir.resolve("data").toPath()

  /**
   * Needs to contain
   *
   * - `org.jetbrains.kotlin:kotlin-native-utils`
   * - `org.jetbrains.kotlin:kotlin-compiler-embeddable`
   */
  @get:Classpath
  abstract val workerClasspath: ConfigurableFileCollection

  /**
   * Data for a specific kotlin-native-prebuilt distribution.
   */
  private data class KnpDist(
    val version: String,
    val buildPlatform: Platform,
    val konanProperties: Path,
    val dependenciesData: Path,
  )

  @TaskAction
  protected fun action() {
    val knpDists = createKnpDists()

    computeKonanDependencies(knpDists)

    val allReports: List<KonanDependenciesReport> =
      knpDists.map { knpDist ->
        json.decodeFromString(
          KonanDependenciesReport.serializer(),
          knpDist.dependenciesData.readText(),
        )
      }

    val allData = allReports.flatMap { it.data }

    // aggregate dependenciesData for each dist into a single file
    val report = KonanDependenciesReport(allData)

    saveToJson(report)
  }

  private fun saveToJson(report: KonanDependenciesReport) {
    val reportFile = reportFile.get().asFile.toPath()

    reportFile.outputStream().use { sink ->
      json.encodeToStream(KonanDependenciesReport.serializer(), report, sink)
    }
  }

  /**
   * Create a [KnpDist] for each `konan.properties` file listed in the [KonanPropertiesMetadata].
   *
   * Fails if a file doesn't match the checksum in the metadata.
   */
  private fun createKnpDists(): List<KnpDist> {
    val konanPropertiesDir = konanPropertiesDir.get().asFile.toPath()
    val metadataFile = konanPropertiesDir.resolve(KonanPropertiesMetadata.FILE_NAME)
    val metadata = json.decodeFromString(KonanPropertiesMetadata.serializer(), metadataFile.readText())

    if (metadata.files.isEmpty()) {
      error("No konan.properties files listed in ${metadataFile.invariantSeparatorsPathString}")
    }

    logger.lifecycle("[$path] Creating ${metadata.files.size} knp distributions")

    return metadata.files.map { (fileName, entry) ->
      val konanProperties = konanPropertiesDir.resolve(fileName)
      konanProperties.checkSha256ChecksumContent(entry.konanPropertiesSha256, KonanPropertiesMetadata.FILE_NAME)
      KnpDist(
        version = entry.version,
        buildPlatform = entry.buildPlatform,
        konanProperties = konanProperties,
        dependenciesData = dataDir.resolve(fileName.removeSuffix(".properties") + "-dependencies.json"),
      )
    }
  }

  private fun computeKonanDependencies(knpDists: List<KnpDist>) {
    // Submit the work for every platform before waiting, so the platforms are computed in parallel.
    val workQueues = knpDists.groupBy { it.buildPlatform }
      .map { (platform, platformKnpDists) ->
        val workQueue = workers.processIsolation { spec ->
          spec.classpath.from(workerClasspath)
          spec.forkOptions {
            it.systemProperty("os.name", platform.osNameForJavaSystemProperty)
            it.systemProperty("os.arch", platform.osArch)
          }
        }
        platformKnpDists.forEach { knpDist ->
          workQueue.submit(KonanDependenciesWorker::class) {
            it.targetDependenciesReportFile.set(knpDist.dependenciesData.toFile())
            it.konanPropertiesFile.set(knpDist.konanProperties.toFile())
            it.distVersion.set(knpDist.version)
            it.buildPlatform.set(platform)
          }
        }
        workQueue
      }

    workQueues.forEach { it.await() }


    logger.lifecycle("[$path] Computed ${knpDists.size} konan dependencies")
  }

  companion object
}

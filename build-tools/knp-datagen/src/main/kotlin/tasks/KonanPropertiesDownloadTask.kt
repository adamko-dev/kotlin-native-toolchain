package dev.adamko.kntoolchain.tools.tasks

import dev.adamko.kntoolchain.tools.internal.HttpRangeSeekableByteChannel
import dev.adamko.kntoolchain.tools.internal.datamodel.KnpArchive
import dev.adamko.kntoolchain.tools.internal.datamodel.KonanPropertiesMetadata
import dev.adamko.kntoolchain.tools.internal.datamodel.KotlinNativePrebuiltData.ArchiveType
import dev.adamko.kntoolchain.tools.internal.extractKonanPropertiesFromTarGz
import dev.adamko.kntoolchain.tools.internal.extractKonanPropertiesFromZip
import dev.adamko.kntoolchain.tools.internal.json
import dev.adamko.kntoolchain.tools.internal.utils.checkSha256ChecksumContent
import dev.adamko.kntoolchain.tools.internal.utils.sha256ChecksumContent
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Path
import java.time.Duration
import kotlin.io.path.copyTo
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.api.tasks.PathSensitivity.RELATIVE
import org.gradle.work.DisableCachingByDefault

/**
 * Download the `konan.properties` file from each kotlin-native-prebuilt distribution archive.
 *
 * Only `konan/konan.properties` is read, and the archives are never stored:
 * - `.tar.gz` archives are streamed, and the download stops once the file is read.
 * - `.zip` archives are read with HTTP Range requests: the central directory, then only the file's entry.
 *
 * Files that are already in [committedDir] are reused instead of downloaded, if their checksum is valid.
 * Published archives never change, so a reused file is never downloaded again.
 *
 * Writes the files and a [KonanPropertiesMetadata] file to [outputDir].
 */
@DisableCachingByDefault(because = "Downloads from the network")
abstract class KonanPropertiesDownloadTask
internal constructor() : DefaultTask() {

  /**
   * The kotlin-native-prebuilt distribution archives,
   * encoded as `<version>:<classifier>@<archive type>`, e.g. `2.3.0:macos-aarch64@TarGz`.
   */
  @get:Input
  abstract val archives: ListProperty<String>

  /**
   * The committed `konan.properties` files and [KonanPropertiesMetadata].
   *
   * Files listed in the metadata are reused, instead of being downloaded again.
   *
   * The directory might not exist yet, so it's annotated with [InputFiles] instead of [InputDirectory].
   */
  @get:InputFiles
  @get:Optional
  @get:PathSensitive(RELATIVE)
  abstract val committedDir: DirectoryProperty

  /** The Maven repository that contains the kotlin-native-prebuilt distributions. Must end with `/`. */
  @get:Input
  abstract val mavenRepositoryUrl: Property<String>

  /** The `konan.properties` files, and [KonanPropertiesMetadata]. */
  @get:OutputDirectory
  abstract val outputDir: DirectoryProperty

  @TaskAction
  protected fun action() {
    val mavenRepositoryUrl = mavenRepositoryUrl.get()
    check(mavenRepositoryUrl.endsWith("/")) {
      "mavenRepositoryUrl must end with '/', but was $mavenRepositoryUrl"
    }

    val outputDir = outputDir.get().asFile
    outputDir.deleteRecursively()
    outputDir.mkdirs()

    val committedDir = committedDir.orNull?.asFile?.toPath()
    val committedMetadata = loadMetadata(committedDir)

    val entries = sortedMapOf<String, KonanPropertiesMetadata.Entry>()
    var downloaded = 0

    for (encodedArchive in archives.get()) {
      val archive = KnpArchive.decode(encodedArchive)
      val fileName = archive.konanPropertiesFileName
      check(fileName !in entries) {
        "Archives ${entries.getValue(fileName).archiveUrl} and ${archive.archiveFileName} would both be extracted to $fileName"
      }
      val outputFile = outputDir.toPath().resolve(fileName)

      val committedEntry = committedMetadata[fileName]
      if (committedDir != null && committedEntry != null) {
        val committedFile = committedDir.resolve(fileName)
        committedFile.checkSha256ChecksumContent(committedEntry.konanPropertiesSha256, KonanPropertiesMetadata.FILE_NAME)
        committedFile.copyTo(outputFile)
        entries[fileName] = committedEntry
      } else {
        entries[fileName] = download(mavenRepositoryUrl, archive, outputFile)
        downloaded++
      }
    }

    val metadata = KonanPropertiesMetadata(entries)
    outputDir.resolve(KonanPropertiesMetadata.FILE_NAME)
      .writeText(json.encodeToString(KonanPropertiesMetadata.serializer(), metadata))

    logger.lifecycle("[$path] reused ${entries.size - downloaded}, downloaded $downloaded konan.properties files")
  }

  private fun loadMetadata(dir: Path?): Map<String, KonanPropertiesMetadata.Entry> {
    if (dir == null) {
      return emptyMap()
    }
    val metadataFile = dir.resolve(KonanPropertiesMetadata.FILE_NAME)
    if (!metadataFile.exists()) {
      return emptyMap()
    }
    return json.decodeFromString(KonanPropertiesMetadata.serializer(), metadataFile.readText()).files
  }

  /** Stream [archive], and write its `konan.properties` file to [outputFile]. */
  private fun download(
    mavenRepositoryUrl: String,
    archive: KnpArchive,
    outputFile: Path,
  ): KonanPropertiesMetadata.Entry {
    val archiveUrl = mavenRepositoryUrl + archive.repositoryPath

    logger.lifecycle("[$path] downloading konan.properties from $archiveUrl")

    val konanProperties = when (archive.archiveType) {
      ArchiveType.TarGz -> {
        extractKonanPropertiesFromTarGz(openStream(archiveUrl))
      }

      ArchiveType.Zip,
      ArchiveType.Jar   -> {
        val channel = HttpRangeSeekableByteChannel(
          url = archiveUrl,
          connectTimeout = CONNECT_TIMEOUT,
          readTimeout = READ_TIMEOUT,
        )
        val content = extractKonanPropertiesFromZip(channel)
        logger.info("[$path] downloaded $archiveUrl using ${channel.requestCount} Range requests")
        content
      }
    }
    outputFile.writeBytes(konanProperties)

    // Maven Central publishes `.sha1` checksums for these artifacts, but not `.sha256`.
    val archiveSha1 = openStream("$archiveUrl.sha1").use { it.readAllBytes().decodeToString() }
      .trim()
      .substringBefore(" ")

    return KonanPropertiesMetadata.Entry(
      version = archive.version,
      buildPlatform = archive.buildPlatform,
      archiveUrl = archiveUrl,
      archiveSha1 = archiveSha1,
      konanPropertiesSha256 = outputFile.sha256ChecksumContent(),
    )
  }

  /**
   * Open a stream to download [url].
   *
   * Uses [HttpURLConnection] because its read timeout applies to every read,
   * so a download that stalls fails instead of blocking the build.
   * (`java.net.http.HttpClient` only times out while waiting for the response headers.)
   */
  private fun openStream(url: String): InputStream {
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    connection.connectTimeout = CONNECT_TIMEOUT.toMillis().toInt()
    connection.readTimeout = READ_TIMEOUT.toMillis().toInt()
    connection.instanceFollowRedirects = true

    val statusCode = connection.responseCode
    if (statusCode != HttpURLConnection.HTTP_OK) {
      connection.disconnect()
      error("Failed to download $url: HTTP $statusCode")
    }
    return connection.inputStream
  }

  companion object {
    private val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(30)
    private val READ_TIMEOUT: Duration = Duration.ofSeconds(60)
  }
}

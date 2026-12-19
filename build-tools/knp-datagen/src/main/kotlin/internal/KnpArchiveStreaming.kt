package dev.adamko.kntoolchain.tools.internal

import java.io.InputStream
import java.nio.channels.SeekableByteChannel
import java.util.zip.GZIPInputStream
import org.apache.commons.compress.archivers.ArchiveEntry
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipFile

/**
 * Read the `konan/konan.properties` file from a streamed `.tar.gz` kotlin-native-prebuilt distribution archive.
 *
 * The archive is read sequentially, and reading stops once the file is found,
 * so the rest of the archive is never read.
 *
 * Fails if the archive doesn't contain the file.
 *
 * @param archive The archive content. It is closed when this function returns,
 * which stops a download that is still in progress.
 */
internal fun extractKonanPropertiesFromTarGz(archive: InputStream): ByteArray {
  TarArchiveInputStream(GZIPInputStream(archive)).use { entries ->
    val konanProperties =
      entries.sequence().firstOrNull { it.isKonanProperties() }
        ?: error("$KONAN_PROPERTIES_PATH not found in tar.gz archive")
    return readKonanProperties(konanProperties, entries)
  }
}

private fun <T : ArchiveEntry> ArchiveInputStream<T>.sequence(): Sequence<T> =
  generateSequence { nextEntry }

/**
 * Read the `konan/konan.properties` file from a `.zip` kotlin-native-prebuilt distribution archive.
 *
 * Uses [ZipFile], which reads the central directory and then only the file's entry,
 * so with a channel that downloads on demand (e.g. [HttpRangeSeekableByteChannel])
 * only a small part of the archive is downloaded.
 *
 * Fails if the archive doesn't contain exactly one `konan/konan.properties` file.
 *
 * @param archive The archive content. It is closed when this function returns.
 */
internal fun extractKonanPropertiesFromZip(archive: SeekableByteChannel): ByteArray {
  // Zip slip (entries writing outside the target directory) isn't possible: nothing from the archive is written to disk.
  // Zip bombs are limited by readKonanProperties, which reads at most MAX_KONAN_PROPERTIES_SIZE bytes.
  // ZipFile still loads the whole central directory into memory,
  // so a crafted archive with a huge number of entries could use a lot of memory.
  // That's acceptable because the archives come from a trusted repository (Maven Central by default).
  ZipFile.builder()
    .setSeekableByteChannel(archive)
    // By default, ZipFile reads the local file header of every entry, which reads most of the archive.
    // Only the central directory is needed to find the entry.
    .setIgnoreLocalFileHeader(true)
    .get()
    .use { zipFile ->
      // Collect to a list: `entries` is an Enumeration, which can only be iterated once.
      val matches = zipFile.entries.asSequence().filter { it.isKonanProperties() }.toList()
      val entry = matches.singleOrNull()
        ?: error("Expected one $KONAN_PROPERTIES_PATH in zip archive, but found ${matches.map { it.name }}")
      return zipFile.getInputStream(entry).use { input ->
        readKonanProperties(entry, input)
      }
    }
}

private fun ArchiveEntry.isKonanProperties(): Boolean =
  !isDirectory && name.endsWith("/$KONAN_PROPERTIES_PATH")

/** Read the content of [entry] from [input], and fail if it is too large. */
private fun readKonanProperties(entry: ArchiveEntry, input: InputStream): ByteArray {
  val content = input.readNBytes(MAX_KONAN_PROPERTIES_SIZE + 1)
  check(content.size <= MAX_KONAN_PROPERTIES_SIZE) {
    "${entry.name} is larger than the maximum size of $MAX_KONAN_PROPERTIES_SIZE bytes"
  }
  return content
}

private const val KONAN_PROPERTIES_PATH = "konan/konan.properties"

/** `konan.properties` is about 40 KB, so anything much larger is not a real `konan.properties` file. */
private const val MAX_KONAN_PROPERTIES_SIZE = 1024 * 1024

package internal

import dev.adamko.kntoolchain.tools.internal.extractKonanPropertiesFromTarGz
import dev.adamko.kntoolchain.tools.internal.extractKonanPropertiesFromZip
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel
import org.junit.jupiter.api.Test

class KnpArchiveStreamingTest {

  @Test
  fun `konan properties should be extracted from tar gz`() {
    val archive = createTarGz(
      "kotlin-native-prebuilt-linux-x86_64-2.3.0/bin/kotlinc" to "binary",
      "kotlin-native-prebuilt-linux-x86_64-2.3.0/konan/konan.properties" to "compilerVersion=2.3.0",
      "kotlin-native-prebuilt-linux-x86_64-2.3.0/konan/platforms/linux_x64" to "other",
    )

    val result = extractKonanPropertiesFromTarGz(ByteArrayInputStream(archive))

    result.decodeToString() shouldBe "compilerVersion=2.3.0"
  }

  @Test
  fun `konan properties should be extracted from tar gz after long file names`() {
    val longName = "kotlin-native-prebuilt-linux-x86_64-2.3.0/" + "a".repeat(200) + "/file.txt"
    val archive = createTarGz(
      longName to "long",
      "kotlin-native-prebuilt-linux-x86_64-2.3.0/konan/konan.properties" to "compilerVersion=2.3.0",
    )

    val result = extractKonanPropertiesFromTarGz(ByteArrayInputStream(archive))

    result.decodeToString() shouldBe "compilerVersion=2.3.0"
  }

  @Test
  fun `konan properties should be extracted from zip`() {
    val archive = createZip(
      "kotlin-native-prebuilt-windows-x86_64-2.3.0/bin/kotlinc.bat" to "binary",
      "kotlin-native-prebuilt-windows-x86_64-2.3.0/konan/konan.properties" to "compilerVersion=2.3.0",
    )

    val result = extractKonanPropertiesFromZip(SeekableInMemoryByteChannel(archive))

    result.decodeToString() shouldBe "compilerVersion=2.3.0"
  }

  @Test
  fun `zip with more than one konan properties should fail`() {
    val archive = createZip(
      "a/konan/konan.properties" to "a",
      "b/konan/konan.properties" to "b",
    )

    val failure = shouldThrow<IllegalStateException> {
      extractKonanPropertiesFromZip(SeekableInMemoryByteChannel(archive))
    }

    failure.message shouldBe "Expected one konan/konan.properties in zip archive, but found [a/konan/konan.properties, b/konan/konan.properties]"
  }

  @Test
  fun `missing konan properties should fail`() {
    val archive = createTarGz(
      "kotlin-native-prebuilt-linux-x86_64-2.3.0/bin/kotlinc" to "binary",
    )

    val failure = shouldThrow<IllegalStateException> {
      extractKonanPropertiesFromTarGz(ByteArrayInputStream(archive))
    }

    failure.message shouldBe "konan/konan.properties not found in tar.gz archive"
  }

  companion object {
    private fun createTarGz(vararg entries: Pair<String, String>): ByteArray {
      val bytes = ByteArrayOutputStream()
      TarArchiveOutputStream(GZIPOutputStream(bytes)).use { tar ->
        tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
        for ((name, content) in entries) {
          val data = content.encodeToByteArray()
          val entry = TarArchiveEntry(name)
          entry.size = data.size.toLong()
          tar.putArchiveEntry(entry)
          tar.write(data)
          tar.closeArchiveEntry()
        }
      }
      return bytes.toByteArray()
    }

    internal fun createZip(vararg entries: Pair<String, String>): ByteArray {
      val bytes = ByteArrayOutputStream()
      ZipArchiveOutputStream(bytes).use { zip ->
        for ((name, content) in entries) {
          zip.putArchiveEntry(ZipArchiveEntry(name))
          zip.write(content.encodeToByteArray())
          zip.closeArchiveEntry()
        }
      }
      return bytes.toByteArray()
    }
  }
}

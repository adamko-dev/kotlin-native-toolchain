package dev.adamko.kntoolchain.internal

import dev.adamko.kntoolchain.tools.data.KnpDependency
import java.net.URI

/**
 * The coordinates of a [KnpDependency] in the Ivy repository defined by
 * [dev.adamko.kntoolchain.kotlinNativePrebuiltDependencies].
 *
 * Use [KnpDependencyIvyCoordinates.Companion.of] to create a new instance.
 */
internal data class KnpDependencyIvyCoordinates(
  val group: String,
  val module: String,
  val version: String,
  val classifier: String?,
  val extension: String,
  /** The name of the downloaded file, if it differs from [module]. */
  val artifact: String?,
) {

  /** Gradle dependency notation, `group:module:version[:classifier]@extension`. */
  val notation: String
    get() = buildString {
      append(group)
      append(":")
      append(module)
      append(":")
      append(version)
      if (classifier != null) {
        append(":")
        append(classifier)
      }
      append("@")
      append(extension)
    }

  companion object {
    private val fileNameRegex: Regex =
      Regex("""(?<fileId>.+)-(?<version>[\d.]+)(?:-(?<classifier>.+?))?\.(?<extension>[a-zA-Z0-9.]+)""")

    /** Split the URL of [dependency] into Ivy coordinates. See [fromUrl]. */
    fun of(dependency: KnpDependency): KnpDependencyIvyCoordinates =
      fromUrl(dependency.url)

    /**
     * Split [url] into Ivy coordinates.
     *
     * For example, `https://download.jetbrains.com/kotlin/native/libffi-3.2.1-2-linux-x86-64.tar.gz`
     * is converted to `kotlin.native:libffi-3.2.1-2-linux-x86:64@tar.gz`.
     */
    internal fun fromUrl(url: String): KnpDependencyIvyCoordinates {
      val urlPath = URI(url).path

      val fileName = urlPath.substringAfterLast("/", "")
      val match = fileNameRegex.matchEntire(fileName)
        ?: error("Invalid dependency file name: $fileName")

      val fileId = match.groups["fileId"]?.value
        ?: error("Missing 'fileId' in dependency file name: $fileName")
      val version = match.groups["version"]?.value
        ?: error("Missing 'version' in dependency file name: $fileName")
      val classifier = match.groups["classifier"]?.value // Optional, can be null
      val extension = match.groups["extension"]?.value
        ?: error("Missing 'extension' in dependency file name: $fileName")

      val groupPath = urlPath.removePrefix("/").substringBeforeLast("/", "")
      val groupPathElements = groupPath.split("/")

      // A directory containing a '.' can't be part of the group, because Ivy's [orgPath] would convert it to a '/'.
      // Instead, use the directory as the module, and the file ID as the artifact.
      val group: String
      val module: String
      val artifact: String?
      if ("." in groupPathElements.last()) {
        group = groupPathElements.dropLast(1).joinToString(".")
        module = groupPathElements.last()
        artifact = fileId
      } else {
        group = groupPathElements.joinToString(".")
        module = fileId
        artifact = null
      }

      return KnpDependencyIvyCoordinates(
        group = group,
        module = module,
        version = version,
        classifier = classifier,
        extension = extension,
        artifact = artifact,
      )
    }
  }
}

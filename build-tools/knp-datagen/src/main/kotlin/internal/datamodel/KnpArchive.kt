package dev.adamko.kntoolchain.tools.internal.datamodel

import dev.adamko.kntoolchain.tools.internal.datamodel.KotlinNativePrebuiltData.ArchiveType

/**
 * A kotlin-native-prebuilt distribution archive.
 *
 * Use [encode] and [decode] to pass it to a task as a plain string input.
 */
internal data class KnpArchive(
  /** The Kotlin version. */
  val version: String,
  /** The build platform, `$os-$arch`, e.g. `macos-aarch64`. */
  val classifier: String,
  val archiveType: ArchiveType,
) {
  /** The platform on which the distribution runs. */
  val buildPlatform: Platform
    get() = Platform(
      osFamily = classifier.substringBefore("-"),
      osArch = classifier.substringAfter("-"),
    )

  /** The archive file name, e.g. `kotlin-native-prebuilt-2.3.0-macos-aarch64.tar.gz`. */
  val archiveFileName: String
    get() = "kotlin-native-prebuilt-$version-$classifier${archiveType.fileExtension}"

  /** The archive path in a Maven repository. */
  val repositoryPath: String
    get() = "org/jetbrains/kotlin/kotlin-native-prebuilt/$version/$archiveFileName"

  /** The name of the extracted file, e.g. `kotlin-native-prebuilt-2.3.0-macos-aarch64-konan.properties`. */
  val konanPropertiesFileName: String
    get() = "kotlin-native-prebuilt-$version-$classifier-konan.properties"

  /** Encode as `<version>:<classifier>@<archive type>`, e.g. `2.3.0:macos-aarch64@TarGz`. */
  fun encode(): String =
    "$version$VERSION_SEPARATOR$classifier$ARCHIVE_TYPE_SEPARATOR${archiveType.name}"

  companion object {
    private const val VERSION_SEPARATOR = ":"
    private const val ARCHIVE_TYPE_SEPARATOR = "@"

    /** Decode a value created by [encode]. */
    fun decode(value: String): KnpArchive {
      val version = value.substringBefore(VERSION_SEPARATOR)
      val classifier = value.substringAfter(VERSION_SEPARATOR).substringBefore(ARCHIVE_TYPE_SEPARATOR)
      val archiveType = value.substringAfter(ARCHIVE_TYPE_SEPARATOR)
      return KnpArchive(
        version = version,
        classifier = classifier,
        archiveType = ArchiveType.valueOf(archiveType),
      )
    }
  }
}

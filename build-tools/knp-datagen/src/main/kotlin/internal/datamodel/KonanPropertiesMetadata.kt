package dev.adamko.kntoolchain.tools.internal.datamodel

import kotlinx.serialization.Serializable

/**
 * Describes the `konan.properties` files extracted from kotlin-native-prebuilt distributions.
 *
 * Stored as `metadata.json`, next to the extracted files.
 */
@Serializable
internal data class KonanPropertiesMetadata(
  /** Each extracted file, by file name. */
  val files: Map<String, Entry>,
) {

  @Serializable
  data class Entry(
    /** The Kotlin version of the distribution. */
    val version: String,
    /** The platform on which the distribution runs. */
    val buildPlatform: Platform,
    /** The URL of the distribution archive. */
    val archiveUrl: String,
    /**
     * The SHA-1 checksum of the distribution archive, as published by the repository in a `.sha1` file.
     *
     * Recorded for provenance only. It is **not** verified,
     * because only part of the archive is downloaded.
     * The download is only protected by HTTPS.
     */
    val archiveSha1: String,
    /** The SHA-256 checksum of the extracted `konan.properties` file. */
    val konanPropertiesSha256: String,
  )

  companion object {
    const val FILE_NAME = "metadata.json"
  }
}

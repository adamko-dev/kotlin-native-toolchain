package dev.adamko.kntoolchain.tools.internal.utils

import java.io.OutputStream.nullOutputStream
import java.nio.file.Path
import java.security.DigestOutputStream
import java.security.MessageDigest
import kotlin.io.path.exists
import kotlin.io.path.inputStream
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isRegularFile

//todo use https://github.com/adamko-dev/xxh3kt instead of MessageDigest

/**
 * Create an MD5 checksum for the content of the file if it exists.
 * Otherwise, return `null`.
 */
internal fun Path.md5ChecksumContentOrNull(): String? {
  if (!exists()) return null

  return md5ChecksumContent()
}

/**
 * Create an MD5 checksum for the content of the file.
 */
internal fun Path.md5ChecksumContent(): String =
  checksum(this, "MD5")

/**
 * Create a SHA-256 checksum for the content of the file.
 */
internal fun Path.sha256ChecksumContent(): String =
  checksum(this, "SHA-256")

/**
 * Fail if the file doesn't exist, or if the SHA-256 checksum of its content isn't [expected].
 *
 * @param source Where [expected] comes from, used in the error message.
 */
internal fun Path.checkSha256ChecksumContent(expected: String, source: String) {
  check(exists()) {
    "$invariantSeparatorsPathString is listed in $source, but does not exist"
  }
  val actual = sha256ChecksumContent()
  check(actual == expected) {
    "$invariantSeparatorsPathString has checksum $actual, but $source expects $expected"
  }
}

private fun checksum(path: Path, algorithm: String): String {
  val md = MessageDigest.getInstance(algorithm)

  require(path.isRegularFile()) {
    "Cannot checksum $path: it is not a regular file"
  }

  DigestOutputStream(nullOutputStream(), md).use { os ->
    path.inputStream().use {
      it.transferTo(os)
    }
  }

  return md.digest().toHexString()
}

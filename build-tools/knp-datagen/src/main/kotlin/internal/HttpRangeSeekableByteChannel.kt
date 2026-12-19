package dev.adamko.kntoolchain.tools.internal

import java.net.HttpURLConnection
import java.net.URI
import java.nio.ByteBuffer
import java.nio.channels.ClosedChannelException
import java.nio.channels.NonWritableChannelException
import java.nio.channels.SeekableByteChannel
import java.time.Duration

/**
 * A read-only [SeekableByteChannel] for a remote file, which downloads only the parts that are read,
 * using HTTP Range requests.
 *
 * The file is downloaded in blocks of [blockSize] bytes, and the last block is kept,
 * so many small sequential reads only need one request.
 *
 * Fails if the server doesn't support Range requests.
 */
internal class HttpRangeSeekableByteChannel(
  private val url: String,
  private val connectTimeout: Duration,
  private val readTimeout: Duration,
  private val blockSize: Int = DEFAULT_BLOCK_SIZE,
) : SeekableByteChannel {

  private val size: Long = requestSize()

  private var position: Long = 0
  private var open: Boolean = true

  /** The start of [block] in the file, or `-1` if no block has been downloaded yet. */
  private var blockStart: Long = -1
  private var block: ByteArray = ByteArray(0)

  /** The number of Range requests made. */
  var requestCount: Int = 0
    private set

  override fun read(dst: ByteBuffer): Int {
    checkOpen()
    if (position >= size) {
      return -1
    }

    var bytesRead = 0
    while (dst.hasRemaining() && position < size) {
      if (position !in blockStart until (blockStart + block.size)) {
        downloadBlock(position)
      }
      val offsetInBlock = (position - blockStart).toInt()
      val length = minOf(dst.remaining(), block.size - offsetInBlock)
      dst.put(block, offsetInBlock, length)
      position += length
      bytesRead += length
    }
    return bytesRead
  }

  override fun position(): Long {
    checkOpen()
    return position
  }

  override fun position(newPosition: Long): SeekableByteChannel {
    checkOpen()
    require(newPosition >= 0) { "Position must not be negative, but was $newPosition" }
    position = newPosition
    return this
  }

  override fun size(): Long {
    checkOpen()
    return size
  }

  override fun write(src: ByteBuffer): Int =
    throw NonWritableChannelException()

  override fun truncate(size: Long): SeekableByteChannel =
    throw NonWritableChannelException()

  override fun isOpen(): Boolean = open

  override fun close() {
    open = false
  }

  private fun checkOpen() {
    if (!open) {
      throw ClosedChannelException()
    }
  }

  /** Download the block that contains [position]. */
  private fun downloadBlock(position: Long) {
    val start = position - (position % blockSize)
    val end = minOf(start + blockSize, size) - 1

    val connection = openConnection("GET")
    connection.setRequestProperty("Range", "bytes=$start-$end")
    requestCount++

    try {
      val statusCode = connection.responseCode
      check(statusCode == HttpURLConnection.HTTP_PARTIAL) {
        "Expected HTTP ${HttpURLConnection.HTTP_PARTIAL} for Range request to $url, but was HTTP $statusCode. Does the server support Range requests?"
      }
      val content = connection.inputStream.use { it.readAllBytes() }
      val expectedLength = end - start + 1
      check(content.size.toLong() == expectedLength) {
        "Expected $expectedLength bytes from Range request to $url (bytes=$start-$end), but got ${content.size}"
      }
      blockStart = start
      block = content
    } finally {
      connection.disconnect()
    }
  }

  private fun requestSize(): Long {
    val connection = openConnection("HEAD")
    try {
      val statusCode = connection.responseCode
      check(statusCode == HttpURLConnection.HTTP_OK) {
        "Failed to get the size of $url: HTTP $statusCode"
      }
      val contentLength = connection.contentLengthLong
      check(contentLength >= 0) {
        "Failed to get the size of $url: missing Content-Length"
      }
      return contentLength
    } finally {
      connection.disconnect()
    }
  }

  private fun openConnection(method: String): HttpURLConnection {
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    connection.requestMethod = method
    connection.connectTimeout = connectTimeout.toMillis().toInt()
    connection.readTimeout = readTimeout.toMillis().toInt()
    connection.instanceFollowRedirects = true
    return connection
  }

  companion object {
    private const val DEFAULT_BLOCK_SIZE: Int = 1024 * 1024
  }
}

package internal

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.adamko.kntoolchain.tools.internal.HttpRangeSeekableByteChannel
import dev.adamko.kntoolchain.tools.internal.extractKonanPropertiesFromZip
import internal.KnpArchiveStreamingTest.Companion.createZip
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.time.Duration
import org.junit.jupiter.api.Test

class HttpRangeSeekableByteChannelTest {

  @Test
  fun `channel should read ranges of the remote file`() {
    val content = ByteArray(10_000) { (it % 251).toByte() }

    withServer(content, supportRanges = true) { url ->
      val channel = HttpRangeSeekableByteChannel(url, TIMEOUT, TIMEOUT, blockSize = 1024)

      channel.size() shouldBe 10_000

      channel.position(5_000)
      val buffer = ByteBuffer.allocate(3_000)
      channel.read(buffer) shouldBe 3_000
      buffer.array().toList() shouldBe content.copyOfRange(5_000, 8_000).toList()

      // 5000..7999 spans blocks 4, 5, 6, and 7
      channel.requestCount shouldBe 4

      channel.position(10_000)
      channel.read(ByteBuffer.allocate(10)) shouldBe -1
    }
  }

  @Test
  fun `zip entry should be read from remote file`() {
    val archive = createZip(
      "kotlin-native-prebuilt-windows-x86_64-2.3.0/bin/kotlinc.bat" to "x".repeat(100_000),
      "kotlin-native-prebuilt-windows-x86_64-2.3.0/konan/konan.properties" to "compilerVersion=2.3.0",
    )

    withServer(archive, supportRanges = true) { url ->
      val channel = HttpRangeSeekableByteChannel(url, TIMEOUT, TIMEOUT)

      val result = extractKonanPropertiesFromZip(channel)

      result.decodeToString() shouldBe "compilerVersion=2.3.0"
    }
  }

  @Test
  fun `server without Range support should fail`() {
    withServer(ByteArray(100), supportRanges = false) { url ->
      val channel = HttpRangeSeekableByteChannel(url, TIMEOUT, TIMEOUT)

      val failure = shouldThrow<IllegalStateException> {
        channel.read(ByteBuffer.allocate(10))
      }

      failure.message shouldBe "Expected HTTP 206 for Range request to $url, but was HTTP 200. Does the server support Range requests?"
    }
  }

  companion object {
    private val TIMEOUT: Duration = Duration.ofSeconds(10)

    /** Serve [content] from a local HTTP server, and call [block] with its URL. */
    private fun withServer(
      content: ByteArray,
      supportRanges: Boolean,
      block: (url: String) -> Unit,
    ) {
      val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
      server.createContext("/file") { exchange ->
        handle(exchange, content, supportRanges)
      }
      server.start()
      try {
        block("http://localhost:${server.address.port}/file")
      } finally {
        server.stop(0)
      }
    }

    private fun handle(exchange: HttpExchange, content: ByteArray, supportRanges: Boolean) {
      exchange.use {
        val range = exchange.requestHeaders.getFirst("Range")
        if (exchange.requestMethod == "HEAD") {
          exchange.responseHeaders.add("Content-Length", content.size.toString())
          exchange.sendResponseHeaders(200, -1)
        } else if (supportRanges && range != null) {
          val (start, end) = range.removePrefix("bytes=").split("-").map { it.toInt() }
          val part = content.copyOfRange(start, end + 1)
          exchange.responseHeaders.add("Content-Range", "bytes $start-$end/${content.size}")
          exchange.sendResponseHeaders(206, part.size.toLong())
          exchange.responseBody.write(part)
        } else {
          exchange.sendResponseHeaders(200, content.size.toLong())
          exchange.responseBody.write(content)
        }
      }
    }
  }
}

package dev.adamko.kntoolchain.tools.data

import java.io.Serializable as JavaIoSerializable

/**
 * A specific ancillary dependency for a kotlin-native-prebuilt distribution.
 *
 * For example, when building on macOS and targeting Linux a `gcc` dependency is required.
 */
data class KnpDependency internal constructor(
  /** The URL that [path] is relative to, e.g. `https://download.jetbrains.com/kotlin/native/`. */
  val baseUrl: String,
  /** The path of the dependency archive, relative to [baseUrl], e.g. `libffi-3.2.1-2-linux-x86-64.tar.gz`. */
  val path: String,
) : JavaIoSerializable {

  /** The download URL of the dependency archive. */
  val url: String
    get() = baseUrl + path
}

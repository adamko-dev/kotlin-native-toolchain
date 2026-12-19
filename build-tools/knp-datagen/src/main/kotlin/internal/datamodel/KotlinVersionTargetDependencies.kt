package dev.adamko.kntoolchain.tools.internal.datamodel

import kotlinx.serialization.Serializable

@Serializable
internal data class KotlinVersionTargetDependencies(
  val version: String,
  /** The platform on which the compilation tools are executed. */
  val buildPlatform: Platform,
  /** The platform that the compiler will generate code for. */
  val targetPlatform: KonanTargetData,
  /** The base URL of the dependencies, `dependenciesUrl` in `konan.properties`. */
  val dependenciesUrl: String,
  /** The download URLs of the required dependencies. Each starts with [dependenciesUrl]. */
  val dependencies: Set<String>,
)

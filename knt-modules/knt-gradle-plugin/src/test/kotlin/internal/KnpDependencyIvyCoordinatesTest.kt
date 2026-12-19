package dev.adamko.kntoolchain.internal

import dev.adamko.kntoolchain.tools.data.knDependencyData
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class KnpDependencyIvyCoordinatesTest {

  @Test
  fun `file in root directory`() {
    val coords = KnpDependencyIvyCoordinates.fromUrl(
      "https://download.jetbrains.com/kotlin/native/libffi-3.2.1-2-linux-x86-64.tar.gz"
    )

    coords.notation shouldBe "kotlin.native:libffi-3.2.1-2-linux-x86:64@tar.gz"
    coords.artifact shouldBe null
  }

  @Test
  fun `file with classifier`() {
    val coords = KnpDependencyIvyCoordinates.fromUrl(
      "https://download.jetbrains.com/kotlin/native/target-toolchain-2-linux-android_ndk.tar.gz"
    )

    coords.notation shouldBe "kotlin.native:target-toolchain:2:linux-android_ndk@tar.gz"
    coords.artifact shouldBe null
  }

  @Test
  fun `file in subdirectory`() {
    val coords = KnpDependencyIvyCoordinates.fromUrl(
      "https://download.jetbrains.com/kotlin/native/resources/llvm/19-x86_64-linux/llvm-19-x86_64-linux-essentials-103.tar.gz"
    )

    coords.notation shouldBe "kotlin.native.resources.llvm.19-x86_64-linux:llvm-19-x86_64-linux-essentials:103@tar.gz"
    coords.artifact shouldBe null
  }

  @Test
  fun `file in subdirectory containing a dot`() {
    val coords = KnpDependencyIvyCoordinates.fromUrl(
      "https://download.jetbrains.com/kotlin/native/resources/llvm/16.0.0-x86_64-linux/llvm-16.0.0-x86_64-linux-essentials-80.tar.gz"
    )

    coords.notation shouldBe "kotlin.native.resources.llvm:16.0.0-x86_64-linux:80@tar.gz"
    coords.artifact shouldBe "llvm-16.0.0-x86_64-linux-essentials"
  }

  @Test
  fun `all dependencies should be converted`() {
    knDependencyData.flatMap { it.dependencies }.toSet().forEach { dependency ->
      KnpDependencyIvyCoordinates.of(dependency)
    }
  }
}

package dev.adamko.kntoolchain.internal

import dev.adamko.kntoolchain.internal.KgpNativeVersionSource.Companion.kgpNativeVersion
import io.kotest.matchers.shouldBe
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class KgpNativeVersionSourceTest {

  @Test
  fun `when KGP is not on the classpath, expect version is absent`(
    @TempDir tmpDir: Path,
  ) {
    val project = ProjectBuilder.builder()
      .withProjectDir(tmpDir.toFile())
      .build()

    val kgpNativeVersion = project.providers.kgpNativeVersion()

    kgpNativeVersion.orNull shouldBe null
  }

  @Test
  fun `when kotlin_native_version Gradle property is set, expect property value is used`(
    @TempDir tmpDir: Path,
  ) {
    tmpDir.resolve("gradle.properties").writeText("kotlin.native.version=1.2.3-test")

    val project = ProjectBuilder.builder()
      .withProjectDir(tmpDir.toFile())
      .build()

    val kgpNativeVersion = project.providers.kgpNativeVersion()

    kgpNativeVersion.orNull shouldBe "1.2.3-test"
  }
}

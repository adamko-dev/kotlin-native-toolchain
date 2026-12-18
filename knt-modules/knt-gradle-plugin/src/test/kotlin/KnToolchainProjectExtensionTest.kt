package dev.adamko.kntoolchain

import dev.adamko.kntoolchain.tools.data.KnpVersion
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Path
import kotlin.io.path.writeText
import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir

class KnToolchainProjectExtensionTest {

  @TestFactory
  fun `test extension kotlinNativePrebuiltDistribution conventions`(): List<DynamicTest> {
    val project = ProjectBuilder.builder().build().also { project ->
      project.plugins.apply(KnToolchainPlugin::class.java)
    }

    val extension = project.extensions.findByType(KnToolchainProjectExtension::class.java)
    extension.shouldNotBeNull()

    val knpDist = extension.kotlinNativePrebuiltDistribution

    return listOf(
      dynamicTest("version") { knpDist.version.orNull shouldBe KnpVersion.latestRelease },
    )
  }

  @Test
  fun `when kotlin_native_version is a supported version, expect version convention uses it`(
    @TempDir tmpDir: Path,
  ) {
    val expected = KnpVersion.allVersions.first()
    val project = createProject(tmpDir, kotlinNativeVersion = expected.version)

    val extension = project.knToolchainExtension()

    extension.kotlinNativePrebuiltDistribution.version.get() shouldBe expected
  }

  @Test
  fun `when kotlin_native_version is an unsupported version, expect version convention fails`(
    @TempDir tmpDir: Path,
  ) {
    val project = createProject(tmpDir, kotlinNativeVersion = "1.2.3-unknown")

    val extension = project.knToolchainExtension()

    val exception = shouldThrowAny {
      extension.kotlinNativePrebuiltDistribution.version.get()
    }
    exception.allMessages() shouldContain "does not support detected Kotlin/Native version '1.2.3-unknown'"
  }

  @Test
  fun `when kotlin_native_version is an unsupported version, and version is set explicitly, expect explicit version`(
    @TempDir tmpDir: Path,
  ) {
    val project = createProject(tmpDir, kotlinNativeVersion = "1.2.3-unknown")

    val extension = project.knToolchainExtension()
    extension.kotlinNativePrebuiltDistribution.version.set(KnpVersion.latestRelease)

    extension.kotlinNativePrebuiltDistribution.version.get() shouldBe KnpVersion.latestRelease
  }

  companion object {
    private fun createProject(
      projectDir: Path,
      kotlinNativeVersion: String,
    ): Project {
      projectDir.resolve("gradle.properties").writeText("kotlin.native.version=$kotlinNativeVersion")

      val project = ProjectBuilder.builder()
        .withProjectDir(projectDir.toFile())
        .build()
      project.plugins.apply(KnToolchainPlugin::class.java)
      return project
    }

    private fun Project.knToolchainExtension(): KnToolchainProjectExtension {
      val extension = extensions.findByType(KnToolchainProjectExtension::class.java)
      extension.shouldNotBeNull()
      return extension
    }

    /** Gradle may wrap exceptions thrown in providers, so collect the messages of all causes. */
    private fun Throwable.allMessages(): String {
      val messages = mutableListOf<String>()
      var current: Throwable? = this
      while (current != null) {
        messages.add(current.message.orEmpty())
        current = current.cause
      }
      return messages.joinToString("\n")
    }
  }
}

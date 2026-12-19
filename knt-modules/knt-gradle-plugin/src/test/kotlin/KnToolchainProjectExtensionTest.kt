package dev.adamko.kntoolchain

import dev.adamko.kntoolchain.tools.data.KnBuildPlatform
import dev.adamko.kntoolchain.tools.data.KnCompileTarget
import dev.adamko.kntoolchain.tools.data.KnpVersion
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Path
import kotlin.io.path.exists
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

  @Test
  fun `kotlinNativePrebuiltDistribution DSL function configures the distribution spec`(
    @TempDir tmpDir: Path,
  ) {
    val project = createProject(tmpDir)

    val extension = project.knToolchainExtension()

    extension.kotlinNativePrebuiltDistribution { spec ->
      spec.buildPlatform.set(KnBuildPlatform.Windows.X86_64)
      spec.compileTargets.set(setOf(KnCompileTarget.LinuxX64))
    }

    val knpDist = extension.kotlinNativePrebuiltDistribution
    knpDist.buildPlatform.get() shouldBe KnBuildPlatform.Windows.X86_64
    knpDist.compileTargets.get() shouldBe setOf(KnCompileTarget.LinuxX64)
    // The default is derived from the configured build platform.
    knpDist.relativePathToRunKonan.get() shouldBe "bin/run_konan.bat"
  }

  @Test
  fun `runKonan does not install the toolchain until the provider is evaluated`(
    @TempDir tmpDir: Path,
  ) {
    val project = createProject(tmpDir.resolve("project"))

    val extension = project.knToolchainExtension()
    val baseInstallDir = tmpDir.resolve("kn-toolchains")
    extension.baseInstallDir.set(baseInstallDir.toFile())

    val runKonan = extension.runKonan()

    // Evaluating the provider would download the toolchain, so only check that creating it doesn't.
    runKonan.shouldNotBeNull()
    baseInstallDir.exists() shouldBe false
  }

  companion object {
    private fun createProject(
      projectDir: Path,
      kotlinNativeVersion: String? = null,
    ): Project {
      if (kotlinNativeVersion != null) {
        projectDir.resolve("gradle.properties")
          .writeText("kotlin.native.version=$kotlinNativeVersion")
      }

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

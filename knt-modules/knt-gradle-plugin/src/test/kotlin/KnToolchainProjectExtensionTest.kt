package dev.adamko.kntoolchain

import dev.adamko.kntoolchain.tools.data.KnpVersion
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory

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
}

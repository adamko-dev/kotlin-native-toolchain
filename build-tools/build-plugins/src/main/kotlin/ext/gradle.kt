package ext

import java.io.File
import kotlin.io.path.copyTo
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import org.gradle.api.Action
import org.gradle.api.Project
import org.gradle.api.artifacts.repositories.PasswordCredentials
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.ProjectLayout
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.gradle.kotlin.dsl.of
import org.gradle.plugins.ide.idea.model.IdeaModule

/**
 * Exclude directories containing
 *
 * - generated Gradle code,
 * - IDE files,
 * - Gradle config,
 *
 * so they don't clog up search results.
 */
fun IdeaModule.excludeProjectConfigurationDirs(
  layout: ProjectLayout,
  providers: ProviderFactory,
) {
  val excludedDirs = providers.of(IdeaExcludedDirectoriesSource::class) {
    parameters.projectDir.set(layout.projectDirectory)
  }

  excludeDirs.addAll(excludedDirs.get())
}

// We have to use a ValueSource to find the files, otherwise Gradle
// considers _all files_ an input for configuration cache
internal abstract class IdeaExcludedDirectoriesSource
  : ValueSource<Set<File>, IdeaExcludedDirectoriesSource.Parameters> {

  interface Parameters : ValueSourceParameters {
    val projectDir: DirectoryProperty
  }

  override fun obtain(): Set<File> {
    val projectDir = parameters.projectDir.get().asFile

    val dirsExcludedFromScanning = setOf(
      ".git",
      ".gradle",
      ".idea",
    )

    val excludedDirs = setOf(
      ".kotlin"
    )

    val generatedSrcDirs = setOf(
      "kotlin-dsl-accessors",
      "kotlin-dsl-external-plugin-spec-builders",
      "kotlin-dsl-plugins",
    )

    val generatedDirs = projectDir
      .walk()
      .onEnter {
        it.name !in dirsExcludedFromScanning
            && it.parentFile.name !in (excludedDirs union generatedSrcDirs)
      }
      .filter { it.isDirectory }
      .filter { it.name in excludedDirs || it.parentFile.name in excludedDirs }
      .flatMap { file ->
        file.walk().maxDepth(1).filter { it.isDirectory }.toList()
      }
      .toSet()

    // can't use buildSet {} https://github.com/gradle/gradle/issues/28325
    return mutableSetOf<File>().apply {
      addAll(generatedDirs)
      add(projectDir.resolve(".idea"))
      add(projectDir.resolve("gradle/wrapper"))
    }
  }
}

internal abstract class UpdateIdeaIconSource : ValueSource<Unit, UpdateIdeaIconSource.Parameters> {

  interface Parameters : ValueSourceParameters {
    val logo: RegularFileProperty
    val ideaIcon: RegularFileProperty
  }

  override fun obtain() {
    val ideaSyncActive = System.getProperty("idea.sync.active").toBoolean()
    if (!ideaSyncActive) return

    val ideaIcon = parameters.ideaIcon.get().asFile.toPath()
    // don't copy if `.idea/` doesn't exist, or the icon already exists
    if (!ideaIcon.parent.isDirectory()) return
    if (ideaIcon.isRegularFile()) return

    val logo = parameters.logo.get().asFile.toPath()
    logo.copyTo(ideaIcon)
  }
}

/**
 * Copy [logo] to `.idea/icon.svg`, so IntelliJ displays it as the project icon.
 */
fun Project.updateIdeaIcon(logo: RegularFile) {
  val updateIdeaIcon = providers.of(UpdateIdeaIconSource::class) {
    parameters.logo.set(logo)
    parameters.ideaIcon.set(layout.projectDirectory.file(".idea/icon.svg"))
  }

  // Trigger the side effect. The value is always Unit, so it never invalidates the configuration cache.
  updateIdeaIcon.orNull
}

// https://github.com/gradle/gradle/issues/20925
fun ProviderFactory.credentialsAction(
  repositoryName: String
): Provider<Action<PasswordCredentials>> = zip(
  gradleProperty("${repositoryName}Username"),
  gradleProperty("${repositoryName}Password"),
) { user, pass ->
  Action<PasswordCredentials> {
    username = user
    password = pass
  }
}

package dev.adamko.kntoolchain.tools.tasks

import dev.adamko.kntoolchain.tools.KnpDatagenPlugin.Companion.ALLOW_UPDATE_PROPERTY
import dev.adamko.kntoolchain.tools.internal.utils.readNormalisedText
import javax.inject.Inject
import kotlin.io.path.exists
import kotlin.io.path.invariantSeparatorsPathString
import org.gradle.api.DefaultTask
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.work.DisableCachingByDefault
import org.gradle.work.NormalizeLineEndings

/**
 * Copy the report produced by [KonanDependenciesReportTask] to the committed report file.
 *
 * If the generated report differs from the committed report, the task fails,
 * unless [allowUpdate] is enabled.
 *
 * Motivation: prevent accidentally not committing updates.
 */
@DisableCachingByDefault(because = "Basic file copy")
abstract class KonanDependenciesReportSyncTask
@Inject
internal constructor(
  private val fs: FileSystemOperations,
) : DefaultTask() {

  /** The report produced by [KonanDependenciesReportTask]. */
  @get:InputFile
  @get:PathSensitive(NONE)
  @get:NormalizeLineEndings
  abstract val generatedReportFile: RegularFileProperty

  /** The committed report file. It will be replaced. */
  @get:OutputFile
  abstract val committedReportFile: RegularFileProperty

  /**
   * If `true`, update [committedReportFile] when it differs from [generatedReportFile].
   * Otherwise, fail.
   */
  @get:Input
  abstract val allowUpdate: Property<Boolean>

  init {
    onlyIf("committed report differs from generated report") {
      !isGeneratedReportEqualToCommitted()
    }
  }

  @TaskAction
  protected fun action() {
    val committedReportFile = committedReportFile.get().asFile

    if (!allowUpdate.get()) {
      error(
        buildString {
          appendLine("Committed report ${committedReportFile.toPath().invariantSeparatorsPathString} is out of date.")
          append("Re-run with -P$ALLOW_UPDATE_PROPERTY=true to update it, then commit the changes.")
        }
      )
    }

    logger.lifecycle("[$path] updating committed report ${committedReportFile.toPath().invariantSeparatorsPathString}")

    fs.copy { spec ->
      spec.from(generatedReportFile)
      spec.into(committedReportFile.parentFile)
      spec.rename { committedReportFile.name }
    }
  }

  /** `true` if the committed report has the same content as the generated report, ignoring line endings. */
  private fun isGeneratedReportEqualToCommitted(): Boolean {
    val generated = generatedReportFile.get().asFile.toPath()
    val committed = committedReportFile.get().asFile.toPath()
    if (!committed.exists()) {
      return false
    }
    return generated.readNormalisedText() == committed.readNormalisedText()
  }
}

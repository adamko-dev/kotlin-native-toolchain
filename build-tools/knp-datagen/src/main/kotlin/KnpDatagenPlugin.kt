package dev.adamko.kntoolchain.tools

import dev.adamko.kntoolchain.tools.internal.BuildConstants
import dev.adamko.kntoolchain.tools.internal.KotlinNativePrebuiltDataSource
import dev.adamko.kntoolchain.tools.internal.MAVEN_CENTRAL_URL
import dev.adamko.kntoolchain.tools.internal.datamodel.KnpArchive
import dev.adamko.kntoolchain.tools.internal.datamodel.KotlinNativePrebuiltData
import dev.adamko.kntoolchain.tools.internal.utils.isCi
import dev.adamko.kntoolchain.tools.internal.utils.not
import dev.adamko.kntoolchain.tools.tasks.KnpDataGenTask
import dev.adamko.kntoolchain.tools.tasks.KnpDataSyncTask
import dev.adamko.kntoolchain.tools.tasks.KonanDependenciesReportSyncTask
import dev.adamko.kntoolchain.tools.tasks.KonanDependenciesReportTask
import dev.adamko.kntoolchain.tools.tasks.KonanPropertiesDownloadTask
import javax.inject.Inject
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.DependencyScopeConfiguration
import org.gradle.api.artifacts.ResolvableConfiguration
import org.gradle.api.attributes.Usage.JAVA_RUNTIME
import org.gradle.api.attributes.Usage.USAGE_ATTRIBUTE
import org.gradle.api.file.ProjectLayout
import org.gradle.api.logging.Logger
import org.gradle.api.logging.Logging
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.tasks.TaskProvider
import org.gradle.kotlin.dsl.*

abstract class KnpDatagenPlugin
@Inject
internal constructor(
  private val providers: ProviderFactory,
  private val layout: ProjectLayout,
  private val objects: ObjectFactory,
) : Plugin<Project> {

  override fun apply(project: Project) {
    val knpDataExt: KnpDatagenExtension =
      createExtension(
        project = project,
      )

    val kotlinNativePrebuiltData: Provider<KotlinNativePrebuiltData> =
      providers.of(KotlinNativePrebuiltDataSource::class) { spec ->
        spec.parameters.regenerateData.set(knpDataExt.regenerateData)
        spec.parameters.workDir.set(layout.buildDirectory.dir("temp/KotlinNativePrebuiltDataSource"))
        spec.parameters.knpVariantsDataFile.set(knpDataExt.knpVariantsDataFile)
      }

    val konanPropertiesDownloadTask =
      registerKonanPropertiesDownloadTask(
        project = project,
        knpDataExt = knpDataExt,
        kotlinNativePrebuiltData = kotlinNativePrebuiltData,
      )

    registerKonanPropertiesSyncTask(
      project = project,
      knpDataExt = knpDataExt,
      konanPropertiesDownloadTask = konanPropertiesDownloadTask,
    )

    val konanDependenciesReportTask =
      registerKonanDependenciesReportTask(
        project = project,
        konanPropertiesDownloadTask = konanPropertiesDownloadTask,
      )

    registerKonanDependenciesReportSyncTask(
      project = project,
      knpDataExt = knpDataExt,
      konanDependenciesReportTask = konanDependenciesReportTask,
    )

    val knpDataGenTask =
      registerKnpDataGenTask(
        project = project,
        knpDataExt = knpDataExt,
      )

    registerKnpDataSyncTask(
      project = project,
      knpDataExt = knpDataExt,
      knpDataGenTask = knpDataGenTask,
    )

    val konanDependenciesReportTaskClasspathResolver =
      registerKonanDependenciesReportTaskClasspathResolver(
        project = project,
      )

    configureTaskConventions(
      project = project,
      konanDependenciesReportTaskClasspathResolver = konanDependenciesReportTaskClasspathResolver,
    )
  }

  private fun createExtension(project: Project): KnpDatagenExtension {
    return project.extensions.create("knpDatagen", KnpDatagenExtension::class).also { ext ->
      ext.dataDir.convention(layout.projectDirectory.dir("knt-data"))
      ext.generatedKnpDependenciesDataDir.convention(
        layout.projectDirectory.dir("src/mainGenerated/")
      )
      ext.regenerateData.convention(
        providers.gradleProperty("kntRegenerate")
          .map(String::toBoolean)
          .orElse(false)
      )
      ext.allowUpdate.convention(
        providers.gradleProperty(ALLOW_UPDATE_PROPERTY)
          .map(String::toBoolean)
          .orElse(
            ext.regenerateData.zip(providers.isCi()) { regenerate, isCi -> regenerate || !isCi }
          )
      )
    }
  }

  @Suppress("UnstableApiUsage")
  private fun registerKonanDependenciesReportTaskClasspathResolver(
    project: Project,
  ): NamedDomainObjectProvider<ResolvableConfiguration> {
    val konanDependenciesReportTaskClasspath: NamedDomainObjectProvider<DependencyScopeConfiguration> =
      project.configurations.dependencyScope("konanDependenciesReportTaskClasspath") { c ->
        c.defaultDependencies { deps ->
          deps.addAll(
            listOf(
              "org.jetbrains.kotlin:kotlin-native-utils:${BuildConstants.kotlinVersion}",
              "org.jetbrains.kotlin:kotlin-compiler-embeddable:${BuildConstants.kotlinVersion}",
            ).map(project.dependencies::create)
          )
        }
      }

    return project.configurations.resolvable(konanDependenciesReportTaskClasspath.name + "Resolver") { c ->
      c.extendsFrom(konanDependenciesReportTaskClasspath.get())
      c.attributes.attribute(USAGE_ATTRIBUTE, objects.named(JAVA_RUNTIME))
    }
  }

  //region TASKS

  private fun registerKonanPropertiesDownloadTask(
    project: Project,
    knpDataExt: KnpDatagenExtension,
    kotlinNativePrebuiltData: Provider<KotlinNativePrebuiltData>,
  ): TaskProvider<KonanPropertiesDownloadTask> {
    val archives = kotlinNativePrebuiltData.map { data ->
      val encodedArchives = data.data.flatMap { (kotlinVersion, variants) ->
        variants.map { variant ->
          val archive = KnpArchive(
            version = kotlinVersion.toString(),
            classifier = variant.classifier,
            archiveType = variant.archiveType,
          )
          archive.encode()
        }
      }
      // Sort, so the task input doesn't depend on the iteration order of the data.
      encodedArchives.sorted()
    }

    return project.tasks.register("konanPropertiesDownload", KonanPropertiesDownloadTask::class) { task ->
      task.archives.convention(archives)
      task.committedDir.convention(knpDataExt.konanPropertiesDir)
      task.mavenRepositoryUrl.convention(MAVEN_CENTRAL_URL)
      task.outputDir.convention(layout.buildDirectory.dir("generated/konan-properties"))
    }
  }

  private fun registerKonanPropertiesSyncTask(
    project: Project,
    knpDataExt: KnpDatagenExtension,
    konanPropertiesDownloadTask: TaskProvider<KonanPropertiesDownloadTask>,
  ) {
    project.tasks.register("konanPropertiesSync", KnpDataSyncTask::class) { task ->
      task.generatedDataDir.convention(konanPropertiesDownloadTask.flatMap { it.outputDir })
      task.committedDataDir.convention(knpDataExt.konanPropertiesDir)
      task.allowUpdate.convention(knpDataExt.allowUpdate)
    }
  }

  private fun registerKonanDependenciesReportTask(
    project: Project,
    konanPropertiesDownloadTask: TaskProvider<KonanPropertiesDownloadTask>,
  ): TaskProvider<KonanDependenciesReportTask> {
    return project.tasks.register("konanDependenciesReport", KonanDependenciesReportTask::class) { task ->
      task.konanPropertiesDir.convention(konanPropertiesDownloadTask.flatMap { it.outputDir })
      task.reportFile.convention(layout.buildDirectory.file("generated/konan-dependencies-report/KonanDependenciesReport.json"))
    }
  }

  private fun registerKonanDependenciesReportSyncTask(
    project: Project,
    knpDataExt: KnpDatagenExtension,
    konanDependenciesReportTask: TaskProvider<KonanDependenciesReportTask>,
  ) {
    project.tasks.register("konanDependenciesReportSync", KonanDependenciesReportSyncTask::class) { task ->
      task.generatedReportFile.convention(konanDependenciesReportTask.flatMap { it.reportFile })
      task.committedReportFile.convention(knpDataExt.konanDependenciesReportFile)
      task.allowUpdate.convention(knpDataExt.allowUpdate)
    }
  }

  private fun registerKnpDataGenTask(
    project: Project,
    knpDataExt: KnpDatagenExtension,
  ): TaskProvider<KnpDataGenTask> {
    return project.tasks.register("knpDataGen", KnpDataGenTask::class) { task ->
      task.outputDir.convention(layout.buildDirectory.dir("generated/knp-data"))
      task.konanDependenciesReportFile.convention(knpDataExt.konanDependenciesReportFile)
    }
  }

  private fun registerKnpDataSyncTask(
    project: Project,
    knpDataExt: KnpDatagenExtension,
    knpDataGenTask: TaskProvider<KnpDataGenTask>,
  ) {
    project.tasks.register("knpDataSync", KnpDataSyncTask::class) { task ->
      task.generatedDataDir.convention(knpDataGenTask.flatMap { it.outputDir })
      task.committedDataDir.convention(knpDataExt.generatedKnpDependenciesDataDir)
      task.allowUpdate.convention(knpDataExt.allowUpdate)
    }
  }

  private fun configureTaskConventions(
    project: Project,
    konanDependenciesReportTaskClasspathResolver: NamedDomainObjectProvider<@Suppress("UnstableApiUsage") ResolvableConfiguration>,
  ) {
    project.tasks.withType<KonanDependenciesReportTask>().configureEach { task ->
      task.group = KNP_DATA_GEN_TASK_GROUP
      task.workerClasspath.from(konanDependenciesReportTaskClasspathResolver)
    }
    project.tasks.withType<KonanDependenciesReportSyncTask>().configureEach {
      it.group = KNP_DATA_GEN_TASK_GROUP
    }
    project.tasks.withType<KonanPropertiesDownloadTask>().configureEach {
      it.group = KNP_DATA_GEN_TASK_GROUP
    }
    project.tasks.withType<KnpDataGenTask>().configureEach {
      it.group = KNP_DATA_GEN_TASK_GROUP
    }
    project.tasks.withType<KnpDataSyncTask>().configureEach {
      it.group = KNP_DATA_GEN_TASK_GROUP
    }
  }
  //endregion

  companion object {
    internal const val ALLOW_UPDATE_PROPERTY = "knpDataAllowUpdate"

    private val logger: Logger = Logging.getLogger(KnpDatagenPlugin::class.java)

    const val KNP_DATA_GEN_TASK_GROUP = "knp datagen"
  }
}

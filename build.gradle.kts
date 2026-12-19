import ext.updateIdeaIcon
import ext.excludeProjectConfigurationDirs

plugins {
  id("conventions.base")
  idea
  alias(libs.plugins.nmcp.aggregation)
}

idea {
  module {
    excludeProjectConfigurationDirs(layout, providers)
    generatedSourceDirs.add(file("knt-modules/knt-dependency-data/src/mainGenerated/kotlin"))
  }
}

tasks.updateDaemonJvm {
  languageVersion = JavaLanguageVersion.of(21)
}

nmcpAggregation {
  centralPortal {
    username = providers.gradleProperty("dev.adamko.kxstsgen.mavenCentralUsername")
      .orElse(providers.environmentVariable("MAVEN_SONATYPE_USERNAME"))
    password = providers.gradleProperty("dev.adamko.kxstsgen.mavenCentralPassword")
      .orElse(providers.environmentVariable("MAVEN_SONATYPE_PASSWORD"))

    // publish manually from the portal
    publishingType = "USER_MANAGED"
  }
}

dependencies {
  nmcpAggregation(projects.kntModules.kntGradlePlugin)
  nmcpAggregation(projects.kntModules.kntDependencyData)
}

val isReleaseVersion: Provider<Boolean> =
  providers.provider { !project.version.toString().endsWith("-SNAPSHOT") }

tasks.nmcpPublishAggregationToCentralPortal {
  val isReleaseVersion = isReleaseVersion
  onlyIf("is release version") { _ -> isReleaseVersion.get() }
}

tasks.nmcpPublishAggregationToCentralPortalSnapshots {
  val isReleaseVersion = isReleaseVersion
  onlyIf("is snapshot version") { _ -> !isReleaseVersion.get() }
}

tasks.register("nmcpPublish") {
  group = PublishingPlugin.PUBLISH_TASK_GROUP
  dependsOn(tasks.nmcpPublishAggregationToCentralPortal)
  dependsOn(tasks.nmcpPublishAggregationToCentralPortalSnapshots)
}

updateIdeaIcon(
  logo = layout.settingsDirectory.file("media/logo.svg"),
)

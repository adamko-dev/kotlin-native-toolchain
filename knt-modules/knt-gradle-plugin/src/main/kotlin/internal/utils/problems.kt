@file:Suppress("UnstableApiUsage")

package dev.adamko.kntoolchain.internal.utils

import dev.adamko.kntoolchain.model.ProvisionedKnToolchain
import org.gradle.api.problems.ProblemGroup
import org.gradle.api.problems.ProblemId
import org.gradle.api.problems.Problems

/**
 * Report a warning if [installs] doesn't contain exactly one installation.
 *
 * @param installationDetails Describes the requested installation, used as the problem details.
 */
internal fun Problems.reportInstallationCountProblems(
  installs: Set<ProvisionedKnToolchain>,
  installationDetails: String,
) {
  if (installs.size > 1) {
    reporter.report(multipleInstallationsProblem) { spec ->
      spec.contextualLabel("Expected a single toolchain installation, but found ${installs.size}: ${installs.joinToString { it.toString() }}")
      spec.details(installationDetails)
    }
  } else if (installs.isEmpty()) {
    reporter.report(noInstallationProblem) { spec ->
      spec.contextualLabel("Expected a single toolchain installation, but found none")
      spec.details(installationDetails)
    }
  }
}

// ProblemGroup.create and ProblemId.create are deprecated in Gradle 9.9 and will be removed in Gradle 11.
// The replacement, Problems.getGroups(), requires Gradle 9.9, but this plugin supports Gradle 9.3+.

@Suppress("DEPRECATION")
private val knToolchainProblemGroup: ProblemGroup =
  ProblemGroup.create("kn-toolchain", "Kotlin/Native Toolchain")

/** [dev.adamko.kntoolchain.KnToolchainProjectExtension.provisionInstallation] found more than one installation. */
@Suppress("DEPRECATION")
private val multipleInstallationsProblem: ProblemId =
  ProblemId.create("multiple-installations", "Multiple toolchain installations", knToolchainProblemGroup)

/** [dev.adamko.kntoolchain.KnToolchainProjectExtension.provisionInstallation] found no installation. */
@Suppress("DEPRECATION")
private val noInstallationProblem: ProblemId =
  ProblemId.create("no-installation", "No toolchain installation", knToolchainProblemGroup)

package dev.adamko.kntoolchain.tools.internal.utils

import java.nio.file.Path
import kotlin.io.path.readLines

/**
 * Read the UTF-8 content of the file, with `\n` line endings and without leading or trailing whitespace,
 * so files can be compared regardless of line endings.
 */
internal fun Path.readNormalisedText(): String =
  readLines(Charsets.UTF_8).joinToString("\n").trim()

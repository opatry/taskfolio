/*
 * Copyright (c) 2027 Olivier Patry
 *
 * Permission is hereby granted, free of charge, to any person obtaining
 * a copy of this software and associated documentation files (the "Software"),
 * to deal in the Software without restriction, including without limitation
 * the rights to use, copy, modify, merge, publish, distribute, sublicense,
 * and/or sell copies of the Software, and to permit persons to whom the Software
 * is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
 * OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 * IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY
 * CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT,
 * TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE
 * OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package net.opatry.tasks.app.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Keeps every row of the app with the same shape, hover and selection, whoever writes the next one. */
class RowStyleTest {
    private val rawRow = Regex("""(?<!\w)ListItem\(|\.(combinedC|c)lickable\b""")

    private val allowedFiles = setOf(
        // where the style is
        "AppListItem.kt",
        // a text field as a whole, not a row
        "TaskEditorBottomSheet.kt",
    )

    @Test
    fun `rows use the shared row style`() {
        val sources = requireNotNull(File("src").listFiles())
            .filter { it.name.endsWith("Main") }
            .flatMap { it.walk().filter { file -> file.extension == "kt" } }
        assertTrue(sources.any { it.name == "AppListItem.kt" })

        val rawRows = sources
            .filterNot { it.name in allowedFiles }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    "${file.name}:${index + 1}".takeIf { !line.startsWith("import ") && rawRow.containsMatchIn(line) }
                }
            }

        assertEquals(emptyList(), rawRows, "Use AppListItem, or Modifier.clickableRow for a custom content")
    }
}

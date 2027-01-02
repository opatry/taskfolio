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

package net.opatry.tasks.app.di

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopProfileTest {
    private val userHome: File = Files.createTempDirectory("taskfolio-home").toFile().apply { deleteOnExit() }

    @Test
    fun `given a release build, then the data and preferences are the ones of the installed app`() {
        val profile = DesktopProfile(releaseBuild = true, userHome)

        assertEquals(File(userHome, ".taskfolio"), profile.rootDir)
        assertEquals("taskfolio", profile.preferencesNode)
    }

    @Test
    fun `given a development build, then the data and preferences are kept apart`() {
        val profile = DesktopProfile(releaseBuild = false, userHome)

        assertEquals(File(userHome, ".taskfolio_dev"), profile.rootDir)
        assertEquals("taskfolio_dev", profile.preferencesNode)
    }

    @Test
    fun `given a legacy directory, when a release build starts, then it is renamed`() {
        val legacyDir = File(userHome, ".tasksApp").apply { mkdir() }

        val rootDir = DesktopProfile(releaseBuild = true, userHome).rootDir

        assertTrue(rootDir.isDirectory)
        assertFalse(legacyDir.exists())
    }

    @Test
    fun `given a legacy directory, when a development build starts, then it is left alone`() {
        val legacyDir = File(userHome, ".tasksApp").apply { mkdir() }

        DesktopProfile(releaseBuild = false, userHome).rootDir

        assertTrue(legacyDir.isDirectory)
    }
}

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

/** Where a desktop build keeps its files and preferences: development builds leave the ones of the installed app alone. */
class DesktopProfile(
    private val releaseBuild: Boolean = System.getProperty("build.release").toBoolean(),
    private val userHome: File = File(System.getProperty("user.home")),
) {
    private val name = if (releaseBuild) "taskfolio" else "taskfolio_dev"

    val preferencesNode: String = name

    val rootDir: File by lazy {
        val rootDir = File(userHome, ".$name")
        val legacyRootDir = File(userHome, ".tasksApp")
        if (releaseBuild && legacyRootDir.isDirectory && !rootDir.exists()) {
            legacyRootDir.renameTo(rootDir)
        }
        rootDir
    }
}

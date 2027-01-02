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

package net.opatry.tasks.app.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.PosixFilePermissions

/** Secrets aren't encrypted, but only the user can read them. On Windows, it relies on the protection of the user's folder. */
class PrivateFileSecretStore(private val directory: File) : SecretStore {
    private val isPosix = "posix" in directory.toPath().fileSystem.supportedFileAttributeViews()

    override suspend fun read(name: String): String? = withContext(Dispatchers.IO) {
        File(directory, name).takeIf(File::isFile)?.readText()
    }

    override suspend fun write(name: String, secret: String) {
        withContext(Dispatchers.IO) {
            directory.mkdirs()
            if (isPosix) {
                Files.setPosixFilePermissions(directory.toPath(), PosixFilePermissions.fromString("rwx------"))
            }
            // temporary files are created with access for the user only
            val temporaryFile = Files.createTempFile(directory.toPath(), name, ".tmp")
            try {
                Files.writeString(temporaryFile, secret)
                Files.move(temporaryFile, File(directory, name).toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(temporaryFile)
            }
        }
    }

    override suspend fun delete(name: String) {
        withContext(Dispatchers.IO) {
            Files.deleteIfExists(File(directory, name).toPath())
        }
    }
}

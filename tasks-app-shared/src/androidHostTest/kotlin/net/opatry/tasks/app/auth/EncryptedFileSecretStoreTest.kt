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

import kotlinx.coroutines.runBlocking
import net.opatry.logging.Logger
import java.io.File
import java.nio.file.Files
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

private fun createKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

class EncryptedFileSecretStoreTest {

    private object NoLogger : Logger {
        override fun logInfo(message: String) = Unit
        override fun logError(message: String) = Unit
        override fun logError(message: String, e: Exception) = Unit
        override fun logError(e: Exception) = Unit
    }

    private val directory = Files.createTempDirectory("secrets").toFile()
    private var key = createKey()
    private val store = EncryptedFileSecretStore(directory, NoLogger) { key }

    @AfterTest
    fun tearDown() {
        directory.deleteRecursively()
    }

    @Test
    fun `secret can be read again but isn't readable on disk`() = runBlocking {
        store.write("name", "secret")

        assertEquals("secret", store.read("name"))
        assertEquals(listOf("name"), directory.list()?.toList())
        assertFalse("secret" in File(directory, "name").readBytes().decodeToString())
    }

    @Test
    fun `secret can be replaced then deleted`() = runBlocking {
        store.write("name", "first")
        store.write("name", "second")
        assertEquals("second", store.read("name"))

        store.delete("name")

        assertNull(store.read("name"))
    }

    @Test
    fun `secret is forgotten when the key is lost`() = runBlocking {
        store.write("name", "secret")

        key = createKey()

        assertNull(store.read("name"))
        store.write("name", "new secret")
        assertEquals("new secret", store.read("name"))
    }

    @Test
    fun `secret can't be used under another name`() = runBlocking {
        store.write("name", "secret")
        File(directory, "name").copyTo(File(directory, "other"))

        assertNull(store.read("other"))
    }

    @Test
    fun `truncated secret is ignored`() = runBlocking {
        listOf(0, 5, 12, 20).forEach { size ->
            store.write("name", "secret")
            val file = File(directory, "name")
            file.writeBytes(file.readBytes().copyOf(size))

            assertNull(store.read("name"), "size $size")
        }
    }
}

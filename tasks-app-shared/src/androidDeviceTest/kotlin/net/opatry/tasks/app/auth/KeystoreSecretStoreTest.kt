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

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import net.opatry.logging.Logger
import java.io.File
import java.security.KeyStore
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val KEY_ALIAS = "test_credentials"

/** With the real key store of Android, the rest is covered by `EncryptedFileSecretStoreTest`. */
class KeystoreSecretStoreTest {

    private object NoLogger : Logger {
        override fun logInfo(message: String) = Unit
        override fun logError(message: String) = Unit
        override fun logError(message: String, e: Exception) = Unit
        override fun logError(e: Exception) = Unit
    }

    private val directory = File(InstrumentationRegistry.getInstrumentation().targetContext.noBackupFilesDir, "test_credentials")
    private val store = EncryptedFileSecretStore(directory, NoLogger) { getOrCreateKeystoreKey(KEY_ALIAS) }

    private fun deleteKey() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(KEY_ALIAS)

    @AfterTest
    fun tearDown() {
        directory.deleteRecursively()
        deleteKey()
    }

    @Test
    fun secret_can_be_read_again() = runBlocking {
        store.write("name", "secret")

        assertEquals("secret", store.read("name"))
    }

    @Test
    fun secret_is_forgotten_when_the_key_is_lost() = runBlocking {
        store.write("name", "secret")

        deleteKey()

        assertNull(store.read("name"))
    }
}

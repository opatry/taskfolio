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
import net.opatry.logging.Logger
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.GeneralSecurityException
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val IV_SIZE = 12
private const val TAG_BITS = 128

/** Files contain the initialization vector, then the encrypted secret. */
class EncryptedFileSecretStore(
    private val directory: File,
    private val logger: Logger,
    private val getKey: () -> SecretKey,
) : SecretStore {
    override suspend fun read(name: String): String? = withContext(Dispatchers.IO) {
        val content = File(directory, name).takeIf(File::isFile)?.readBytes() ?: return@withContext null
        try {
            decrypt(name, content)
        } catch (e: GeneralSecurityException) {
            // the key is lost for instance, user has to sign in again
            logger.logError("Can't decrypt a secret", e)
            null
        } catch (e: ProviderException) {
            logger.logError("Can't use the key of secrets", e)
            null
        }
    }

    private fun decrypt(name: String, content: ByteArray): String? {
        if (content.size <= IV_SIZE) return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getKey(), GCMParameterSpec(TAG_BITS, content, 0, IV_SIZE))
        cipher.updateAAD(name.encodeToByteArray())
        return cipher.doFinal(content, IV_SIZE, content.size - IV_SIZE).decodeToString()
    }

    override suspend fun write(name: String, secret: String) {
        withContext(Dispatchers.IO) {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getKey())
            // the secret of an account can't be used for another one
            cipher.updateAAD(name.encodeToByteArray())
            val encryptedSecret = cipher.doFinal(secret.encodeToByteArray())
            check(cipher.iv.size == IV_SIZE) { "Unexpected initialization vector size (${cipher.iv.size})" }

            directory.mkdirs()
            val temporaryFile = File(directory, "$name.tmp")
            temporaryFile.writeBytes(cipher.iv + encryptedSecret)
            Files.move(temporaryFile.toPath(), File(directory, name).toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        }
    }

    override suspend fun delete(name: String) {
        withContext(Dispatchers.IO) {
            Files.deleteIfExists(File(directory, name).toPath())
        }
    }
}

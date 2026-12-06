/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaupload.api

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * A file encrypted as an attachment (Matrix specification, "Sending encrypted attachments"): AES-256 in CTR mode
 * with a key of its own, and the SHA-256 of what was encrypted. [key] is base64url, [iv] and [sha256] base64, all
 * without padding, as the `file` object of a message has them.
 */
class EncryptedAttachment(
    val data: ByteArray,
    val key: String,
    val iv: String,
    val sha256: String,
) {
    companion object {
        private const val KEY_SIZE = 32
        private const val IV_SIZE = 16
        private const val NONCE_SIZE = 8

        fun encrypt(plain: ByteArray, random: SecureRandom = SecureRandom()): EncryptedAttachment {
            val key = ByteArray(KEY_SIZE).also(random::nextBytes)
            // The upper half is random, the lower half the counter, which starts at zero.
            val iv = ByteArray(IV_SIZE)
            ByteArray(NONCE_SIZE).also(random::nextBytes).copyInto(iv)
            val cipher = Cipher.getInstance("AES/CTR/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            val data = cipher.doFinal(plain)
            val hash = MessageDigest.getInstance("SHA-256").digest(data)
            return EncryptedAttachment(
                data = data,
                key = Base64.getUrlEncoder().withoutPadding().encodeToString(key),
                iv = Base64.getEncoder().withoutPadding().encodeToString(iv),
                sha256 = Base64.getEncoder().withoutPadding().encodeToString(hash),
            )
        }
    }
}

package com.example.sync

import com.example.core.CryptoEnvelope
import com.example.core.E2eeMeta
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

open class E2eeDecryptionException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

class E2eeWrongPassphraseException(
    message: String = "Senha mestra E2EE incorreta.",
    cause: Throwable? = null,
) : E2eeDecryptionException(message, cause)

class E2eeKeyRequiredException(
    message: String = "Cofre E2EE bloqueado. Informe a senha mestra para sincronizar.",
) : IllegalStateException(message)

/**
 * Byte-for-byte compatible with the Web Crypto API implementation in `extension/src/sync/cryptoVault.ts`.
 * Uses exclusively standard JCA (`PBKDF2WithHmacSHA256` + `AES/GCM/NoPadding`) and Kotlin stdlib Base64
 * so it runs identically on pure JVM tests and Android devices without external crypto dependencies.
 */
@OptIn(ExperimentalEncodingApi::class)
object CryptoVault {
    const val E2EE_VERSION: Int = 1
    const val E2EE_KDF: String = "PBKDF2-SHA256"
    const val PBKDF2_ITERATIONS: Int = 600_000
    const val SALT_BYTES: Int = 16
    const val IV_BYTES: Int = 12
    const val VERIFIER_SENTINEL: String = "atoll-e2ee-v1"
    const val E2EE_META_RECORD_ID: String = "_e2ee_meta"

    private const val AES_KEY_BITS = 256
    private const val GCM_TAG_BITS = 128
    private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"

    private val secureRandom = SecureRandom()

    fun deriveMasterKey(
        passphrase: String,
        salt: ByteArray,
        iterations: Int = PBKDF2_ITERATIONS,
    ): SecretKey {
        require(passphrase.isNotEmpty()) { "A senha mestra E2EE não pode ser vazia." }
        require(salt.size == SALT_BYTES) { "Salt inválido: esperado $SALT_BYTES bytes, recebido ${salt.size}." }
        require(iterations >= 1_000) { "Iterações PBKDF2 inválidas: $iterations." }

        val chars = passphrase.toCharArray()
        val spec = PBEKeySpec(chars, salt, iterations, AES_KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(KDF_ALGORITHM)
            val rawKey = factory.generateSecret(spec).encoded
            SecretKeySpec(rawKey, "AES")
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    fun encryptJsonPayload(
        plaintext: String,
        key: SecretKey,
        ivOverride: ByteArray? = null,
    ): CryptoEnvelope {
        val iv = if (ivOverride != null) {
            require(ivOverride.size == IV_BYTES) {
                "IV inválido: esperado $IV_BYTES bytes, recebido ${ivOverride.size}."
            }
            ivOverride.copyOf()
        } else {
            ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        }

        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plaintextBytes = plaintext.toByteArray(StandardCharsets.UTF_8)
        val ciphertextWithTag = cipher.doFinal(plaintextBytes)

        return CryptoEnvelope(
            v = E2EE_VERSION,
            iv = Base64.Default.encode(iv),
            ct = Base64.Default.encode(ciphertextWithTag),
        )
    }

    fun decryptJsonPayload(
        envelope: CryptoEnvelope,
        key: SecretKey,
    ): String {
        if (envelope.v != E2EE_VERSION) {
            throw E2eeDecryptionException("Versão de CryptoEnvelope não suportada: ${envelope.v}")
        }

        val iv = try {
            Base64.Default.decode(envelope.iv)
        } catch (e: IllegalArgumentException) {
            throw E2eeDecryptionException("IV Base64 inválido no CryptoEnvelope.", e)
        }
        if (iv.size != IV_BYTES) {
            throw E2eeDecryptionException("Tamanho de IV inválido: esperado $IV_BYTES bytes.")
        }

        val ciphertextWithTag = try {
            Base64.Default.decode(envelope.ct)
        } catch (e: IllegalArgumentException) {
            throw E2eeDecryptionException("Ciphertext Base64 inválido no CryptoEnvelope.", e)
        }
        if (ciphertextWithTag.size < GCM_TAG_BITS / 8) {
            throw E2eeDecryptionException("Ciphertext truncado: menor que o tamanho mínimo da tag GCM.")
        }

        val plainBytes = try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(ciphertextWithTag)
        } catch (e: GeneralSecurityException) {
            throw E2eeDecryptionException("Falha ao decifrar payload AES-256-GCM (chave incorreta ou dado adulterado).", e)
        }

        return decodeStrictUtf8(plainBytes)
    }

    fun createE2eeMeta(
        passphrase: String,
        saltOverride: ByteArray? = null,
        ivOverride: ByteArray? = null,
        iterations: Int = PBKDF2_ITERATIONS,
    ): Pair<E2eeMeta, SecretKey> {
        val salt = if (saltOverride != null) {
            require(saltOverride.size == SALT_BYTES) {
                "Salt inválido: esperado $SALT_BYTES bytes, recebido ${saltOverride.size}."
            }
            saltOverride.copyOf()
        } else {
            ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        }

        val key = deriveMasterKey(passphrase = passphrase, salt = salt, iterations = iterations)
        val verifier = encryptJsonPayload(
            plaintext = VERIFIER_SENTINEL,
            key = key,
            ivOverride = ivOverride,
        )

        val meta = E2eeMeta(
            v = E2EE_VERSION,
            kdf = E2EE_KDF,
            iterations = iterations,
            salt = Base64.Default.encode(salt),
            verifier = verifier,
        )
        return meta to key
    }

    fun unlockE2eeMeta(
        passphrase: String,
        meta: E2eeMeta,
    ): SecretKey {
        if (meta.v != E2EE_VERSION) {
            throw E2eeDecryptionException("Versão E2eeMeta não suportada: ${meta.v}")
        }
        if (meta.kdf != E2EE_KDF) {
            throw E2eeDecryptionException("KDF E2EE não suportado: ${meta.kdf}")
        }
        if (meta.iterations < 1_000) {
            throw E2eeDecryptionException("Número de iterações PBKDF2 inválido: ${meta.iterations}")
        }

        val salt = try {
            Base64.Default.decode(meta.salt)
        } catch (e: IllegalArgumentException) {
            throw E2eeDecryptionException("Salt Base64 inválido no E2eeMeta.", e)
        }
        if (salt.size != SALT_BYTES) {
            throw E2eeDecryptionException("Tamanho do salt inválido: esperado $SALT_BYTES bytes.")
        }

        val key = deriveMasterKey(
            passphrase = passphrase,
            salt = salt,
            iterations = meta.iterations,
        )

        val decryptedSentinel = try {
            decryptJsonPayload(meta.verifier, key)
        } catch (e: E2eeDecryptionException) {
            throw E2eeWrongPassphraseException("Senha mestra E2EE incorreta.", e)
        }

        if (decryptedSentinel != VERIFIER_SENTINEL) {
            throw E2eeWrongPassphraseException("Verificador E2EE não corresponde à sentinela esperada.")
        }

        return key
    }

    private fun decodeStrictUtf8(bytes: ByteArray): String {
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            throw E2eeDecryptionException("Payload decifrado não contém UTF-8 válido.", e)
        }
    }
}

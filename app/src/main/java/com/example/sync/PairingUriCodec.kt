package com.example.sync

import com.example.core.AtollJson
import com.example.core.PairingDriver
import com.example.core.PairingPayload
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Pure Kotlin codec for `atoll://pair?v=2&d=<driver>&cfg=<base64url>` pairing URIs
 * matching ANDROID_HANDOFF.md Section 5 and `extension/src/sync/adapterFactory.ts`.
 *
 * Strictly forbids secret/credential keys in both encode and decode directions.
 */
@OptIn(ExperimentalEncodingApi::class)
object PairingUriCodec {
    const val PAIRING_VERSION = 2
    private const val URI_PREFIX = "atoll://pair?"

    private val BASE64URL_REGEX = Regex("^[A-Za-z0-9_-]+$")

    /**
     * Exact forbidden key pattern from ANDROID_HANDOFF.md Section 5.
     */
    val FORBIDDEN_KEY_REGEX: Regex = Regex(
        "^(pass(word|phrase)|token|access_?token|refresh_?token|id_?token|pin|auth_?pin|secret.*|e2ee.*|encryption.*key|master.*key)$",
        RegexOption.IGNORE_CASE,
    )

    private val base64UrlNoPadding = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    private val requiredKeysByDriver: Map<PairingDriver, Set<String>> = mapOf(
        PairingDriver.LAN to setOf("baseUrl"),
        PairingDriver.SUPABASE to setOf("url", "anonKey"),
        PairingDriver.FIREBASE to setOf("projectId", "apiKey"),
        PairingDriver.GIST to setOf("gistId"),
    )

    private val allowedKeysByDriver: Map<PairingDriver, Set<String>> = mapOf(
        PairingDriver.LAN to setOf("baseUrl", "fallbackUrl"),
        PairingDriver.SUPABASE to setOf("url", "anonKey"),
        PairingDriver.FIREBASE to setOf("projectId", "apiKey"),
        PairingDriver.GIST to setOf("gistId", "filename"),
    )

    fun isForbiddenKey(key: String): Boolean = FORBIDDEN_KEY_REGEX.matches(key.trim())

    fun encodePairingUri(payload: PairingPayload): String {
        val validatedConfig = validatePayloadAndNormalizeConfig(payload)
        val jsonMap = JsonObject(validatedConfig.mapValues { JsonPrimitive(it.value) })
        val jsonBytes = AtollJson.encodeToString(JsonObject.serializer(), jsonMap)
            .toByteArray(StandardCharsets.UTF_8)
        val cfgEncoded = base64UrlNoPadding.encode(jsonBytes)
        return "${URI_PREFIX}v=$PAIRING_VERSION&d=${payload.driver.wireValue}&cfg=$cfgEncoded"
    }

    fun decodePairingUri(uri: String): PairingPayload {
        val trimmed = uri.trim()
        require(trimmed.startsWith(URI_PREFIX, ignoreCase = false)) {
            "URI de pareamento inválida: deve começar com '$URI_PREFIX'."
        }

        val queryString = trimmed.removePrefix(URI_PREFIX)
        val params = parseQueryParams(queryString)

        val versionStr = params["v"]
        require(versionStr == PAIRING_VERSION.toString()) {
            "Versão de pareamento não suportada: '${versionStr.orEmpty()}'. Esperado: $PAIRING_VERSION."
        }

        val driverRaw = params["d"]?.trim().orEmpty()
        val driver = PairingDriver.entries.firstOrNull { it.wireValue == driverRaw }
            ?: throw IllegalArgumentException("Driver de pareamento desconhecido: '$driverRaw'.")

        val cfgParam = params["cfg"]?.trim().orEmpty()
        require(cfgParam.isNotEmpty() && BASE64URL_REGEX.matches(cfgParam)) {
            "Parâmetro 'cfg' inválido: esperado Base64URL sem padding."
        }

        val decodedJson = try {
            val bytes = base64UrlNoPadding.decode(cfgParam)
            bytes.toString(StandardCharsets.UTF_8)
        } catch (e: Exception) {
            throw IllegalArgumentException("Falha ao decodificar 'cfg' em Base64URL.", e)
        }

        val jsonObject = try {
            AtollJson.parseToJsonElement(decodedJson).jsonObject
        } catch (e: Exception) {
            throw IllegalArgumentException("Payload JSON inválido em 'cfg'.", e)
        }

        val config = LinkedHashMap<String, String>(jsonObject.size)
        for ((key, element) in jsonObject) {
            require(element is JsonPrimitive && element.isString) {
                "Valor da chave '$key' em 'cfg' deve ser string."
            }
            val value = element.contentOrNull ?: ""
            config[key] = value
        }

        val payload = PairingPayload(
            v = PAIRING_VERSION,
            driver = driver,
            config = config,
        )
        val normalized = validatePayloadAndNormalizeConfig(payload)
        return payload.copy(config = normalized)
    }

    private fun validatePayloadAndNormalizeConfig(payload: PairingPayload): Map<String, String> {
        require(payload.v == PAIRING_VERSION) {
            "Versão de PairingPayload inválida: ${payload.v}. Esperado: $PAIRING_VERSION."
        }

        val requiredKeys = requiredKeysByDriver.getValue(payload.driver)
        val allowedKeys = allowedKeysByDriver.getValue(payload.driver)
        val cleaned = LinkedHashMap<String, String>()

        for ((rawKey, rawValue) in payload.config) {
            val key = rawKey.trim()
            require(key.isNotEmpty()) { "Chave vazia não permitida em PairingPayload." }
            require(!isForbiddenKey(key)) {
                "Chave sensível proibida em URI de pareamento: '$key'."
            }
            require(key in allowedKeys) {
                "Chave '$key' não permitida para o driver '${payload.driver.wireValue}'."
            }
            val value = rawValue.trim()
            require(value.isNotEmpty()) {
                "Valor da chave '$key' não pode ser vazio."
            }
            cleaned[key] = value
        }

        for (reqKey in requiredKeys) {
            require(reqKey in cleaned) {
                "Chave obrigatória '$reqKey' ausente para o driver '${payload.driver.wireValue}'."
            }
        }

        return cleaned
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        if (query.isEmpty()) return map
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) pair.substring(0, idx) else pair
            val rawVal = if (idx >= 0) pair.substring(idx + 1) else ""
            val decodedKey = decodeQueryComponent(key)
            val decodedVal = decodeQueryComponent(rawVal)
            map[decodedKey] = decodedVal
        }
        return map
    }

    private fun decodeQueryComponent(raw: String): String {
        if (!raw.contains('%')) return raw
        return URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8.name())
    }
}

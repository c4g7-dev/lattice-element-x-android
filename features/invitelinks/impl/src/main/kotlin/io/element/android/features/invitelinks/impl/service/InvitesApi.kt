/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.URLEncoder

/** `GET /v1/info`: the service's helper account, and where its links point. */
data class InviteServiceInfo(
    val botUserId: String,
    val linkBase: String,
)

/** An invite link, as the service lists it. Times are in milliseconds; null means never and no limit. */
data class InviteLinkObject(
    val code: String,
    val url: String,
    val spaceId: String,
    val createdBy: String,
    val createdAt: Long,
    val expiresAt: Long?,
    val maxUses: Long?,
    val uses: Long,
)

/** `GET /v1/links/{code}`: what the link is for. [memberCount] is null when the service couldn't count the members. */
data class InvitePreview(
    val code: String,
    val spaceId: String,
    val name: String?,
    val topic: String?,
    val memberCount: Long?,
    val expiresAt: Long?,
)

/** `POST /v1/links/{code}/redeem`: the user is invited to [spaceId], which they join through [via]. */
data class InviteRedeemed(
    val spaceId: String,
    val via: List<String>,
)

/**
 * What proves the user to an invite service. Each is for one service only, which [InvitesApi] checks before sending it:
 * a token handed to one service is never sent to another.
 */
sealed interface InviteAuth {
    /** The base URL of the one service this may be sent to. */
    val serviceBaseUrl: String

    /** The bearer token, a secret. */
    val token: String
}

/**
 * The user's Matrix access token, for the management calls (create, list, revoke) of the homeserver's own invite
 * service, which is on the homeserver's origin: see [InviteAccessTokens].
 */
data class AccessTokenAuth(
    override val serviceBaseUrl: String,
    override val token: String,
) : InviteAuth {
    override fun toString(): String = "AccessTokenAuth(serviceBaseUrl=$serviceBaseUrl)"
}

/** An OpenID token of the homeserver, to redeem a link at the one service [serviceBaseUrl]: see [InviteOpenIdTokens]. */
data class OpenIdAuth(
    override val serviceBaseUrl: String,
    override val token: String,
    val matrixServerName: String,
) : InviteAuth {
    override fun toString(): String = "OpenIdAuth(serviceBaseUrl=$serviceBaseUrl, matrixServerName=$matrixServerName)"
}

/**
 * An answer of an invite service that isn't a success.
 *
 * @property status the HTTP status; 0 when the service couldn't be reached.
 * @property errcode the Matrix-style error code, or [NOT_A_SERVICE] when the answer wasn't an invite service's.
 * @property reason why a link is invalid, for `LATTICE_INVITE_INVALID`: `expired`, `used_up`, `revoked` or `unknown`.
 * @property retryAfterMs how long to wait before trying again, for `M_LIMIT_EXCEEDED`.
 * @param message the service's own `error` text, or a summary.
 * @param cause the error of the connection, if it failed.
 */
class InviteServiceException(
    val status: Int,
    val errcode: String?,
    val reason: String? = null,
    val retryAfterMs: Long? = null,
    message: String = "invite service: HTTP $status${errcode?.let { " $it" }.orEmpty()}",
    cause: Throwable? = null,
) : Exception(message, cause) {
    companion object {
        /** Not an errcode of the service: the server answered, but not as an invite service. */
        const val NOT_A_SERVICE = "LATTICE_NOT_A_SERVICE"
    }
}

/**
 * Lattice: the client of an invite service of Lattice Server, as the desktop's `InvitesApi`. Answers that don't look
 * like the service's are refused, as if the service weren't there.
 *
 * The management calls take the user's Matrix access token, and only the homeserver's own service is given one; redeem
 * takes an OpenID token, of this service only. Info and preview are not authenticated.
 *
 * @param baseUrl the service, e.g. `https://matrix.example.org/_lattice/invites`.
 * @param http how requests go out.
 */
class InvitesApi(
    val baseUrl: String,
    private val http: InviteHttp,
) {
    suspend fun info(): InviteServiceInfo {
        val data = request("GET", "/v1/info")
        return InviteServiceInfo(
            botUserId = data.string("bot_user_id") ?: throw notTheService(HTTP_OK),
            linkBase = data.string("link_base") ?: throw notTheService(HTTP_OK),
        )
    }

    suspend fun createLink(spaceId: String, auth: AccessTokenAuth, expiresInS: Long?, maxUses: Long?): InviteLinkObject {
        val body = buildJsonObject {
            put("expires_in_s", expiresInS)
            put("max_uses", maxUses)
        }
        val data = request("POST", "/v1/spaces/${encode(spaceId)}/links", auth, body)
        return data.toLinkObject() ?: throw notTheService(HTTP_OK)
    }

    suspend fun listLinks(spaceId: String, auth: AccessTokenAuth): List<InviteLinkObject> {
        val data = request("GET", "/v1/spaces/${encode(spaceId)}/links", auth)
        val links = data["links"] as? JsonArray ?: throw notTheService(HTTP_OK)
        return links.mapNotNull { (it as? JsonObject)?.toLinkObject() }
    }

    suspend fun revokeLink(code: String, auth: AccessTokenAuth) {
        request("DELETE", "/v1/links/${encode(code)}", auth)
    }

    suspend fun preview(code: String): InvitePreview {
        val data = request("GET", "/v1/links/${encode(code)}")
        return InvitePreview(
            code = data.string("code") ?: code,
            spaceId = data.string("space_id") ?: throw notTheService(HTTP_OK),
            name = data.string("name")?.takeIf { it.isNotEmpty() },
            topic = data.string("topic")?.takeIf { it.isNotEmpty() },
            memberCount = data.number("member_count"),
            expiresAt = data.number("expires_at"),
        )
    }

    suspend fun redeem(code: String, auth: OpenIdAuth): InviteRedeemed {
        val data = request("POST", "/v1/links/${encode(code)}/redeem", auth, JsonObject(emptyMap()))
        return InviteRedeemed(
            spaceId = data.string("space_id") ?: throw notTheService(HTTP_OK),
            via = (data["via"] as? JsonArray)?.mapNotNull { it.asString() }.orEmpty(),
        )
    }

    private suspend fun request(method: String, path: String, auth: InviteAuth? = null, body: JsonObject? = null): JsonObject {
        // A token is for its one service: never sent to another, whatever the caller did.
        require(auth == null || auth.serviceBaseUrl == baseUrl) { "A token of another invite service" }
        val headers = buildMap {
            put("Accept", "application/json")
            if (body != null) put("Content-Type", "application/json")
            if (auth != null) put("Authorization", "Bearer ${auth.token}")
            if (auth is OpenIdAuth) put("X-Matrix-Server-Name", auth.matrixServerName)
        }
        val answer = try {
            http.request(method, baseUrl + path, headers, body?.toString())
        } catch (e: IOException) {
            throw InviteServiceException(status = 0, errcode = null, cause = e)
        }
        val data = parseObject(answer.body)
        if (answer.code !in HTTP_SUCCESS) {
            val errcode = data?.string("errcode") ?: throw notTheService(answer.code)
            throw InviteServiceException(
                status = answer.code,
                errcode = errcode,
                reason = data.string("reason"),
                retryAfterMs = data.number("retry_after_ms"),
                message = data.string("error") ?: "invite service: HTTP ${answer.code} $errcode",
            )
        }
        return data ?: throw notTheService(answer.code)
    }

    private fun parseObject(text: String): JsonObject? = try {
        Json.parseToJsonElement(text) as? JsonObject
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun notTheService(status: Int) = InviteServiceException(
        status = if (status == HTTP_OK) HTTP_BAD_GATEWAY else status,
        errcode = InviteServiceException.NOT_A_SERVICE,
    )

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private fun JsonObject.toLinkObject(): InviteLinkObject? {
        if (!isNullOrNumber("expires_at") || !isNullOrNumber("max_uses")) return null
        return InviteLinkObject(
            code = string("code") ?: return null,
            url = string("url") ?: return null,
            spaceId = string("space_id") ?: return null,
            createdBy = string("created_by") ?: return null,
            createdAt = number("created_at") ?: return null,
            expiresAt = number("expires_at"),
            maxUses = number("max_uses"),
            uses = number("uses") ?: return null,
        )
    }

    private fun JsonObject.isNullOrNumber(key: String): Boolean {
        val value = get(key)
        return value is JsonNull || number(key) != null
    }

    private fun JsonObject.string(key: String): String? = get(key)?.asString()

    private fun JsonObject.number(key: String): Long? = (get(key) as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull

    private fun JsonElement.asString(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

    private companion object {
        const val HTTP_OK = 200
        const val HTTP_BAD_GATEWAY = 502
        val HTTP_SUCCESS = 200..299
    }
}

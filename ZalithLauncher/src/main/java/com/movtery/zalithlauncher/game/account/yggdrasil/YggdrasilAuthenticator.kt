/*
 * Zalith Launcher 2
 * Copyright (C) 2025 MovTery <movtery228@qq.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.movtery.zalithlauncher.game.account.yggdrasil

import com.movtery.zalithlauncher.game.account.Account
import com.movtery.zalithlauncher.game.account.AccountType
import com.movtery.zalithlauncher.game.account.wardrobe.getLocalUUIDWithSkinModel
import com.movtery.zalithlauncher.path.GLOBAL_CLIENT
import com.movtery.zalithlauncher.utils.logging.Logger.lError
import com.movtery.zalithlauncher.utils.network.safeBodyAsJson
import com.movtery.zalithlauncher.utils.network.withRetry
import io.ktor.client.plugins.ResponseException
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.coroutines.CoroutineContext

/**
 * Yggdrasil 身份验证请求模型
 */
@Serializable
data class YggdrasilAuthRequest(
    @SerialName("username")
    val username: String,
    @SerialName("password")
    val password: String,
    @SerialName("clientToken")
    val clientToken: String? = null,
    @SerialName("agent")
    val agent: Agent = Agent()
) {
    @Serializable
    data class Agent(
        @SerialName("name")
        val name: String = "Minecraft",
        @SerialName("version")
        val version: Int = 1
    )
}

/**
 * Yggdrasil 身份验证响应模型
 */
@Serializable
data class YggdrasilAuthResponse(
    @SerialName("accessToken")
    val accessToken: String,
    @SerialName("clientToken")
    val clientToken: String,
    @SerialName("selectedProfile")
    val selectedProfile: Profile,
    @SerialName("user")
    val user: User? = null
) {
    @Serializable
    data class Profile(
        @SerialName("id")
        val id: String,
        @SerialName("name")
        val name: String
    )

    @Serializable
    data class User(
        @SerialName("id")
        val id: String,
        @SerialName("properties")
        val properties: List<Property> = emptyList()
    ) {
        @Serializable
        data class Property(
            @SerialName("name")
            val name: String,
            @SerialName("value")
            val value: String
        )
    }
}

/**
 * 执行 Yggdrasil 身份验证
 * 该函数发送用户名、密码和客户端令牌到 Yggdrasil 服务器，并检索访问令牌
 *
 * @param serverUrl Yggdrasil 服务器的基础 URL
 * @param username 用户名或电子邮件
 * @param password 账户密码
 * @param clientToken 可选的客户端令牌
 * @param accountType 账户类型名称（用于识别 Yggdrasil 服务器）
 * @param context 协程上下文
 */
suspend fun yggdrasilAuth(
    serverUrl: String,
    username: String,
    password: String,
    clientToken: String = java.util.UUID.randomUUID().toString(),
    accountType: String = "Yggdrasil",
    context: CoroutineContext
): Account = withRetry {
    val authUrl = serverUrl.removeSuffix("/") + "/authlib-injector/authserver/authenticate"

    val request = YggdrasilAuthRequest(
        username = username,
        password = password,
        clientToken = clientToken
    )

    val response = GLOBAL_CLIENT.post(authUrl) {
        contentType(ContentType.Application.Json)
        setBody(request)
    }

    if (response.status != HttpStatusCode.OK) {
        throw ResponseException(response, "Yggdrasil authentication failed with status ${response.status}")
    }

    val authResponse = response.safeBodyAsJson<YggdrasilAuthResponse>()

    // Create the Account object from the authentication response
    Account(
        accessToken = authResponse.accessToken,
        clientToken = authResponse.clientToken,
        username = authResponse.selectedProfile.name,
        profileId = authResponse.selectedProfile.id,
        accountType = accountType,
        otherBaseUrl = serverUrl.removeSuffix("/") + "/",
        otherAccount = username,
        otherPassword = password
    )
}

/**
 * 刷新 Yggdrasil 访问令牌
 */
@Serializable
data class YggdrasilRefreshRequest(
    @SerialName("accessToken")
    val accessToken: String,
    @SerialName("clientToken")
    val clientToken: String,
    @SerialName("selectedProfile")
    val selectedProfile: YggdrasilAuthResponse.Profile? = null,
    @SerialName("requestUser")
    val requestUser: Boolean = false
)

suspend fun yggdrasilRefreshToken(
    serverUrl: String,
    account: Account,
    context: CoroutineContext
): YggdrasilAuthResponse = withRetry {
    val refreshUrl = serverUrl.removeSuffix("/") + "/authlib-injector/authserver/refresh"

    val request = YggdrasilRefreshRequest(
        accessToken = account.accessToken,
        clientToken = account.clientToken,
        selectedProfile = YggdrasilAuthResponse.Profile(
            id = account.profileId,
            name = account.username
        ),
        requestUser = false
    )

    val response = GLOBAL_CLIENT.post(refreshUrl) {
        contentType(ContentType.Application.Json)
        setBody(request)
    }

    if (response.status != HttpStatusCode.OK) {
        throw ResponseException(response, "Yggdrasil token refresh failed with status ${response.status}")
    }

    response.safeBodyAsJson<YggdrasilAuthResponse>()
}

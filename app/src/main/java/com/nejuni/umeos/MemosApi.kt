package com.nejuni.umeos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.max

internal val apiJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = false
    coerceInputValues = true
}

private val PAT_REGEX = Regex("^memos_pat_[A-Za-z0-9_-]{32,46}$")
private val HTTP_STATUS_REGEX = Regex("\\(HTTP (\\d{3})\\)")
private val SAFE_UID_REGEX = Regex("[^A-Za-z0-9_-]")
private val SAFE_FILENAME_REGEX = Regex("[^A-Za-z0-9._-]")

internal fun isValidPat(s: String): Boolean =
    PAT_REGEX.matches(s.trim())

internal fun friendlyMessage(e: Throwable): String = when (e) {
    is MemosException -> {
        val quota = e.quotaInfo
        val managed = e.managedConfigInfo
        when {
            quota != null -> {
                val metric = quota.metadata["metric"] ?: "quota"
                val usage = quota.metadata["usage"] ?: "?"
                val limit = quota.metadata["limit"] ?: "?"
                "Quota exceeded for $metric ($usage / $limit)."
            }
            managed != null -> {
                val fields = managed.metadata["fields"] ?: "these fields"
                "Managed by configuration (${managed.metadata["file"] ?: "server config"}): $fields."
            }
            e.grpcCode == 16 || e.httpCode == 401 -> "Authentication expired or invalid — please sign in again."
            e.grpcCode == 7 || e.httpCode == 403 -> e.messageText.ifBlank { "You don't have permission to do that." }
            e.grpcCode == 3 || e.httpCode == 400 -> "Invalid request: ${e.messageText}"
            e.grpcCode == 5 || e.httpCode == 404 -> e.messageText.ifBlank { "Not found." }
            e.grpcCode == 6 || e.httpCode == 409 -> e.messageText.ifBlank { "Already exists." }
            e.grpcCode == 9 -> "Action not allowed: ${e.messageText}"
            e.grpcCode == 8 || e.httpCode == 429 -> {
                val wait = e.retryAfterSeconds?.let { " Retry after ${it}s." } ?: ""
                "Rate limit or quota exceeded.$wait"
            }
            e.grpcCode == 13 || e.httpCode == 500 -> "Server error. Try again later."
            e.grpcCode == 14 || e.httpCode == 503 -> "Service unavailable. Try again later."
            e.httpCode == 410 -> "Server rejected legacy v1 API path."
            else -> e.messageText.ifBlank { "Request failed (HTTP ${e.httpCode})" }
        }
    }
    is IOException -> "Network error: ${e.message ?: "connection failed"}"
    else -> e.message ?: "Unknown error"
}

internal class SecureSettings(context: Context) {
    private val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
    private val prefs = EncryptedSharedPreferences.create(
        context, "memos_settings", key,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun read(): Pair<String, String> = (prefs.getString("url", "") ?: "") to (prefs.getString("pat", "") ?: "")
    fun save(url: String, pat: String, authMode: String = "pat") {
        prefs.edit()
            .putString("url", url)
            .putString("pat", pat)
            .putString("auth_mode", authMode)
            .apply()
    }
    fun authMode(): String = prefs.getString("auth_mode", "pat") ?: "pat"
    fun saveTokenOnly(token: String) { prefs.edit().putString("pat", token).apply() }
    fun refreshCookie(): String = prefs.getString("refresh_cookie", "") ?: ""
    fun saveRefreshCookie(value: String) { prefs.edit().putString("refresh_cookie", value).apply() }
    fun isLocalMode(): Boolean = prefs.getBoolean("local_mode", false)
    fun setLocalMode(enabled: Boolean) { prefs.edit().putBoolean("local_mode", enabled).apply() }
    fun deferNetworkUntilRefresh(): Boolean = prefs.getBoolean("offline_deferred", false)
    fun setDeferNetworkUntilRefresh(enabled: Boolean) { prefs.edit().putBoolean("offline_deferred", enabled).apply() }
    fun sseEnabled(): Boolean = prefs.getBoolean("sse_enabled", true)
    fun setSseEnabled(enabled: Boolean) { prefs.edit().putBoolean("sse_enabled", enabled).apply() }
    fun pollingFallback(): Boolean = prefs.getBoolean("polling_fallback", true)
    fun setPollingFallback(enabled: Boolean) { prefs.edit().putBoolean("polling_fallback", enabled).apply() }
    fun autoInsertAttachmentMarkdown(): Boolean = prefs.getBoolean("auto_insert_attachment_md", true)
    fun setAutoInsertAttachmentMarkdown(enabled: Boolean) { prefs.edit().putBoolean("auto_insert_attachment_md", enabled).apply() }
    fun autoCacheAllNotes(): Boolean = prefs.getBoolean("auto_cache_all_notes", false)
    fun setAutoCacheAllNotes(enabled: Boolean) { prefs.edit().putBoolean("auto_cache_all_notes", enabled).apply() }
    fun autoSaveDrafts(): Boolean = prefs.getBoolean("auto_save_drafts", true)
    fun setAutoSaveDrafts(enabled: Boolean) { prefs.edit().putBoolean("auto_save_drafts", enabled).apply() }
    fun clear() {
        val sse = sseEnabled()
        val poll = pollingFallback()
        val autoMd = autoInsertAttachmentMarkdown()
        val autoCache = autoCacheAllNotes()
        val autoDraft = autoSaveDrafts()
        prefs.edit().clear()
            .putBoolean("sse_enabled", sse)
            .putBoolean("polling_fallback", poll)
            .putBoolean("auto_insert_attachment_md", autoMd)
            .putBoolean("auto_cache_all_notes", autoCache)
            .putBoolean("auto_save_drafts", autoDraft)
            .apply()
    }
}

private class MemosCookieJar(
    private val loadCookie: () -> String,
    private val saveCookie: (String) -> Unit
) : CookieJar {
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val refresh = cookies.firstOrNull { it.name == "memos_refresh" } ?: return
        if (refresh.value.isBlank() || refresh.expiresAt <= System.currentTimeMillis()) {
            saveCookie("")
        } else {
            saveCookie(refresh.value)
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val v = loadCookie().trim()
        if (v.isBlank()) return emptyList()
        return listOf(
            Cookie.Builder()
                .name("memos_refresh")
                .value(v)
                .domain(url.host)
                .path("/")
                .build()
        )
    }
}

internal object ThumbnailCache {
    private val mem = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun setLowMemory(low: Boolean) {
        mem.resize(if (low) 8 * 1024 * 1024 else 24 * 1024 * 1024)
        if (low) mem.trimToSize(6 * 1024 * 1024)
    }

    fun get(key: String): Bitmap? = mem.get(key)
    fun put(key: String, bmp: Bitmap) { mem.put(key, bmp) }
    fun remove(key: String) { mem.remove(key) }
    fun clear() { mem.evictAll() }
}

internal class MemosApi(
    private val base: String,
    initialToken: String,
    private val authMode: String = "pat",
    private val appVersion: String = "1.0",
    loadRefreshCookie: () -> String = { "" },
    saveRefreshCookie: (String) -> Unit = {},
    private val onTokenRefreshed: ((String) -> Unit)? = null,
    private val onUnauthenticated: ((String) -> Unit)? = null
) {
    @Volatile
    private var token: String = initialToken

    private val cookieJar = MemosCookieJar(loadRefreshCookie, saveRefreshCookie)
    private val userAgent = "umeos/$appVersion (Android)"

    val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val uploadClient: OkHttpClient = client.newBuilder()
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    val sseClient: OkHttpClient = client.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private fun fullUrl(path: String): String =
        if (path.startsWith("http://") || path.startsWith("https://")) path else base.trimEnd('/') + path

    private fun parseError(code: Int, text: String, retryAfter: Long?): MemosException {
        val env = runCatching { apiJson.decodeFromString<StatusEnvelope>(text) }.getOrNull()
        val grpc = env?.code ?: when (code) {
            401 -> 16
            403 -> 7
            404 -> 5
            409 -> 6
            429 -> 8
            400 -> 3
            503 -> 14
            500 -> 13
            else -> 0
        }
        val msg = env?.message?.takeIf { it.isNotBlank() } ?: "HTTP $code"
        return MemosException(code, grpc, msg, env?.details.orEmpty(), retryAfter)
    }

    private fun request(
        path: String,
        method: String = "GET",
        body: String? = null,
        http: OkHttpClient = client,
        authenticated: Boolean = true,
        extraHeaders: Map<String, String> = emptyMap(),
        allowRefreshRetry: Boolean = true,
        allowRateLimitRetry: Boolean = true
    ): String {
        val targetUrl = fullUrl(path)
        val builder = Request.Builder()
            .url(targetUrl.toHttpUrl())
            .header("Accept", "application/json")
            .header("User-Agent", userAgent)
        if (authenticated && token.isNotBlank()) {
            builder.header("Authorization", "Bearer $token")
        }
        extraHeaders.forEach { (k, v) -> builder.header(k, v) }
        if (body != null) {
            builder.header("Content-Type", "application/json")
            builder.method(method, body.toRequestBody("application/json".toMediaType()))
        } else {
            val emptyBody = if (method == "POST" || method == "PATCH" || method == "PUT") {
                "{}".toRequestBody("application/json".toMediaType())
            } else null
            builder.method(method, emptyBody)
        }

        http.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (response.isSuccessful) return text

            val retryAfter = response.header("Retry-After")?.trim()?.toLongOrNull()
            val ex = parseError(response.code, text, retryAfter)

            if ((response.code == 401 || ex.grpcCode == 16) && authenticated) {
                if (allowRefreshRetry && authMode != "pat") {
                    val refreshed = runCatching { refreshAccessTokenSync() }.getOrNull()
                    if (!refreshed.isNullOrBlank()) {
                        return request(
                            path = path,
                            method = method,
                            body = body,
                            http = http,
                            authenticated = true,
                            extraHeaders = extraHeaders,
                            allowRefreshRetry = false,
                            allowRateLimitRetry = allowRateLimitRetry
                        )
                    }
                }
                onUnauthenticated?.invoke(friendlyMessage(ex))
            }

            if ((response.code == 429 || ex.grpcCode == 8) && allowRateLimitRetry && method == "GET" && ex.quotaInfo == null) {
                val waitSec = (retryAfter ?: 2L).coerceIn(1L, 10L)
                Thread.sleep(waitSec * 1000L)
                return request(
                    path = path,
                    method = method,
                    body = body,
                    http = http,
                    authenticated = authenticated,
                    extraHeaders = extraHeaders,
                    allowRefreshRetry = allowRefreshRetry,
                    allowRateLimitRetry = false
                )
            }

            throw ex
        }
    }

    private fun refreshAccessTokenSync(): String? {
        val resText = request("/api/auth/refresh", "POST", "{}", authenticated = false, allowRefreshRetry = false, allowRateLimitRetry = false)
        val refreshed = apiJson.decodeFromString<RefreshTokenResponse>(resText)
        if (refreshed.accessToken.isNotBlank()) {
            token = refreshed.accessToken
            onTokenRefreshed?.invoke(refreshed.accessToken)
            return refreshed.accessToken
        }
        return null
    }

    // ---------------------------------------------------------------- Instance & IDP

    suspend fun instanceProfile(): InstanceProfile = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(request("/api/instance/profile", authenticated = token.isNotBlank()))
    }

    suspend fun instanceSetting(key: String): InstanceSetting = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(request("/api/instance/settings/$key", authenticated = token.isNotBlank()))
    }

    suspend fun batchInstanceSettings(keys: List<String>): List<InstanceSetting> = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            putJsonArray("names") { keys.forEach { add(JsonPrimitive("instance/settings/$it")) } }
        }.toString()
        val obj = apiJson.parseToJsonElement(request("/api/instance/settings:batchGet", "POST", body, authenticated = token.isNotBlank())).jsonObject
        val arr = obj["instanceSettings"] as? JsonArray ?: return@withContext emptyList()
        arr.map { apiJson.decodeFromJsonElement(InstanceSetting.serializer(), it) }
    }

    suspend fun updateInstanceGeneralSetting(setting: InstanceGeneralSetting): InstanceSetting = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("name", "instance/settings/GENERAL")
            put("generalSetting", apiJson.encodeToJsonElement(InstanceGeneralSetting.serializer(), setting))
        }.toString()
        apiJson.decodeFromString(request("/api/instance/settings/GENERAL?update_mask=general_setting", "PATCH", body))
    }

    suspend fun updateInstanceAccessSetting(accessMode: String): InstanceSetting = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("name", "instance/settings/ACCESS")
            putJsonObject("accessSetting") { put("accessMode", accessMode) }
        }.toString()
        apiJson.decodeFromString(request("/api/instance/settings/ACCESS?update_mask=access_setting", "PATCH", body))
    }

    suspend fun updateInstanceNotificationSetting(setting: InstanceNotificationSetting): InstanceSetting = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("name", "instance/settings/NOTIFICATION")
            put("notificationSetting", apiJson.encodeToJsonElement(InstanceNotificationSetting.serializer(), setting))
        }.toString()
        apiJson.decodeFromString(request("/api/instance/settings/NOTIFICATION?update_mask=notification_setting", "PATCH", body))
    }

    suspend fun updateInstanceUsageLimitsSetting(setting: InstanceUsageLimitsSetting): InstanceSetting = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("name", "instance/settings/USAGE_LIMITS")
            put("usageLimitsSetting", apiJson.encodeToJsonElement(InstanceUsageLimitsSetting.serializer(), setting))
        }.toString()
        apiJson.decodeFromString(request("/api/instance/settings/USAGE_LIMITS?update_mask=usage_limits_setting", "PATCH", body))
    }

    suspend fun createIdentityProvider(
        title: String,
        clientId: String,
        clientSecret: String,
        authUrl: String,
        tokenUrl: String,
        userInfoUrl: String,
        scopes: List<String>,
        identifierField: String = "sub",
        displayNameField: String = "name",
        emailField: String = "email",
        identifierFilter: String = ""
    ): IdentityProvider = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("type", "OAUTH2")
            put("title", title)
            if (identifierFilter.isNotBlank()) put("identifierFilter", identifierFilter)
            putJsonObject("config") {
                putJsonObject("oauth2Config") {
                    put("clientId", clientId)
                    put("clientSecret", clientSecret)
                    put("authUrl", authUrl)
                    put("tokenUrl", tokenUrl)
                    put("userInfoUrl", userInfoUrl)
                    putJsonArray("scopes") { scopes.forEach { add(JsonPrimitive(it)) } }
                    putJsonObject("fieldMapping") {
                        put("identifier", identifierField.ifBlank { "sub" })
                        if (displayNameField.isNotBlank()) put("displayName", displayNameField)
                        if (emailField.isNotBlank()) put("email", emailField)
                    }
                }
            }
        }.toString()
        apiJson.decodeFromString(request("/api/identity-providers", "POST", body))
    }

    suspend fun deleteIdentityProvider(idpName: String): Unit = withContext(Dispatchers.IO) {
        request("/api/$idpName", "DELETE")
    }

    suspend fun testInstanceEmail(recipientEmail: String = ""): Unit = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            if (recipientEmail.isNotBlank()) put("recipientEmail", recipientEmail)
        }.toString()
        request("/api/instance/settings/notification:testEmail", "POST", body)
    }

    suspend fun instanceStats(): InstanceStats = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(request("/api/instance/stats"))
    }

    suspend fun configurationStatus(): ConfigurationStatus = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(request("/api/instance/configuration"))
    }

    suspend fun identityProviders(): List<IdentityProvider> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString<IdentityProviderList>(request("/api/identity-providers", authenticated = false)).identityProviders
    }

    // ---------------------------------------------------------------- Auth

    suspend fun verify(): User = withContext(Dispatchers.IO) {
        apiJson.decodeFromString<UserEnvelope>(request("/api/auth/me", allowRefreshRetry = false)).user
    }

    suspend fun signInPassword(username: String, password: String, challengeToken: String? = null): SignInResponse = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            putJsonObject("passwordCredentials") {
                put("username", username)
                put("password", password)
            }
        }.toString()
        val headers = if (!challengeToken.isNullOrBlank()) mapOf("x-memos-challenge-token" to challengeToken) else emptyMap()
        val resp = apiJson.decodeFromString<SignInResponse>(
            request("/api/auth/signin", "POST", body, authenticated = false, extraHeaders = headers, allowRefreshRetry = false)
        )
        if (resp.accessToken.isNotBlank()) token = resp.accessToken
        resp
    }

    suspend fun signInSso(identityProvider: String, code: String, redirectUri: String, codeVerifier: String): SignInResponse = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            putJsonObject("ssoCredentials") {
                put("identityProvider", identityProvider)
                put("code", code)
                put("redirectUri", redirectUri)
                put("codeVerifier", codeVerifier)
            }
        }.toString()
        val resp = apiJson.decodeFromString<SignInResponse>(
            request("/api/auth/signin", "POST", body, authenticated = false, allowRefreshRetry = false)
        )
        if (resp.accessToken.isNotBlank()) token = resp.accessToken
        resp
    }

    suspend fun signOutServer(): Unit = withContext(Dispatchers.IO) {
        runCatching { request("/api/auth/signout", "POST", "{}", allowRefreshRetry = false) }
    }

    // ---------------------------------------------------------------- Users, Settings, Stats, Usage

    suspend fun listUsers(): List<User> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString<UserList>(request("/api/users?pageSize=1000")).users
    }

    suspend fun getUser(username: String): User = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        apiJson.decodeFromString(request("/api/users/$u"))
    }

    suspend fun batchGetUsers(names: List<String>): List<User> = withContext(Dispatchers.IO) {
        if (names.isEmpty()) return@withContext emptyList()
        val body = buildJsonObject {
            putJsonArray("names") { names.distinct().take(100).forEach { add(JsonPrimitive(it)) } }
        }.toString()
        apiJson.decodeFromString<UserList>(request("/api/users:batchGet", "POST", body)).users
    }

    suspend fun createUser(username: String, password: String, displayName: String = "", email: String = "", role: String = "USER"): User = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("username", username)
            put("password", password)
            if (displayName.isNotBlank()) put("displayName", displayName)
            if (email.isNotBlank()) put("email", email)
            put("role", role)
            put("state", "NORMAL")
        }.toString()
        apiJson.decodeFromString(request("/api/users", "POST", body, authenticated = token.isNotBlank()))
    }

    suspend fun updateUser(
        username: String,
        displayName: String? = null,
        email: String? = null,
        description: String? = null,
        avatarUrl: String? = null,
        password: String? = null,
        role: String? = null,
        state: String? = null
    ): User = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        val mask = mutableListOf<String>()
        val body = buildJsonObject {
            put("name", "users/$u")
            displayName?.let { put("displayName", it); mask += "display_name" }
            email?.let { put("email", it); mask += "email" }
            description?.let { put("description", it); mask += "description" }
            avatarUrl?.let { put("avatarUrl", it); mask += "avatar_url" }
            password?.takeIf { it.isNotBlank() }?.let { put("password", it); mask += "password" }
            role?.let { put("role", it); mask += "role" }
            state?.let { put("state", it); mask += "state" }
        }.toString()
        require(mask.isNotEmpty()) { "Nothing to update" }
        val url = (base.trimEnd('/') + "/api/users/$u").toHttpUrl().newBuilder()
            .addQueryParameter("update_mask", mask.joinToString(","))
            .build().toString()
        apiJson.decodeFromString(request(url, "PATCH", body))
    }

    suspend fun deleteUser(username: String): Unit = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        request("/api/users/$u", "DELETE")
    }

    suspend fun getUserSetting(username: String, key: String): UserSetting = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        apiJson.decodeFromString(request("/api/users/$u/settings/$key"))
    }

    suspend fun listUserSettings(username: String): List<UserSetting> = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        apiJson.decodeFromString<UserSettingList>(request("/api/users/$u/settings")).userSettings
    }

    suspend fun updateUserGeneralSetting(username: String, general: GeneralUserSetting): GeneralUserSetting = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        val body = buildJsonObject {
            put("name", "users/$u/settings/GENERAL")
            putJsonObject("generalSetting") {
                put("locale", general.locale)
                put("memoVisibility", general.memoVisibility)
                put("theme", general.theme)
                put("saveMediaMetadata", general.saveMediaMetadata)
            }
        }.toString()
        val url = (base.trimEnd('/') + "/api/users/$u/settings/GENERAL").toHttpUrl().newBuilder()
            .addQueryParameter("update_mask", "locale,memo_visibility,theme,save_media_metadata")
            .build().toString()
        apiJson.decodeFromString<UserSetting>(request(url, "PATCH", body)).generalSetting ?: general
    }

    suspend fun updateUserEditorSetting(username: String, sourceMode: Boolean): EditorUserSetting = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        val body = buildJsonObject {
            put("name", "users/$u/settings/EDITOR")
            putJsonObject("editorSetting") {
                put("sourceMode", sourceMode)
            }
        }.toString()
        val url = (base.trimEnd('/') + "/api/users/$u/settings/EDITOR").toHttpUrl().newBuilder()
            .addQueryParameter("update_mask", "source_mode")
            .build().toString()
        apiJson.decodeFromString<UserSetting>(request(url, "PATCH", body)).editorSetting ?: EditorUserSetting(sourceMode)
    }

    suspend fun updateUserTagsSetting(username: String, tagsSetting: TagsSetting): TagsSetting = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        val body = buildJsonObject {
            put("name", "users/$u/settings/TAGS")
            putJsonObject("tagsSetting") {
                putJsonObject("tags") {
                    for ((pattern, meta) in tagsSetting.tags) {
                        putJsonObject(pattern) {
                            meta.backgroundColor?.let { c ->
                                putJsonObject("backgroundColor") {
                                    put("red", c.red)
                                    put("green", c.green)
                                    put("blue", c.blue)
                                    put("alpha", c.alpha)
                                }
                            }
                            put("blurContent", meta.blurContent)
                        }
                    }
                }
            }
        }.toString()
        val url = (base.trimEnd('/') + "/api/users/$u/settings/TAGS").toHttpUrl().newBuilder()
            .addQueryParameter("update_mask", "tags")
            .build().toString()
        apiJson.decodeFromString<UserSetting>(request(url, "PATCH", body)).tagsSetting ?: tagsSetting
    }

    suspend fun getUserStats(username: String, filter: String? = "parent == null"): UserStats = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        val endpoint = base.trimEnd('/') + "/api/users/$u:getStats"
        val url = endpoint.toHttpUrl().newBuilder().apply {
            if (!filter.isNullOrBlank()) addQueryParameter("filter", filter)
        }.build().toString()
        try {
            apiJson.decodeFromString(request(url))
        } catch (e: Exception) {
            if (filter != null && isParentFilterUnsupported(e)) apiJson.decodeFromString(request(endpoint))
            else throw e
        }
    }

    suspend fun tagCounts(username: String): Map<String, Int> = getUserStats(username, "parent == null").tagCounts

    suspend fun listUserStats(parent: String = "users/-", filter: String? = "parent == null", state: String? = null): List<UserStats> = withContext(Dispatchers.IO) {
        val path = if (parent == "users/-") "/api/users/-/stats" else "/api/users/${parent.removePrefix("users/")}/stats"
        val url = (base.trimEnd('/') + path).toHttpUrl().newBuilder().apply {
            if (!filter.isNullOrBlank()) addQueryParameter("filter", filter)
            if (!state.isNullOrBlank()) addQueryParameter("state", state)
        }.build().toString()
        apiJson.decodeFromString<UserStatsList>(request(url)).userStats
    }

    suspend fun getUserUsage(username: String): UserUsage = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        apiJson.decodeFromString(request("/api/users/$u/usage"))
    }

    // ---------------------------------------------------------------- PATs & Linked Identities

    suspend fun listPersonalAccessTokens(username: String): List<PersonalAccessToken> = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        apiJson.decodeFromString<PersonalAccessTokenList>(request("/api/users/$u/personalAccessTokens")).personalAccessTokens
    }

    suspend fun createPersonalAccessToken(username: String, description: String, expiresInDays: Int): CreatePersonalAccessTokenResponse = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        val body = buildJsonObject {
            put("parent", "users/$u")
            put("description", description)
            put("expiresInDays", expiresInDays)
        }.toString()
        apiJson.decodeFromString(request("/api/users/$u/personalAccessTokens", "POST", body))
    }

    suspend fun deletePersonalAccessToken(tokenResourceName: String): Unit = withContext(Dispatchers.IO) {
        request("/api/$tokenResourceName", "DELETE")
    }

    suspend fun listLinkedIdentities(username: String): List<LinkedIdentity> = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        apiJson.decodeFromString<LinkedIdentityList>(request("/api/users/$u/linkedIdentities")).linkedIdentities
    }

    suspend fun createLinkedIdentity(username: String, identityProvider: String, code: String, redirectUri: String, codeVerifier: String): LinkedIdentity = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        val body = buildJsonObject {
            put("parent", "users/$u")
            put("identityProvider", identityProvider)
            put("code", code)
            put("redirectUri", redirectUri)
            put("codeVerifier", codeVerifier)
        }.toString()
        apiJson.decodeFromString(request("/api/users/$u/linkedIdentities", "POST", body))
    }

    suspend fun deleteLinkedIdentity(identityName: String): Unit = withContext(Dispatchers.IO) {
        request("/api/$identityName", "DELETE")
    }

    // ---------------------------------------------------------------- Notifications & Webhooks

    suspend fun listNotifications(username: String): List<UserNotification> = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        apiJson.decodeFromString<UserNotificationList>(request("/api/users/$u/notifications")).notifications
    }

    suspend fun updateNotificationStatus(notificationName: String, status: String): UserNotification = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("name", notificationName)
            put("status", status)
        }.toString()
        val url = (base.trimEnd('/') + "/api/$notificationName").toHttpUrl().newBuilder()
            .addQueryParameter("update_mask", "status")
            .build().toString()
        apiJson.decodeFromString(request(url, "PATCH", body))
    }

    suspend fun deleteNotification(notificationName: String): Unit = withContext(Dispatchers.IO) {
        request("/api/$notificationName", "DELETE")
    }

    suspend fun listWebhooks(username: String): List<UserWebhook> = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        apiJson.decodeFromString<UserWebhookList>(request("/api/users/$u/webhooks")).webhooks
    }

    suspend fun createWebhook(username: String, displayName: String, url: String, signingSecret: String = ""): UserWebhook = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        val body = buildJsonObject {
            put("displayName", displayName)
            put("url", url)
            if (signingSecret.isNotBlank()) put("signingSecret", signingSecret)
        }.toString()
        apiJson.decodeFromString(request("/api/users/$u/webhooks", "POST", body))
    }

    suspend fun updateWebhook(webhookName: String, displayName: String, url: String, signingSecret: String = ""): UserWebhook = withContext(Dispatchers.IO) {
        val mask = mutableListOf("display_name", "url")
        val body = buildJsonObject {
            put("name", webhookName)
            put("displayName", displayName)
            put("url", url)
            if (signingSecret.isNotBlank()) {
                put("signingSecret", signingSecret)
                mask += "signing_secret"
            }
        }.toString()
        val reqUrl = (base.trimEnd('/') + "/api/$webhookName").toHttpUrl().newBuilder()
            .addQueryParameter("update_mask", mask.joinToString(","))
            .build().toString()
        apiJson.decodeFromString(request(reqUrl, "PATCH", body))
    }

    suspend fun deleteWebhook(webhookName: String): Unit = withContext(Dispatchers.IO) {
        request("/api/$webhookName", "DELETE")
    }

    suspend fun getWebhookSigningSecret(webhookName: String): String = withContext(Dispatchers.IO) {
        apiJson.decodeFromString<SigningSecretResponse>(request("/api/$webhookName:getSigningSecret")).signingSecret
    }

    // ---------------------------------------------------------------- Import Memos

    suspend fun importMemos(
        context: Context,
        username: String,
        uri: Uri,
        totalSize: Long,
        conflictPolicy: String,
        validateOnly: Boolean,
        onProgress: (Long, Long) -> Unit
    ): ImportMemosResponse = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open selected archive")
        input.use { stream ->
            fun readChunk(size: Int): ByteArray {
                val buf = ByteArray(size)
                var n = 0
                while (n < size) {
                    val r = stream.read(buf, n, size - n)
                    if (r < 0) break
                    n += r
                }
                return if (n == size) buf else buf.copyOf(n)
            }
            var chunkSize = 1 shl 20
            var current = readChunk(chunkSize)
            var uploadId = ""
            var offset = 0L
            var first = true
            onProgress(0L, totalSize)
            while (true) {
                val next = readChunk(chunkSize)
                val finish = next.isEmpty()
                val body = buildJsonObject {
                    put("name", "users/$u")
                    if (first) {
                        putJsonObject("spec") {
                            if (totalSize > 0) put("totalSize", totalSize)
                        }
                    } else {
                        put("uploadId", uploadId)
                    }
                    put("writeOffset", offset)
                    if (current.isNotEmpty()) put("data", Base64.encodeToString(current, Base64.NO_WRAP))
                    put("finishWrite", finish)
                    put("conflictPolicy", conflictPolicy)
                    put("validateOnly", validateOnly)
                }.toString()
                val resp = apiJson.decodeFromString<ImportMemosResponse>(
                    request("/api/users/$u:importMemos", "POST", body, uploadClient)
                )
                if (resp.uploadId.isNotBlank()) uploadId = resp.uploadId
                if (resp.maxChunkSize > 0) chunkSize = minOf(resp.maxChunkSize, 4L * 1024 * 1024).toInt()
                offset = resp.committedSize.takeIf { it > 0 } ?: (offset + current.size)
                onProgress(offset, totalSize)
                if (finish) return@withContext resp
                current = next
                first = false
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }
    }

    suspend fun exportUserMemosZip(context: Context, username: String, outputUri: Uri): Unit = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        val exportUrl = base.trimEnd('/') + "/file/users/${Uri.encode(u)}/export"
        val headReq = Request.Builder().url(exportUrl).head()
            .header("User-Agent", userAgent)
            .apply { if (token.isNotBlank()) header("Authorization", "Bearer $token") }
            .build()
        client.newCall(headReq).execute().use { headResp ->
            if (!headResp.isSuccessful) {
                if (headResp.code == 429) error("Another export is already in progress. Try again shortly.")
                error("Export refused (HTTP ${headResp.code})")
            }
        }
        val getReq = Request.Builder().url(exportUrl).get()
            .header("User-Agent", userAgent)
            .apply { if (token.isNotBlank()) header("Authorization", "Bearer $token") }
            .build()
        uploadClient.newCall(getReq).execute().use { resp ->
            if (!resp.isSuccessful) error("Export failed (HTTP ${resp.code})")
            val body = resp.body ?: error("Empty export response")
            val out = context.contentResolver.openOutputStream(outputUri) ?: error("Cannot open output file")
            out.use { stream -> body.byteStream().copyTo(stream) }
        }
    }

    // ---------------------------------------------------------------- Memos, Relations, Reactions, Shares, Views

    suspend fun list(
        filter: String? = null,
        orderBy: String = "pinned desc, create_time desc",
        state: String = "NORMAL",
        pageSize: Int = 1000
    ): List<Memo> = withContext(Dispatchers.IO) {
        suspend fun fetch(excludeComments: Boolean): List<Memo> {
            val results = linkedMapOf<String, Memo>()
            val seen = mutableSetOf<String>()
            var token: String? = null
            val combinedFilter = when {
                !excludeComments && filter.isNullOrBlank() -> null
                !excludeComments -> filter
                filter.isNullOrBlank() -> "parent == null"
                else -> "($filter) && parent == null"
            }
            do {
                val url = base.trimEnd('/').plus("/api/memos").toHttpUrl().newBuilder()
                    .addQueryParameter("pageSize", pageSize.toString())
                    .addQueryParameter("orderBy", orderBy)
                    .addQueryParameter("state", state)
                combinedFilter?.let { url.addQueryParameter("filter", it) }
                token?.let { url.addQueryParameter("pageToken", it) }
                val page = apiJson.decodeFromString<MemoList>(request(url.build().toString()))
                page.memos.forEach { results[it.name] = it }
                token = page.nextPageToken.takeIf { it.isNotBlank() && seen.add(it) }
            } while (token != null)
            return results.values.toList()
        }
        try {
            fetch(excludeComments = true)
        } catch (e: Exception) {
            if (isParentFilterUnsupported(e)) fetch(excludeComments = false) else throw e
        }
    }

    suspend fun getMemo(name: String): Memo = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(request("/api/$name"))
    }

    suspend fun search(query: String, extraFilter: String? = null, state: String = "NORMAL"): List<Memo> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        val tag = trimmed.takeIf { it.startsWith('#') }?.drop(1)?.trim()?.takeIf { it.isNotEmpty() }
        val predicate = when {
            trimmed.isEmpty() -> null
            tag != null -> "\"${escapeCel(tag)}\" in tags"
            else -> "content.contains(\"${escapeCel(trimmed)}\")"
        }
        val combined = listOfNotNull(predicate, extraFilter?.takeIf { it.isNotBlank() }?.let { "($it)" })
            .joinToString(" && ")
            .takeIf { it.isNotBlank() }
        require((combined?.toByteArray(Charsets.UTF_8)?.size ?: 0) <= 8 * 1024) { "Search filter is too long." }
        list(filter = combined, state = state, pageSize = 200)
    }

    suspend fun create(
        content: String,
        visibility: String = "PRIVATE",
        space: String? = null,
        location: MemoLocation? = null,
        attachments: List<Attachment> = emptyList(),
        relations: List<MemoRelation> = emptyList(),
        parent: String? = null,
        memoId: String? = null,
        pinned: Boolean = false
    ): Memo = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("content", content)
            put("visibility", visibility)
            if (!space.isNullOrBlank()) put("space", space)
            if (!parent.isNullOrBlank()) put("parent", parent)
            if (pinned) put("pinned", true)
            location?.let { loc ->
                putJsonObject("location") {
                    put("placeholder", loc.placeholder)
                    put("latitude", loc.latitude)
                    put("longitude", loc.longitude)
                }
            }
            if (attachments.isNotEmpty()) {
                putJsonArray("attachments") {
                    attachments.forEach { a -> add(buildJsonObject { put("name", a.name) }) }
                }
            }
            if (relations.isNotEmpty()) {
                putJsonArray("relations") {
                    relations.forEach { r ->
                        add(buildJsonObject {
                            putJsonObject("relatedMemo") { put("name", r.relatedMemo.name) }
                            put("type", "REFERENCE")
                        })
                    }
                }
            }
        }.toString()
        val path = "/api/memos" + (memoId?.let { "?memoId=$it" } ?: "")
        apiJson.decodeFromString(request(path, "POST", body))
    }

    suspend fun update(
        memo: Memo,
        mask: List<String> = listOf("content")
    ): Memo = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("name", memo.name)
            if ("content" in mask) put("content", memo.content)
            if ("visibility" in mask) put("visibility", memo.visibility)
            if ("space" in mask) {
                if (memo.space.isNullOrBlank()) put("space", kotlinx.serialization.json.JsonNull)
                else put("space", memo.space)
            }
            if ("pinned" in mask) put("pinned", memo.pinned)
            if ("state" in mask) put("state", memo.state)
            if ("create_time" in mask && memo.createTime.isNotBlank()) put("createTime", memo.createTime)
            if ("update_time" in mask && memo.updateTime.isNotBlank()) put("updateTime", memo.updateTime)
            if ("location" in mask) {
                val loc = memo.location
                if (loc == null) put("location", kotlinx.serialization.json.JsonNull)
                else putJsonObject("location") {
                    put("placeholder", loc.placeholder)
                    put("latitude", loc.latitude)
                    put("longitude", loc.longitude)
                }
            }
        }.toString()
        val url = (base.trimEnd('/') + "/api/${memo.name}").toHttpUrl().newBuilder()
            .addQueryParameter("update_mask", mask.joinToString(","))
            .build().toString()
        apiJson.decodeFromString(request(url, "PATCH", body))
    }

    suspend fun deleteMemo(name: String): Unit = withContext(Dispatchers.IO) {
        request("/api/$name", "DELETE")
    }

    suspend fun comments(parentName: String): List<Memo> = withContext(Dispatchers.IO) {
        val results = linkedMapOf<String, Memo>()
        val seen = mutableSetOf<String>()
        var token: String? = null
        do {
            val url = (base.trimEnd('/') + "/api/memos").toHttpUrl().newBuilder()
                .addQueryParameter("pageSize", "100")
                .addQueryParameter("orderBy", "create_time asc")
                .addQueryParameter("state", "NORMAL")
                .addQueryParameter("filter", "parent == \"${escapeCel(parentName)}\"")
            token?.let { url.addQueryParameter("pageToken", it) }
            val page = apiJson.decodeFromString<MemoList>(request(url.build().toString()))
            page.memos.forEach { results[it.name] = it }
            token = page.nextPageToken.takeIf { it.isNotBlank() && seen.add(it) }
        } while (token != null)
        results.values.toList()
    }

    suspend fun addComment(parentName: String, content: String, visibility: String, space: String? = null): Memo =
        create(content = content, visibility = visibility, space = space, parent = parentName)

    suspend fun listRelations(memoName: String): List<MemoRelation> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString<MemoRelationList>(request("/api/$memoName/relations?pageSize=100")).relations
    }

    suspend fun setRelations(memoName: String, targetMemoNames: List<String>): Unit = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("name", memoName)
            putJsonArray("relations") {
                targetMemoNames.distinct().forEach { target ->
                    add(buildJsonObject {
                        putJsonObject("memo") { put("name", memoName) }
                        putJsonObject("relatedMemo") { put("name", target) }
                        put("type", "REFERENCE")
                    })
                }
            }
        }.toString()
        request("/api/$memoName/relations", "PATCH", body)
    }

    suspend fun listReactions(memoName: String): List<Reaction> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString<ReactionList>(request("/api/$memoName/reactions")).reactions
    }

    suspend fun upsertReaction(memoName: String, reactionType: String): Reaction = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("parent", memoName)
            putJsonObject("reaction") { put("reactionType", reactionType) }
        }.toString()
        apiJson.decodeFromString(request("/api/$memoName/reactions", "POST", body))
    }

    suspend fun deleteReaction(reactionName: String): Unit = withContext(Dispatchers.IO) {
        request("/api/$reactionName", "DELETE")
    }

    suspend fun listShares(memoName: String): List<MemoShare> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString<MemoShareList>(request("/api/$memoName/shares")).memoShares
    }

    suspend fun createShare(memoName: String, expireTime: String? = null): MemoShare = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            if (!expireTime.isNullOrBlank()) put("expireTime", expireTime)
        }.toString()
        apiJson.decodeFromString(request("/api/$memoName/shares", "POST", body))
    }

    suspend fun deleteShare(shareName: String): Unit = withContext(Dispatchers.IO) {
        request("/api/$shareName", "DELETE")
    }

    suspend fun getSharedMemo(shareToken: String): Memo = withContext(Dispatchers.IO) {
        val clean = shareToken.trim().substringAfterLast("/shares/").substringBefore("/memo").trim('/')
        apiJson.decodeFromString(request("/api/shares/$clean/memo", authenticated = false))
    }

    suspend fun getLinkMetadata(url: String): LinkMetadata = withContext(Dispatchers.IO) {
        val reqUrl = (base.trimEnd('/') + "/api/memos/-/linkMetadata").toHttpUrl().newBuilder()
            .addQueryParameter("url", url)
            .build().toString()
        apiJson.decodeFromString(request(reqUrl))
    }

    suspend fun batchGetLinkMetadata(urls: List<String>): List<LinkMetadata> = withContext(Dispatchers.IO) {
        if (urls.isEmpty()) return@withContext emptyList()
        val body = buildJsonObject {
            putJsonArray("urls") { urls.distinct().take(10).forEach { add(JsonPrimitive(it)) } }
        }.toString()
        apiJson.decodeFromString<BatchLinkMetadataResponse>(request("/api/memos/-/linkMetadata:batchGet", "POST", body)).linkMetadata
    }

    // ---------------------------------------------------------------- MemoViews (Saved Filters)

    suspend fun listMemoViews(username: String): List<MemoView> = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        apiJson.decodeFromString<MemoViewList>(request("/api/users/$u/views")).memoViews
    }

    suspend fun getMemoView(viewName: String): MemoView = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(request("/api/$viewName"))
    }

    suspend fun createMemoView(username: String, title: String, filter: String, emoji: String? = null): MemoView = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        val body = buildJsonObject {
            put("title", title)
            put("filter", filter)
            if (!emoji.isNullOrBlank()) putJsonObject("icon") { put("emoji", emoji) }
        }.toString()
        apiJson.decodeFromString(request("/api/users/$u/views", "POST", body))
    }

    suspend fun updateMemoView(view: MemoView): MemoView = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("name", view.name)
            put("title", view.title)
            put("filter", view.filter)
            view.icon?.let { ic ->
                putJsonObject("icon") {
                    ic.emoji?.let { put("emoji", it) }
                    ic.lucide?.let { put("lucide", it) }
                }
            }
        }.toString()
        val url = (base.trimEnd('/') + "/api/${view.name}").toHttpUrl().newBuilder()
            .addQueryParameter("update_mask", "title,filter,icon")
            .build().toString()
        apiJson.decodeFromString(request(url, "PATCH", body))
    }

    suspend fun deleteMemoView(viewName: String): Unit = withContext(Dispatchers.IO) {
        request("/api/$viewName", "DELETE")
    }

    suspend fun reorderMemoViews(username: String, names: List<String>): List<MemoView> = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        val body = buildJsonObject {
            put("parent", "users/$u")
            putJsonArray("names") { names.forEach { add(JsonPrimitive(it)) } }
        }.toString()
        apiJson.decodeFromString<MemoViewList>(request("/api/users/$u/views:reorder", "POST", body)).memoViews
    }

    // ---------------------------------------------------------------- Spaces

    suspend fun listSpaces(): List<Space> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString<SpaceList>(request("/api/spaces")).spaces
    }

    suspend fun getSpace(spaceName: String): Space = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(request("/api/$spaceName"))
    }

    suspend fun createSpace(title: String, description: String, emoji: String? = null): Space = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("title", title)
            if (description.isNotBlank()) put("description", description)
            if (!emoji.isNullOrBlank()) putJsonObject("icon") { put("emoji", emoji) }
        }.toString()
        apiJson.decodeFromString(request("/api/spaces", "POST", body))
    }

    suspend fun updateSpace(spaceName: String, title: String, description: String, emoji: String?): Space = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("name", spaceName)
            put("title", title)
            put("description", description)
            if (!emoji.isNullOrBlank()) putJsonObject("icon") { put("emoji", emoji) }
        }.toString()
        val url = (base.trimEnd('/') + "/api/$spaceName").toHttpUrl().newBuilder()
            .addQueryParameter("update_mask", "title,description,icon")
            .build().toString()
        apiJson.decodeFromString(request(url, "PATCH", body))
    }

    suspend fun deleteSpace(spaceName: String): Unit = withContext(Dispatchers.IO) {
        request("/api/$spaceName", "DELETE")
    }

    suspend fun listSpaceMembers(spaceName: String): List<SpaceMember> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString<SpaceMemberList>(request("/api/$spaceName/members")).spaceMembers
    }

    suspend fun updateSpaceMemberRole(memberName: String, user: String, role: String): SpaceMember = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("name", memberName)
            put("user", user)
            put("role", role)
        }.toString()
        val url = (base.trimEnd('/') + "/api/$memberName").toHttpUrl().newBuilder()
            .addQueryParameter("update_mask", "role")
            .build().toString()
        apiJson.decodeFromString(request(url, "PATCH", body))
    }

    suspend fun deleteSpaceMember(memberName: String): Unit = withContext(Dispatchers.IO) {
        request("/api/$memberName", "DELETE")
    }

    suspend fun listSpaceInvitations(spaceName: String): List<SpaceInvitation> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString<SpaceInvitationList>(request("/api/$spaceName/invitations")).spaceInvitations
    }

    suspend fun listUserSpaceInvitations(username: String): List<SpaceInvitation> = withContext(Dispatchers.IO) {
        val u = username.removePrefix("users/")
        apiJson.decodeFromString<SpaceInvitationList>(request("/api/users/$u/spaceInvitations")).spaceInvitations
    }

    suspend fun createSpaceInvitation(spaceName: String, inviteeUsername: String, role: String): SpaceInvitation = withContext(Dispatchers.IO) {
        val u = inviteeUsername.removePrefix("users/")
        val body = buildJsonObject {
            put("invitee", "users/$u")
            put("role", role)
        }.toString()
        apiJson.decodeFromString(request("/api/$spaceName/invitations", "POST", body))
    }

    suspend fun deleteSpaceInvitation(invitationName: String): Unit = withContext(Dispatchers.IO) {
        request("/api/$invitationName", "DELETE")
    }

    suspend fun acceptSpaceInvitation(invitationName: String): SpaceMember = withContext(Dispatchers.IO) {
        val body = buildJsonObject { put("name", invitationName) }.toString()
        apiJson.decodeFromString(request("/api/$invitationName:accept", "POST", body))
    }

    suspend fun declineSpaceInvitation(invitationName: String): Unit = withContext(Dispatchers.IO) {
        val body = buildJsonObject { put("name", invitationName) }.toString()
        request("/api/$invitationName:decline", "POST", body)
    }

    // ---------------------------------------------------------------- Attachments & Binary Media

    suspend fun listAttachments(filter: String? = null, pageSize: Int = 200): List<Attachment> = withContext(Dispatchers.IO) {
        val results = mutableListOf<Attachment>()
        val seen = mutableSetOf<String>()
        var token: String? = null
        do {
            val url = (base.trimEnd('/') + "/api/attachments").toHttpUrl().newBuilder()
                .addQueryParameter("pageSize", pageSize.toString())
            filter?.takeIf { it.isNotBlank() }?.let { url.addQueryParameter("filter", it) }
            token?.let { url.addQueryParameter("pageToken", it) }
            val page = apiJson.decodeFromString<AttachmentList>(request(url.build().toString()))
            results += page.attachments
            token = page.nextPageToken.takeIf { it.isNotBlank() && seen.add(it) }
        } while (token != null)
        results
    }

    suspend fun getAttachment(name: String): Attachment = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(request("/api/$name"))
    }

    suspend fun createAttachmentInline(
        filename: String,
        mime: String,
        bytes: ByteArray,
        memoName: String? = null,
        mediaMetadata: MediaMetadata? = null
    ): Attachment = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("filename", filename)
            put("type", mime)
            put("content", Base64.encodeToString(bytes, Base64.NO_WRAP))
            if (!memoName.isNullOrBlank()) put("memo", memoName)
            mediaMetadata?.let { put("mediaMetadata", apiJson.encodeToJsonElement(MediaMetadata.serializer(), it)) }
        }.toString()
        apiJson.decodeFromString(request("/api/attachments", "POST", body, uploadClient))
    }

    suspend fun attachments(memoName: String): List<Attachment> = withContext(Dispatchers.IO) {
        val results = mutableListOf<Attachment>()
        val seen = mutableSetOf<String>()
        var token: String? = null
        do {
            val url = (base.trimEnd('/') + "/api/$memoName/attachments").toHttpUrl().newBuilder()
                .addQueryParameter("pageSize", "100")
            token?.let { url.addQueryParameter("pageToken", it) }
            val page = apiJson.decodeFromString<AttachmentList>(request(url.build().toString()))
            results += page.attachments
            token = page.nextPageToken.takeIf { it.isNotBlank() && seen.add(it) }
        } while (token != null)
        results
    }

    fun attachmentUid(attachment: Attachment): String =
        attachment.name.substringAfterLast('/').replace(SAFE_UID_REGEX, "_")

    fun attachmentUrl(attachment: Attachment): String =
        attachment.externalLink.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            ?: (base.trimEnd('/') + "/file/attachments/${attachmentUid(attachment)}")

    private fun withShareQueryParam(link: String, param: String): String? {
        if (link.isBlank() || !link.contains("share_token=")) return null
        val parsed = runCatching { link.toHttpUrl() }.getOrNull() ?: return null
        return parsed.newBuilder().setQueryParameter(param, "true").build().toString()
    }

    fun thumbnailUrl(attachment: Attachment): String =
        withShareQueryParam(attachment.externalLink, "thumbnail")
            ?: attachment.externalLink.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            ?: (base.trimEnd('/') + "/file/attachments/${attachmentUid(attachment)}?thumbnail=true")

    fun motionUrl(attachment: Attachment): String =
        withShareQueryParam(attachment.externalLink, "motion")
            ?: (base.trimEnd('/') + "/file/attachments/${attachmentUid(attachment)}?motion=true")

    fun userAvatarUrl(u: User): String =
        u.avatarUrl.takeIf { it.startsWith("data:") || it.startsWith("http://") || it.startsWith("https://") }
            ?: (base.trimEnd('/') + "/file/users/${Uri.encode(u.username)}/avatar")

    fun resolveMarkdownUrl(rawUrl: String): String = when {
        rawUrl.startsWith("http://") || rawUrl.startsWith("https://") -> rawUrl
        rawUrl.startsWith("/file/") -> base.trimEnd('/') + rawUrl
        rawUrl.startsWith("file/") -> base.trimEnd('/') + "/" + rawUrl
        else -> rawUrl
    }

    fun needsAuthHeader(url: String): Boolean {
        val resolved = resolveMarkdownUrl(url)
        val b = base.trimEnd('/')
        return b.isNotBlank() && resolved.startsWith(b)
    }

    private fun attachmentCacheFile(attachment: Attachment, outputDir: File): File =
        cachedAttachmentFileFor(attachment, outputDir)

    fun cachedAttachment(attachment: Attachment, outputDir: File): File? =
        findCachedAttachmentFile(attachment, outputDir)

    fun attachmentStream(attachment: Attachment): MediaStream = MediaStream(
        attachmentUrl(attachment),
        if (attachment.externalLink.isBlank() && token.isNotBlank()) mapOf("Authorization" to "Bearer $token", "User-Agent" to userAgent) else emptyMap()
    )

    fun motionStream(attachment: Attachment): MediaStream = MediaStream(
        motionUrl(attachment),
        if (token.isNotBlank()) mapOf("Authorization" to "Bearer $token", "User-Agent" to userAgent) else emptyMap()
    )

    suspend fun fetchThumbnailBitmap(attachment: Attachment, cacheDir: File, maxEdge: Int = 600): Bitmap? {
        val edge = if (G.lowRamMode) minOf(maxEdge, 360) else maxEdge
        return fetchImageBitmapUrl(thumbnailUrl(attachment), cacheDir, "thumb_${attachmentUid(attachment)}", edge)
    }

    suspend fun fetchImageBitmapUrl(url: String, cacheDir: File, cacheKey: String? = null, maxEdge: Int = 1024): Bitmap? = withContext(Dispatchers.IO) {
        val effectiveMaxEdge = if (G.lowRamMode) minOf(maxEdge, 640) else maxEdge
        if (url.startsWith("data:image/", ignoreCase = true) && url.contains(";base64,")) {
            val key = cacheKey ?: url.hashCode().toUInt().toString()
            ThumbnailCache.get(key)?.let { return@withContext it }
            val b64 = url.substringAfter(";base64,")
            val raw = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull() ?: return@withContext null
            val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size)
            if (bmp != null) ThumbnailCache.put(key, bmp)
            return@withContext bmp
        }
        val resolved = resolveMarkdownUrl(url)
        val key = cacheKey ?: resolved.hashCode().toUInt().toString()
        ThumbnailCache.get(key)?.let { return@withContext it }

        if (!cacheDir.exists()) cacheDir.mkdirs()
        val diskFile = File(cacheDir, "img_${key.replace(SAFE_UID_REGEX, "_")}.bin")
        if (!diskFile.isFile || diskFile.length() == 0L) {
            val req = Request.Builder().url(resolved)
                .header("User-Agent", userAgent)
                .apply {
                    if (needsAuthHeader(resolved) && token.isNotBlank()) header("Authorization", "Bearer $token")
                }.build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val bytes = resp.body?.bytes() ?: return@withContext null
                if (bytes.isEmpty()) return@withContext null
                diskFile.writeBytes(bytes)
            }
        }
        val bmp = decodeScaledBitmap(diskFile, effectiveMaxEdge)
        if (bmp != null) ThumbnailCache.put(key, bmp)
        trimMediaCache(cacheDir)
        bmp
    }

    suspend fun downloadAttachment(
        attachment: Attachment,
        outputDir: File,
        onProgress: ((Long, Long) -> Unit)? = null
    ): File = withContext(Dispatchers.IO) {
        if (!outputDir.exists() && !outputDir.mkdirs()) error("Cannot create attachment cache")
        cachedAttachment(attachment, outputDir)?.let { return@withContext it }
        val output = attachmentCacheFile(attachment, outputDir)
        downloadToFile(attachmentUrl(attachment), needsAuth = attachment.externalLink.isBlank(), expectedSize = attachment.size, output = output, onProgress = onProgress)
    }

    suspend fun downloadMotionClip(attachment: Attachment, outputDir: File): File = withContext(Dispatchers.IO) {
        if (!outputDir.exists() && !outputDir.mkdirs()) error("Cannot create attachment cache")
        val output = File(outputDir, "${attachmentUid(attachment)}_motion.mp4")
        if (output.isFile && output.length() > 0) return@withContext output
        downloadToFile(motionUrl(attachment), needsAuth = true, expectedSize = 0L, output = output, onProgress = null)
    }

    suspend fun downloadRange(attachment: Attachment, startByte: Long, endByte: Long): ByteArray = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(attachmentUrl(attachment))
            .header("User-Agent", userAgent)
            .header("Range", "bytes=$startByte-$endByte")
            .apply {
                if (attachment.externalLink.isBlank() && token.isNotBlank()) header("Authorization", "Bearer $token")
            }.build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 206) error("Range request failed (HTTP ${resp.code})")
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    private fun downloadToFile(
        url: String,
        needsAuth: Boolean,
        expectedSize: Long,
        output: File,
        onProgress: ((Long, Long) -> Unit)?
    ): File {
        val request = Request.Builder().url(url).header("User-Agent", userAgent).apply {
            if (needsAuth && token.isNotBlank()) header("Authorization", "Bearer $token")
        }.build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("Attachment download failed (HTTP ${response.code})")
            val body = response.body ?: error("Attachment response was empty")
            val temp = File(output.parentFile, "${output.name}.tmp")
            val total = body.contentLength().takeIf { it > 0 } ?: expectedSize
            body.byteStream().use { input ->
                temp.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var lastReport = 0L
                    onProgress?.invoke(0L, total)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        done += read
                        val now = System.nanoTime()
                        if (onProgress != null && now - lastReport > 80_000_000L) {
                            lastReport = now
                            onProgress(done, total)
                        }
                    }
                    onProgress?.invoke(done, total)
                }
            }
            if (!temp.renameTo(output)) { temp.copyTo(output, overwrite = true); temp.delete() }
        }
        return output
    }

    suspend fun uploadAttachment(
        context: Context,
        item: UploadItem,
        includeMediaMetadata: Boolean = true,
        replaceAttachmentName: String? = null,
        onProgress: (Long, Long) -> Unit
    ): Attachment = withContext(Dispatchers.IO) {
        val total = item.size.takeIf { it > 0 } ?: 0L
        val mediaMeta = if (includeMediaMetadata && item.mime.startsWith("image/", ignoreCase = true)) {
            extractImageMetadata(context, item.uri)
        } else null

        val input = context.contentResolver.openInputStream(item.uri) ?: error("Cannot read ${item.filename}")
        input.use { stream ->
            fun readChunk(size: Int): ByteArray {
                val buffer = ByteArray(size)
                var n = 0
                while (n < size) {
                    val r = stream.read(buffer, n, size - n)
                    if (r < 0) break
                    n += r
                }
                return if (n == size) buffer else buffer.copyOf(n)
            }
            var chunkSize = 1 shl 20
            var current = readChunk(chunkSize)
            var uploadId = ""
            var offset = 0L
            var first = true
            onProgress(0L, total)
            while (true) {
                val next = readChunk(chunkSize)
                val finish = next.isEmpty()
                val body = buildJsonObject {
                    if (first) {
                        putJsonObject("spec") {
                            putJsonObject("attachment") {
                                put("filename", item.filename)
                                put("type", item.mime)
                                mediaMeta?.let { meta ->
                                    put("mediaMetadata", apiJson.encodeToJsonElement(MediaMetadata.serializer(), meta))
                                }
                            }
                            if (!replaceAttachmentName.isNullOrBlank()) put("replaceAttachment", replaceAttachmentName)
                            if (total > 0) put("totalSize", total)
                        }
                    } else put("uploadId", uploadId)
                    put("writeOffset", offset)
                    if (current.isNotEmpty()) put("data", Base64.encodeToString(current, Base64.NO_WRAP))
                    put("finishWrite", finish)
                }
                val reply = apiJson.parseToJsonElement(request("/api/attachments:upload", "POST", body.toString(), uploadClient)).jsonObject
                uploadId = reply["uploadId"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: uploadId
                reply["maxChunkSize"]?.jsonPrimitive?.content?.toLongOrNull()?.let { max ->
                    if (max > 0) chunkSize = minOf(max, 2L * 1024 * 1024).toInt()
                }
                offset += current.size
                onProgress(offset, total)
                if (finish) {
                    val attachment = reply["attachment"] as? JsonObject ?: error("Upload finished without an attachment")
                    return@withContext apiJson.decodeFromJsonElement(Attachment.serializer(), attachment)
                }
                current = next
                first = false
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }
    }

    suspend fun renameAttachment(attachment: Attachment, filename: String): Attachment = withContext(Dispatchers.IO) {
        val body = buildJsonObject { put("name", attachment.name); put("filename", filename) }.toString()
        val url = (base.trimEnd('/') + "/api/${attachment.name}").toHttpUrl().newBuilder()
            .addQueryParameter("update_mask", "filename")
            .build().toString()
        apiJson.decodeFromString(request(url, "PATCH", body))
    }

    suspend fun deleteAttachments(names: List<String>): Unit = withContext(Dispatchers.IO) {
        names.distinct().chunked(100).forEach { chunk ->
            if (chunk.size == 1) request("/api/${chunk[0]}", "DELETE")
            else request("/api/attachments:batchDelete", "POST", buildJsonObject {
                putJsonArray("names") { chunk.forEach { add(JsonPrimitive(it)) } }
            }.toString())
        }
    }

    fun forgetCached(attachments: List<Attachment>, outputDir: File) {
        attachments.forEach {
            runCatching { attachmentCacheFile(it, outputDir).delete() }
            ThumbnailCache.remove("thumb_${attachmentUid(it)}")
        }
    }

    suspend fun setAttachments(memoName: String, names: List<String>): Unit = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("name", memoName)
            putJsonArray("attachments") { names.forEach { n -> add(buildJsonObject { put("name", n) }) } }
        }.toString()
        request("/api/$memoName/attachments", "PATCH", body)
    }

    // ---------------------------------------------------------------- AI Transcription

    suspend fun transcribeAudio(file: File, contentType: String = "audio/mp4"): String = withContext(Dispatchers.IO) {
        val b64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
        val body = buildJsonObject {
            putJsonObject("audio") {
                put("content", b64)
                put("filename", file.name)
                put("contentType", contentType)
            }
        }.toString()
        apiJson.decodeFromString<TranscribeResponse>(request("/api/ai:transcribe", "POST", body, uploadClient)).text
    }
}

// ---------------------------------------------------------------- Helpers

internal fun escapeCel(s: String): String =
    s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t")

internal fun isParentFilterUnsupported(error: Throwable): Boolean =
    error.message.orEmpty().contains("undeclared reference to 'parent'", ignoreCase = true) ||
        error.message.orEmpty().contains("undeclared reference to parent", ignoreCase = true)

internal fun isServerOfflineFailure(error: Throwable): Boolean {
    if (error is MemosException) {
        if (error.httpCode == 401 || error.grpcCode == 16) return false
        return error.httpCode == 408 || error.httpCode >= 500
    }
    val status = HTTP_STATUS_REGEX
        .find(error.message.orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull()
    return status == null || status == 408 || status >= 500
}

private fun decodeScaledBitmap(file: File, maxEdge: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / sample > maxEdge) sample *= 2
    val bitmap = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val degrees = runCatching {
        when (ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }.getOrDefault(0f)
    if (degrees == 0f) return bitmap
    val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
    if (rotated !== bitmap) bitmap.recycle()
    return rotated
}

internal fun attachmentUidOf(attachment: Attachment): String =
    attachment.name.substringAfterLast('/').replace(SAFE_UID_REGEX, "_")

internal fun cachedAttachmentFileFor(attachment: Attachment, outputDir: File): File {
    val safeName = attachment.filename.substringAfterLast('/').substringAfterLast('\\')
        .replace(SAFE_FILENAME_REGEX, "_").ifBlank { "attachment" }
    val uid = attachmentUidOf(attachment).ifBlank { "x" + attachment.filename.hashCode().toUInt() }
    return File(outputDir, "${uid}_$safeName")
}

internal fun findCachedAttachmentFile(attachment: Attachment, outputDir: File): File? =
    cachedAttachmentFileFor(attachment, outputDir).takeIf {
        it.isFile && it.length() > 0 && (attachment.size <= 0 || it.length() == attachment.size)
    }

internal fun resolveMarkdownUrlWithBase(base: String, rawUrl: String): String = when {
    rawUrl.startsWith("http://") || rawUrl.startsWith("https://") -> rawUrl
    rawUrl.startsWith("/file/") -> base.trimEnd('/') + rawUrl
    rawUrl.startsWith("file/") -> base.trimEnd('/') + "/" + rawUrl
    else -> rawUrl
}

internal suspend fun loadOfflineCachedBitmap(
    url: String,
    baseUrl: String,
    cacheDir: File,
    cacheKey: String? = null,
    maxEdge: Int = 1024
): Bitmap? = withContext(Dispatchers.IO) {
    val effectiveMaxEdge = if (G.lowRamMode) minOf(maxEdge, 640) else maxEdge
    val resolved = resolveMarkdownUrlWithBase(baseUrl, url)
    val key = cacheKey ?: resolved.hashCode().toUInt().toString()
    ThumbnailCache.get(key)?.let { return@withContext it }
    val diskFile = File(cacheDir, "img_${key.replace(SAFE_UID_REGEX, "_")}.bin")
    if (!diskFile.isFile || diskFile.length() == 0L) return@withContext null
    decodeScaledBitmap(diskFile, effectiveMaxEdge)?.also { ThumbnailCache.put(key, it) }
}

internal suspend fun loadOfflineCachedThumbnail(attachment: Attachment, baseUrl: String, cacheDir: File): Bitmap? {
    val uid = attachmentUidOf(attachment)
    val url = attachment.externalLink.takeIf { it.startsWith("https://") || it.startsWith("http://") }
        ?: (baseUrl.trimEnd('/') + "/file/attachments/$uid?thumbnail=true")
    val edge = if (G.lowRamMode) 360 else 600
    return loadOfflineCachedBitmap(url, baseUrl, cacheDir, "thumb_$uid", edge)
}

internal fun trimMediaCache(dir: File, maxBytes: Long = 150L * 1024L * 1024L) {
    if (!dir.isDirectory) return
    val files = dir.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: return
    var total = files.sumOf { it.length() }
    for (f in files) {
        if (total <= maxBytes) break
        val len = f.length()
        if (f.delete()) total -= len
    }
}

internal fun parseExifRationalOrNull(raw: String?) = raw

internal fun encodeAvatarDataUri(context: Context, uri: Uri): String {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    var sample = 1
    while (max(opts.outWidth, opts.outHeight) / sample > 512) sample *= 2
    val bmp = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: error("Cannot decode image")
    val baos = java.io.ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.JPEG, 85, baos)
    bmp.recycle()
    val bytes = baos.toByteArray()
    require(bytes.size <= 1_800_000) { "Avatar image is too large" }
    return "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
}

internal fun extractImageMetadata(context: Context, uri: Uri): MediaMetadata? = runCatching {
    val stream = context.contentResolver.openInputStream(uri) ?: return null
    stream.use { input ->
        val exif = ExifInterface(input)
        var width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
        var height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
        if (width <= 0 || height <= 0) {
            context.contentResolver.openInputStream(uri)?.use { dimStream ->
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(dimStream, null, opts)
                width = opts.outWidth
                height = opts.outHeight
            }
        }
        val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0).takeIf { it in 1..8 }
        val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim()?.takeIf { it.isNotEmpty() }
        val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim()?.takeIf { it.isNotEmpty() }
        val lens = exif.getAttribute("LensModel")?.trim()?.takeIf { it.isNotEmpty() }
        val fNum = parseExifRational(exif.getAttribute(ExifInterface.TAG_F_NUMBER))
        val exposure = parseExifRational(exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME))
        val focal = parseExifRational(exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH))
        val iso = exif.getAttributeInt("PhotographicSensitivity", 0).takeIf { it > 0 }
            ?: exif.getAttributeInt(ExifInterface.TAG_ISO_SPEED_RATINGS, 0).takeIf { it > 0 }
        val rawDate = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
        val offset = exif.getAttribute("OffsetTimeOriginal")
            ?: exif.getAttribute("OffsetTime")
            ?: ""
        val captureTime = rawDate?.let { d ->
            runCatching {
                val parsed = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(d)
                if (parsed != null) {
                    val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getDefault() }
                    CaptureTime(isoFmt.format(parsed), offset)
                } else null
            }.getOrNull()
        }
        val latLong = FloatArray(2)
        val hasGps = exif.getLatLong(latLong)
        val alt = exif.getAltitude(Double.NaN).takeIf { !it.isNaN() }
        val loc = if (hasGps) ExifLocation(latLong[0].toDouble(), latLong[1].toDouble(), alt) else null

        val photo = if (listOfNotNull(captureTime, loc, orientation, make, model, lens, fNum, exposure, iso, focal).isNotEmpty()) {
            PhotoMetadata(captureTime, loc, orientation, make, model, lens, fNum, exposure, iso, focal)
        } else null

        if (width > 0 && height > 0 || photo != null) {
            MediaMetadata(width = width.coerceAtLeast(0), height = height.coerceAtLeast(0), photo = photo)
        } else null
    }
}.getOrNull()

private fun parseExifRational(raw: String?): Double? {
    if (raw.isNullOrBlank()) return null
    val slash = raw.indexOf('/')
    return if (slash > 0) {
        val num = raw.substring(0, slash).toDoubleOrNull() ?: return null
        val den = raw.substring(slash + 1).toDoubleOrNull() ?: return null
        if (den == 0.0) null else num / den
    } else raw.toDoubleOrNull()
}

// ---------------------------------------------------------------- SSE Client

internal class SseClient(
    private val client: OkHttpClient,
    private val baseUrl: String,
    private val tokenProvider: () -> String,
    private val userAgent: String = "umeos/1.0"
) {
    private val _events = MutableSharedFlow<SseEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<SseEvent> = _events

    private val _connected = kotlinx.coroutines.flow.MutableStateFlow(false)
    val connected: kotlinx.coroutines.flow.StateFlow<Boolean> = _connected

    private var job: Job? = null

    fun start(scope: CoroutineScope, onStreamBroken: (() -> Unit)? = null) {
        job?.cancel()
        job = scope.launch(Dispatchers.IO) {
            var backoffMs = 2_000L
            while (isActive) {
                try {
                    connect { backoffMs = 2_000L }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: IOException) {
                    _connected.value = false
                    onStreamBroken?.invoke()
                    delay(backoffMs)
                    backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
                } catch (_: Throwable) {
                    _connected.value = false
                    onStreamBroken?.invoke()
                    delay(5_000L)
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _connected.value = false
    }

    private fun connect(onConnected: () -> Unit) {
        val token = tokenProvider()
        if (token.isBlank() || baseUrl.isBlank()) throw IOException("Not configured")
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/sse")
            .header("Authorization", "Bearer $token")
            .header("Accept", "text/event-stream")
            .header("User-Agent", userAgent)
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("SSE refused: HTTP ${resp.code}")
            }
            _connected.value = true
            onConnected()
            val source = resp.body?.source() ?: throw IOException("Empty SSE body")
            while (true) {
                val line = source.readUtf8Line() ?: return
                if (line.startsWith(":") || line.isBlank()) continue
                if (line.startsWith("data:")) {
                    val payload = line.removePrefix("data:").trim()
                    runCatching { apiJson.decodeFromString<SseEvent>(payload) }.getOrNull()?.let {
                        _events.tryEmit(it)
                    }
                }
            }
        }
    }
}

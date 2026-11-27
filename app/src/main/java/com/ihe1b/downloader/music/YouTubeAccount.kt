package com.ihe1b.downloader.music

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.util.Log
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class AccountState(
    val connected: Boolean = false,
    val identity: Identity? = null,
    val busy: Boolean = false,
    val error: String? = null,
)

sealed interface ConnectStep {
    data object Done : ConnectStep
    /** Google needs to show its own consent screen: launch this, then call [YouTubeAccount.finish]. */
    data class ShowGoogleScreen(val sender: IntentSender) : ConnectStep
    data class Failed(val message: String) : ConnectStep
}

/**
 * The user's YouTube account through the OFFICIAL Google authorization (Google Identity Services)
 * with the read-only YouTube scope. The password is typed on Google's own screen, never in ihe1b.
 * Only a "connected" flag is saved; the access token stays in memory and is never logged. Google
 * renews it silently; if it cannot, the user is asked to reconnect.
 *
 * App-owner setup (once): a Google Cloud project with YouTube Data API v3 enabled and an Android
 * OAuth client for package com.ihe1b.downloader + the app's signing SHA-1 (see docs/YOUTUBE_SETUP.md).
 */
object YouTubeAccount {
    private const val TAG = "IHE1B"
    private const val KEY_CONNECTED = "yt_connected"
    private const val KEY_NAME = "yt_name"
    private const val KEY_AVATAR = "yt_avatar"
    /** Which Google account the user picked (an email, not a secret). Used so renewals stay on that account. */
    private const val KEY_ACCOUNT = "yt_account"

    private val _state = MutableStateFlow(AccountState())
    val state: StateFlow<AccountState> = _state

    @Volatile private var token: String? = null
    @Volatile private var tokenAt = 0L

    fun init(ctx: Context) {
        val p = ctx.getSharedPreferences("app", 0)
        if (p.getBoolean(KEY_CONNECTED, false)) {
            _state.value = AccountState(connected = true, identity = p.getString(KEY_NAME, null)?.let { Identity(it, p.getString(KEY_AVATAR, null)) })
        }
    }

    private fun request(account: android.accounts.Account?) = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(YT_SCOPE)))
        .apply { if (account != null) setAccount(account) }
        .build()

    private fun savedAccount(ctx: Context): android.accounts.Account? =
        ctx.getSharedPreferences("app", 0).getString(KEY_ACCOUNT, null)?.let { android.accounts.Account(it, "com.google") }

    /**
     * Google Play services keeps a copy of the last token. After a disconnect (revoked at Google) or a
     * 401, that copy must be dropped, otherwise the same dead token comes back on every connect.
     */
    private suspend fun dropCachedToken(ctx: Context, t: String?) {
        if (t == null) return
        withContext(Dispatchers.IO) { runCatching { com.google.android.gms.auth.GoogleAuthUtil.clearToken(ctx, t) } }
    }

    private var pendingAccount: android.accounts.Account? = null

    /** Cheap check that Google still accepts [t] (token sent in the header, never in the URL). */
    private suspend fun tokenWorks(t: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL("$YT_API/channels?part=id&mine=true").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10_000; c.readTimeout = 10_000
                c.setRequestProperty("Authorization", "Bearer $t")
                c.responseCode != 401
            } finally { c.disconnect() }
        }.getOrDefault(true) // offline: don't throw the token away
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { c.resume(it) }
        addOnFailureListener { c.resumeWithException(it) }
    }

    private fun describe(t: Throwable): String = when ((t as? ApiException)?.statusCode) {
        10 -> "Google sign-in isn't set up for this app yet (see the setup guide)"
        7 -> "No internet connection"
        16, 12501 -> "Sign-in canceled"
        else -> "Couldn't connect: ${t.javaClass.simpleName}"
    }

    /** Step 1 of connecting (after the user picked [account] in the system account list). */
    suspend fun connect(ctx: Context, account: android.accounts.Account?): ConnectStep {
        _state.update { it.copy(busy = true, error = null) }
        pendingAccount = account
        return try {
            val client = com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(ctx)
            var r = client.authorize(request(account)).await()
            // A token cached from an earlier session may already be dead: drop it and ask again.
            if (!r.hasResolution() && r.accessToken != null && !tokenWorks(r.accessToken!!)) {
                dropCachedToken(ctx, r.accessToken)
                r = client.authorize(request(account)).await()
            }
            if (r.hasResolution()) {
                _state.update { it.copy(busy = false) }
                ConnectStep.ShowGoogleScreen(r.pendingIntent!!.intentSender)
            } else {
                accept(ctx, r)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "authorize failed: ${t.javaClass.simpleName}")
            val msg = describe(t)
            _state.update { it.copy(busy = false, error = msg) }
            ConnectStep.Failed(msg)
        }
    }

    /** Step 2: the result of Google's consent screen. */
    suspend fun finish(ctx: Context, data: Intent?): ConnectStep = try {
        if (data == null) throw ApiException(com.google.android.gms.common.api.Status.RESULT_CANCELED)
        val r = com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(data)
        accept(ctx, r)
    } catch (t: Throwable) {
        val msg = describe(t)
        _state.update { it.copy(busy = false, error = msg) }
        ConnectStep.Failed(msg)
    }

    private suspend fun accept(ctx: Context, r: AuthorizationResult): ConnectStep {
        val t = r.accessToken ?: return ConnectStep.Failed("Google didn't grant access").also { _state.update { s -> s.copy(busy = false, error = it.message) } }
        token = t
        tokenAt = System.currentTimeMillis()
        val identity = runCatching { parseIdentity(get(ctx, "channels?part=snippet&mine=true")) }.getOrNull()
        ctx.getSharedPreferences("app", 0).edit()
            .putBoolean(KEY_CONNECTED, true).putString(KEY_NAME, identity?.name).putString(KEY_AVATAR, identity?.avatar)
            .apply { pendingAccount?.let { putString(KEY_ACCOUNT, it.name) } }
            .apply()
        _state.value = AccountState(connected = true, identity = identity)
        return ConnectStep.Done
    }

    /** Fresh token, renewed silently by Google when older than ~50 minutes. */
    private suspend fun accessToken(ctx: Context): String {
        token?.takeIf { System.currentTimeMillis() - tokenAt < 50 * 60_000L }?.let { return it }
        val r = com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(ctx).authorize(request(savedAccount(ctx))).await()
        if (r.hasResolution() || r.accessToken == null) {
            _state.update { it.copy(error = "Please reconnect your YouTube account") }
            throw IllegalStateException("Please reconnect your YouTube account")
        }
        token = r.accessToken
        tokenAt = System.currentTimeMillis()
        return token!!
    }

    private suspend fun get(ctx: Context, path: String, retried: Boolean = false): String {
        val t = accessToken(ctx)
        return withContext(Dispatchers.IO) {
            val c = URL("$YT_API/$path").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 15_000; c.readTimeout = 20_000
                c.setRequestProperty("Authorization", "Bearer $t")
                c.setRequestProperty("Accept", "application/json")
                val code = c.responseCode
                if (code in 200..299) return@withContext c.inputStream.bufferedReader().use { it.readText() }
                val body = c.errorStream?.bufferedReader()?.use { it.readText() }
                if (code == 401 && !retried) { com.google.android.gms.auth.GoogleAuthUtil.clearToken(ctx, t); token = null; return@withContext null }
                throw IllegalStateException(apiErrorMessage(code, body))
            } finally { c.disconnect() }
        } ?: get(ctx, path, retried = true) // token expired early: renew once
    }

    private fun page(token: String?) = token?.let { "&pageToken=" + URLEncoder.encode(it, "UTF-8") }.orEmpty()

    suspend fun liked(ctx: Context, pageToken: String? = null) =
        parseVideosPage(get(ctx, "videos?part=snippet,contentDetails&myRating=like&maxResults=50" + page(pageToken)))

    suspend fun subscriptions(ctx: Context, pageToken: String? = null) =
        parseSubscriptionsPage(get(ctx, "subscriptions?part=snippet&mine=true&maxResults=50&order=alphabetical" + page(pageToken)))

    suspend fun playlists(ctx: Context, pageToken: String? = null) =
        parsePlaylistsPage(get(ctx, "playlists?part=snippet&mine=true&maxResults=50" + page(pageToken)))

    suspend fun playlistItems(ctx: Context, playlistId: String, pageToken: String? = null) =
        parsePlaylistItemsPage(get(ctx, "playlistItems?part=snippet,contentDetails&maxResults=50&playlistId=" + URLEncoder.encode(playlistId, "UTF-8") + page(pageToken)))

    /** Revokes ihe1b's access at Google and forgets the account on this phone. */
    suspend fun disconnect(ctx: Context) {
        // The token may only be in Google Play services' cache (e.g. after an app restart): fetch it
        // silently so it can be revoked at Google and dropped from the cache.
        val t = token ?: runCatching {
            com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(ctx).authorize(request(savedAccount(ctx))).await()
                .takeIf { !it.hasResolution() }?.accessToken
        }.getOrNull()
        token = null
        ctx.getSharedPreferences("app", 0).edit().remove(KEY_CONNECTED).remove(KEY_NAME).remove(KEY_AVATAR).remove(KEY_ACCOUNT).apply()
        _state.value = AccountState()
        dropCachedToken(ctx, t)
        if (t != null) withContext(Dispatchers.IO) {
            runCatching {
                val c = URL("https://oauth2.googleapis.com/revoke").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                c.outputStream.use { it.write("token=${URLEncoder.encode(t, "UTF-8")}".toByteArray()) }
                c.responseCode; c.disconnect()
            }
        }
    }
}

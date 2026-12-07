package com.nejuni.umeos

import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.security.SecureRandom

internal data class PendingOAuthState(
    val baseUrl: String,
    val idpName: String,
    val state: String,
    val codeVerifier: String,
    val redirectUri: String = "umeos://oauth/callback"
)

private fun randomUrlSafe(bytes: Int): String {
    val buf = ByteArray(bytes)
    SecureRandom().nextBytes(buf)
    return Base64.encodeToString(buf, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}

private fun pkceChallenge(verifier: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
    return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}

internal fun buildOAuthAuthorizationUrl(idp: IdentityProvider, pending: PendingOAuthState): String? {
    val cfg = idp.config?.oauth2Config ?: return null
    if (cfg.authUrl.isBlank() || cfg.clientId.isBlank()) return null
    val scopes = cfg.scopes.joinToString(" ").ifBlank { "openid email profile" }
    return Uri.parse(cfg.authUrl).buildUpon()
        .appendQueryParameter("client_id", cfg.clientId)
        .appendQueryParameter("redirect_uri", pending.redirectUri)
        .appendQueryParameter("response_type", "code")
        .appendQueryParameter("scope", scopes)
        .appendQueryParameter("state", pending.state)
        .appendQueryParameter("code_challenge", pkceChallenge(pending.codeVerifier))
        .appendQueryParameter("code_challenge_method", "S256")
        .build()
        .toString()
}

@Composable
internal fun ConnectingScreen() {
    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.glass().padding(24.dp)) {
            Text("Reconnecting to Memos…", style = MaterialTheme.typography.headlineSmall, color = G.yellow)
            Spacer(Modifier.height(16.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = G.yellow, trackColor = G.fg.copy(alpha = 0.12f))
        }
    }
}

@Composable
internal fun ConnectScreen(
    base: String,
    onBase: (String) -> Unit,
    pat: String,
    onPat: (String) -> Unit,
    hasSavedToken: Boolean,
    busy: Boolean,
    error: String,
    onLocal: () -> Unit,
    onConnectPat: () -> Unit,
    onConnectPassword: (username: String, password: String, register: Boolean, displayName: String) -> Unit,
    onStartSso: (idp: IdentityProvider, pending: PendingOAuthState) -> Unit,
    onOpenSharedToken: (baseUrl: String, token: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(0) } // 0 = PAT, 1 = Password, 2 = SSO
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var registerMode by remember { mutableStateOf(false) }

    var probing by remember { mutableStateOf(false) }
    var probeError by remember { mutableStateOf("") }
    var profile by remember { mutableStateOf<InstanceProfile?>(null) }
    var generalSetting by remember { mutableStateOf<InstanceGeneralSetting?>(null) }
    var idps by remember { mutableStateOf<List<IdentityProvider>>(emptyList()) }
    var shareInput by remember { mutableStateOf("") }
    var shareOpen by remember { mutableStateOf(false) }

    fun probeHost() {
        val clean = base.trim().trimEnd('/')
        if (clean.isBlank()) return
        scope.launch {
            probing = true
            probeError = ""
            try {
                val api = MemosApi(clean, "")
                profile = api.instanceProfile()
                generalSetting = runCatching { api.instanceSetting("GENERAL").generalSetting }.getOrNull()
                idps = runCatching { api.identityProviders() }.getOrDefault(emptyList())
            } catch (e: Exception) {
                probeError = friendlyMessage(e)
            } finally {
                probing = false
            }
        }
    }

    val patTrimmed = pat.trim()
    val patInvalidFormat = patTrimmed.isNotEmpty() && !isValidPat(patTrimmed)
    val disallowPassword = generalSetting?.disallowPasswordAuth == true
    val disallowRegistration = generalSetting?.disallowUserRegistration == true

    Box(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(18.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.glass().verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val title = generalSetting?.customProfile?.title?.takeIf { it.isNotBlank() } ?: "Connect to Memos"
            Text(title, style = MaterialTheme.typography.headlineMedium, color = G.yellow)
            profile?.let { p ->
                Text(
                    "Server v${p.version} · ${p.accessMode}${if (p.demo) " · demo" else ""}",
                    color = G.aqua,
                    fontSize = 12.sp
                )
            } ?: Text("Enter your server URL and sign in.", color = G.fg4)

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    base,
                    onBase,
                    label = { Text("Server URL") },
                    singleLine = true,
                    shape = Glass.small,
                    colors = glassFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                GlassPillButton(
                    if (probing) "…" else "Check",
                    onClick = { probeHost() },
                    enabled = !probing && !busy && base.isNotBlank(),
                    color = G.yellow,
                    height = 48.dp
                )
            }
            if (probeError.isNotBlank()) Text(probeError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Token (PAT)", "Password", "SSO").forEachIndexed { idx, label ->
                    val active = mode == idx
                    val accent = if (active) G.yellow else G.fg4
                    Box(
                        Modifier.weight(1f)
                            .clip(Glass.pill)
                            .background(G.pillBg(accent, active = active))
                            .border(0.9.dp, G.pillBorder(accent, active = active), Glass.pill)
                            .clickable { mode = idx }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, color = if (active) G.pillText(G.yellow, active = true) else G.fg4, fontSize = 12.sp)
                    }
                }
            }

            when (mode) {
                0 -> {
                    OutlinedTextField(
                        pat,
                        onPat,
                        label = { Text("Personal Access Token") },
                        placeholder = { Text(if (hasSavedToken) "Using saved token (or paste new)" else "memos_pat_...") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        isError = patInvalidFormat,
                        shape = Glass.small,
                        colors = glassFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (patInvalidFormat) {
                        Text("PAT should start with memos_pat_ followed by 32–46 characters.", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                    }
                    Button(
                        enabled = !busy && base.isNotBlank() && ((patTrimmed.isNotEmpty() && !patInvalidFormat) || (patTrimmed.isEmpty() && hasSavedToken)),
                        onClick = onConnectPat,
                        shape = Glass.pill,
                        colors = accentButtonColors(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (busy) "Connecting…" else "Verify and connect")
                    }
                }
                1 -> {
                    if (disallowPassword) {
                        Text("Password sign-in is disabled on this server. Use PAT or SSO.", color = G.yellow, fontSize = 12.sp)
                    }
                    OutlinedTextField(
                        username,
                        { username = it },
                        label = { Text("Username") },
                        singleLine = true,
                        shape = Glass.small,
                        colors = glassFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (registerMode) {
                        OutlinedTextField(
                            displayName,
                            { displayName = it },
                            label = { Text("Display name (optional)") },
                            singleLine = true,
                            shape = Glass.small,
                            colors = glassFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        password,
                        { password = it },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = Glass.small,
                        colors = glassFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        enabled = !busy && !disallowPassword && base.isNotBlank() && username.isNotBlank() && password.isNotBlank(),
                        onClick = { onConnectPassword(username.trim(), password, registerMode, displayName.trim()) },
                        shape = Glass.pill,
                        colors = accentButtonColors(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (busy) "Signing in…" else if (registerMode) "Create account & sign in" else "Sign in")
                    }
                    if (!disallowRegistration) {
                        TextButton(onClick = { registerMode = !registerMode }, modifier = Modifier.align(Alignment.End)) {
                            Text(if (registerMode) "Already have an account? Sign in" else "Create a new account", color = G.yellow, fontSize = 12.sp)
                        }
                    }
                }
                else -> {
                    if (idps.isEmpty()) {
                        Text("Tap “Check” above to load configured SSO identity providers.", color = G.fg4, fontSize = 12.sp)
                    } else {
                        idps.forEach { idp ->
                            Button(
                                enabled = !busy && base.isNotBlank(),
                                onClick = {
                                    val pending = PendingOAuthState(
                                        baseUrl = base.trim().trimEnd('/'),
                                        idpName = idp.name,
                                        state = randomUrlSafe(16),
                                        codeVerifier = randomUrlSafe(32)
                                    )
                                    val url = buildOAuthAuthorizationUrl(idp, pending)
                                    if (url != null) {
                                        onStartSso(idp, pending)
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        }
                                    }
                                },
                                shape = Glass.pill,
                                colors = accentButtonColors(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Sign in with ${idp.title.ifBlank { idp.name }}")
                            }
                        }
                    }
                }
            }

            Button(
                enabled = !busy,
                onClick = onLocal,
                shape = Glass.pill,
                colors = glassButtonColors(),
                border = Glass.border,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Continue with local notes") }

            TextButton(onClick = { shareOpen = !shareOpen }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Open a shared memo link", color = G.aqua, fontSize = 12.sp)
            }
            if (shareOpen) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        shareInput,
                        { shareInput = it },
                        label = { Text("Share token or URL") },
                        singleLine = true,
                        shape = Glass.small,
                        colors = glassFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    GlassPillButton(
                        "Open",
                        onClick = { onOpenSharedToken(base.trim().trimEnd('/'), shareInput.trim()) },
                        enabled = base.isNotBlank() && shareInput.isNotBlank(),
                        color = G.aqua
                    )
                }
            }

            Text(
                "Local notes are stored only in this app. When you sign in, notes up to 9 KiB will sync to Memos; larger notes stay on this device.",
                color = G.gray,
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "Default: http://localhost:5230/. On an emulator reaching your computer, use http://10.0.2.2:5230.",
                color = G.gray,
                style = MaterialTheme.typography.bodySmall
            )
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        }
    }
}

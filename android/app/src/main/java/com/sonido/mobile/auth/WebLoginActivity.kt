package com.sonido.mobile.auth

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Message
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.sonido.mobile.SonidoApp
import com.sonido.mobile.data.SonidoRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import uniffi.sonido_core.DiscoveredSpotifyPlaylist

enum class WebLoginProvider(val title: String, val startUrl: String) {
    YOUTUBE_MUSIC(
        "YouTube Music Sign In",
        "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fmusic.youtube.com%2F"
    ),
    SPOTIFY(
        "Spotify Sign In",
        "https://accounts.spotify.com/en/login?continue=https%3A%2F%2Fopen.spotify.com%2F"
    )
}

class WebLoginActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_PROVIDER = "provider"

        private val ACCOUNTS_ERROR_HOOK_SCRIPT = """
            (function () {
              if (window.__sonidoErrHooked) return;
              window.__sonidoErrHooked = true;
              function report(status, url, body) {
                try {
                  if (status >= 400 && window.SonidoBridge && window.SonidoBridge.onHttpErrorBody) {
                    window.SonidoBridge.onHttpErrorBody(status, String(url || ""), String(body || ""));
                  }
                } catch (_) {}
              }
              const origFetch = window.fetch;
              if (typeof origFetch === "function") {
                window.fetch = function (input, init) {
                  const p = origFetch.apply(this, arguments);
                  try {
                    const url = typeof input === "string" ? input : (input && input.url) || "";
                    if (url.includes("accounts.spotify.com")) {
                      p.then((res) => {
                        if (res && res.status >= 400) {
                          res.clone().text().then((body) => report(res.status, url, body)).catch(() => {});
                        }
                      }).catch(() => {});
                    }
                  } catch (_) {}
                  return p;
                };
              }
              const origOpen = XMLHttpRequest.prototype.open;
              XMLHttpRequest.prototype.open = function (method, url) {
                this.__sonidoUrl = url;
                return origOpen.apply(this, arguments);
              };
              const origSend = XMLHttpRequest.prototype.send;
              XMLHttpRequest.prototype.send = function () {
                this.addEventListener("loadend", function () {
                  try {
                    const url = String(this.__sonidoUrl || this.responseURL || "");
                    if (url.includes("accounts.spotify.com") && this.status >= 400) {
                      report(this.status, url, this.responseText || "");
                    }
                  } catch (_) {}
                });
                return origSend.apply(this, arguments);
              };
            })();
        """.trimIndent()

        private val SPOTIFY_INIT_SCRIPT = """
            (function () {
              if (window.__sonidoSpHooked) return;
              window.__sonidoSpHooked = true;
              const store = (window.__sonidoSpAuth = window.__sonidoSpAuth || {
                accessToken: "",
                clientToken: "",
                expiresAtMs: 0,
                displayName: "",
                avatarUrl: "",
                playlists: {},
              });

              function addPlaylist(id, title, coverUrl) {
                if (!id || !/^[A-Za-z0-9]{10,}$/.test(id)) return;
                const prev = store.playlists[id] || {};
                store.playlists[id] = {
                  id: id,
                  title: (title && String(title).trim()) || prev.title || "Spotify Playlist",
                  coverUrl: (coverUrl && String(coverUrl).trim()) || prev.coverUrl || null,
                };
              }

              function walkJson(node, depth) {
                if (!node || depth > 12 || typeof node !== "object") return;
                if (Array.isArray(node)) {
                  for (let i = 0; i < node.length; i++) walkJson(node[i], depth + 1);
                  return;
                }
                try {
                  const uri = node.uri || node._uri;
                  if (typeof uri === "string" && uri.startsWith("spotify:playlist:")) {
                    const pid = uri.slice("spotify:playlist:".length).split(":")[0];
                    const name = node.name || (node.data && node.data.name);
                    let cover = null;
                    const srcs =
                      (node.images && node.images.items && node.images.items[0] && node.images.items[0].sources) ||
                      (node.coverArt && node.coverArt.sources);
                    if (Array.isArray(srcs) && srcs[0] && srcs[0].url) cover = srcs[0].url;
                    if (name) addPlaylist(pid, name, cover);
                  }
                  if (typeof node.displayName === "string" && node.displayName.trim() && (node.username || node.avatar)) {
                    store.displayName = node.displayName.trim();
                    const av = node.avatar && node.avatar.sources && node.avatar.sources[0] && node.avatar.sources[0].url;
                    if (av) store.avatarUrl = av;
                  }
                  for (const k of Object.keys(node)) walkJson(node[k], depth + 1);
                } catch (_) {}
              }

              function scanDom() {
                try {
                  const userBtn = document.querySelector('[data-testid="user-widget-link"]');
                  if (userBtn) {
                    const label = userBtn.getAttribute("aria-label") || userBtn.getAttribute("title");
                    if (label && !store.displayName) store.displayName = label.trim();
                    const avImg = userBtn.querySelector("img");
                    if (avImg && avImg.src && !store.avatarUrl) store.avatarUrl = avImg.src;
                  }
                  const links = document.querySelectorAll('a[href*="/playlist/"]');
                  for (const a of links) {
                    const href = a.getAttribute("href") || "";
                    const m = href.match(/\/playlist\/([A-Za-z0-9]{10,})/);
                    if (m) {
                      const text = (a.textContent || "").trim().split("\n")[0];
                      const row = a.closest('[role="listitem"], [data-encore-id="listRow"], li');
                      const img = row ? row.querySelector("img") : null;
                      addPlaylist(m[1], text, img ? img.src : null);
                    }
                  }
                } catch (_) {}
              }

              function readSessionScript() {
                try {
                  const el = document.getElementById("session");
                  if (!el || !el.textContent) return;
                  const data = JSON.parse(el.textContent);
                  if (data && data.accessToken && data.isAnonymous !== true) {
                    store.accessToken = String(data.accessToken);
                    if (data.accessTokenExpirationTimestampMs) {
                      store.expiresAtMs = Number(data.accessTokenExpirationTimestampMs) || 0;
                    }
                  }
                } catch (_) {}
              }

              function inspectHeader(name, val) {
                if (!name || !val) return;
                const k = String(name).toLowerCase();
                const v = String(val);
                if (k === "authorization" && v.startsWith("Bearer ") && v.length > 24) {
                  store.accessToken = v.slice(7).trim();
                } else if (k === "client-token" && v.length > 10) {
                  store.clientToken = v.trim();
                }
              }

              const origFetch = window.fetch;
              if (typeof origFetch === "function") {
                window.fetch = function (input, init) {
                  try {
                    const hdrs = (init && init.headers) || (input && input.headers);
                    if (hdrs) {
                      if (typeof hdrs.forEach === "function") {
                        hdrs.forEach((v, k) => inspectHeader(k, v));
                      } else if (Array.isArray(hdrs)) {
                        for (const pair of hdrs) {
                          if (pair && pair.length >= 2) inspectHeader(pair[0], pair[1]);
                        }
                      } else {
                        for (const k of Object.keys(hdrs)) inspectHeader(k, hdrs[k]);
                      }
                    }
                  } catch (_) {}
                  const p = origFetch.apply(this, arguments);
                  try {
                    const reqUrl = typeof input === "string" ? input : (input && input.url) || "";
                    if (reqUrl.includes("api-partner.spotify.com") || reqUrl.includes("api.spotify.com")) {
                      p.then((res) => {
                        try {
                          res.clone().json().then((j) => walkJson(j, 0)).catch(() => {});
                        } catch (_) {}
                      }).catch(() => {});
                    }
                  } catch (_) {}
                  return p;
                };
              }

              const origSetHeader = XMLHttpRequest.prototype.setRequestHeader;
              XMLHttpRequest.prototype.setRequestHeader = function (name, value) {
                try { inspectHeader(name, value); } catch (_) {}
                return origSetHeader.apply(this, arguments);
              };

              window.__sonidoReadSpotifyAuth = function () {
                readSessionScript();
                scanDom();
                return {
                  href: String(location.href || ""),
                  accessToken: store.accessToken || "",
                  clientToken: store.clientToken || "",
                  expiresAtMs: store.expiresAtMs || 0,
                  displayName: store.displayName || "",
                  avatarUrl: store.avatarUrl || "",
                  playlists: Object.values(store.playlists || {}),
                };
              };

              readSessionScript();
            })();
        """.trimIndent()

        fun createIntent(context: Context, provider: WebLoginProvider): Intent {
            return Intent(context, WebLoginActivity::class.java).putExtra(EXTRA_PROVIDER, provider.name)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var repo: SonidoRepository
    private lateinit var provider: WebLoginProvider
    private lateinit var webContainer: FrameLayout
    private lateinit var loadingOverlay: LinearLayout
    private lateinit var overlayText: TextView
    private lateinit var webView: WebView
    private var popupWebView: WebView? = null
    private lateinit var statusText: TextView
    private lateinit var progressBar: ProgressBar

    private var pollJob: Job? = null
    private var lastAttemptedTokenOrCookie: String = ""
    private var isVerifying = false
    private var spotifyTokenSeenTicks = 0

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = (application as SonidoApp).repository

        val providerName = intent.getStringExtra(EXTRA_PROVIDER) ?: WebLoginProvider.YOUTUBE_MUSIC.name
        provider = runCatching { WebLoginProvider.valueOf(providerName) }
            .getOrDefault(WebLoginProvider.YOUTUBE_MUSIC)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F7F7F8"))
            fitsSystemWindows = true
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(20, 14, 20, 10)
            setBackgroundColor(Color.WHITE)
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleView = TextView(this).apply {
            text = provider.title
            textSize = 15f
            setTextColor(Color.parseColor("#111318"))
        }
        statusText = TextView(this).apply {
            text = "Sign in below — session syncs automatically"
            textSize = 11.5f
            setTextColor(Color.parseColor("#5C6470"))
        }
        titleCol.addView(titleView)
        titleCol.addView(statusText)

        val pasteBtn = Button(this).apply {
            text = "Paste"
            setOnClickListener { showManualCookieDialog() }
        }
        val syncBtn = Button(this).apply {
            text = "Sync"
            setOnClickListener { tryVerifySession(manualTrigger = true) }
        }
        val closeBtn = Button(this).apply {
            text = "Close"
            setOnClickListener { finish() }
        }

        topBar.addView(titleCol)
        topBar.addView(pasteBtn)
        topBar.addView(syncBtn)
        topBar.addView(closeBtn)

        root.addView(topBar)

        if (provider == WebLoginProvider.SPOTIFY) {
            val spotifyBar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(20, 4, 20, 10)
                setBackgroundColor(Color.WHITE)
            }
            val oauthBtn = Button(this).apply {
                text = "Browser OAuth"
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { showSpotifyOAuthDialog() }
            }
            val importBtn = Button(this).apply {
                text = "Import Playlist Link"
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { showImportSpotifyLinkDialog() }
            }
            spotifyBar.addView(oauthBtn)
            spotifyBar.addView(importBtn)
            root.addView(spotifyBar)
        }

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 8)
            visibility = View.GONE
        }

        webContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        webView = createConfiguredWebView()
        webContainer.addView(
            webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        loadingOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.WHITE)
            setPadding(48, 48, 48, 48)
            visibility = View.GONE
            val spinner = ProgressBar(this@WebLoginActivity).apply {
                isIndeterminate = true
            }
            overlayText = TextView(this@WebLoginActivity).apply {
                text = "Signed in! Syncing your library..."
                textSize = 15f
                gravity = Gravity.CENTER
                setPadding(0, 28, 0, 0)
                setTextColor(Color.parseColor("#111318"))
            }
            addView(spinner)
            addView(overlayText)
        }
        webContainer.addView(
            loadingOverlay,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        root.addView(progressBar)
        root.addView(webContainer)
        setContentView(root)

        if (provider == WebLoginProvider.SPOTIFY) {
            statusText.text = "Initializing Spotify session..."
            scope.launch {
                withContext(Dispatchers.IO) { prewarmSpotifyCookies() }
                webView.loadUrl(provider.startUrl)
                startSessionPolling()
            }
        } else {
            webView.loadUrl(provider.startUrl)
            startSessionPolling()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Suppress("DEPRECATION")
    private fun createConfiguredWebView(): WebView {
        return WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(this, true)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                val defaultUa = userAgentString.orEmpty()
                userAgentString = defaultUa
                    .replace("; wv)", ")")
                    .replace("; wv", "")
                    .replace("Version/4.0 ", "")
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(true)
                loadWithOverviewMode = true
                useWideViewPort = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }

            addJavascriptInterface(object {
                @JavascriptInterface
                fun onHttpErrorBody(status: Int, url: String, body: String) {
                    Log.w("SonidoWebLogin", "API $status on $url => $body")
                    runOnUiThread {
                        val shortBody = body.take(120).replace("\n", " ")
                        statusText.text = "Spotify $status: $shortBody"
                    }
                }
            }, "SonidoBridge")

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                    progressBar.progress = newProgress
                }

                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message?
                ): Boolean {
                    val child = createConfiguredWebView()
                    popupWebView?.let { old ->
                        webContainer.removeView(old)
                        old.destroy()
                    }
                    popupWebView = child
                    webContainer.addView(
                        child,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                    transport.webView = child
                    resultMsg.sendToTarget()
                    return true
                }

                override fun onCloseWindow(window: WebView?) {
                    popupWebView?.let { child ->
                        if (window == child || window == null) {
                            webContainer.removeView(child)
                            child.destroy()
                            popupWebView = null
                        }
                    }
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean = false

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (provider == WebLoginProvider.SPOTIFY) {
                        if (url?.startsWith("https://open.spotify.com") == true) {
                            view?.evaluateJavascript(SPOTIFY_INIT_SCRIPT, null)
                        } else if (url?.startsWith("https://accounts.spotify.com") == true) {
                            view?.evaluateJavascript(ACCOUNTS_ERROR_HOOK_SCRIPT, null)
                        }
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?
                ) {
                    val url = request?.url?.toString().orEmpty()
                    val code = errorResponse?.statusCode ?: return
                    if (code >= 400) {
                        Log.w("SonidoWebLogin", "HTTP $code on $url")
                    }
                    if (url.contains("accounts.spotify.com") && code >= 400) {
                        statusText.text =
                            "Spotify reCAPTCHA/WebView blocked email code ($code). Tap 'Continue with Google' below, or use Browser OAuth / Paste sp_dc."
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        statusText.text = "Load error: ${error?.description}"
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    CookieManager.getInstance().flush()
                    if (provider == WebLoginProvider.SPOTIFY) {
                        if (url?.startsWith("https://open.spotify.com") == true) {
                            view?.evaluateJavascript(SPOTIFY_INIT_SCRIPT, null)
                        } else if (url?.startsWith("https://accounts.spotify.com") == true) {
                            view?.evaluateJavascript(ACCOUNTS_ERROR_HOOK_SCRIPT, null)
                        }
                    }
                    tryVerifySession(manualTrigger = false)
                }
            }
        }
    }

    private fun prewarmSpotifyCookies() {
        runCatching {
            val conn = (java.net.URL("https://open.spotify.com/").openConnection() as java.net.HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", webViewUserAgentForPrewarm())
            }
            conn.inputStream.use { it.readBytes() }
            val cookies = conn.headerFields["Set-Cookie"] ?: conn.headerFields["set-cookie"]
            val cm = CookieManager.getInstance()
            cookies?.forEach { cookie ->
                cm.setCookie("https://open.spotify.com", cookie)
                cm.setCookie("https://accounts.spotify.com", cookie)
            }
            cm.flush()
            conn.disconnect()
        }
    }

    private fun webViewUserAgentForPrewarm(): String =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/104.0.5112.69 Mobile Safari/537.36"

    private fun startSessionPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                delay(1400)
                tryVerifySession(manualTrigger = false)
            }
        }
    }

    private fun parseCookieMap(raw: String): LinkedHashMap<String, String> {
        val map = linkedMapOf<String, String>()
        raw.split(';').forEach { part ->
            val idx = part.indexOf('=')
            if (idx > 0) {
                val key = part.substring(0, idx).trim()
                val valStr = part.substring(idx + 1).trim()
                if (key.isNotEmpty() && valStr.isNotEmpty()) {
                    map[key] = valStr
                }
            }
        }
        return map
    }

    private fun collectYtmCookieHeader(): String {
        val raw = CookieManager.getInstance().getCookie("https://music.youtube.com").orEmpty()
        return parseCookieMap(raw).entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun extractSpDc(): String? {
        val cm = CookieManager.getInstance()
        val combined = listOfNotNull(
            cm.getCookie("https://open.spotify.com"),
            cm.getCookie("https://accounts.spotify.com")
        ).joinToString("; ")
        return parseCookieMap(combined)["sp_dc"]
    }

    private fun tryVerifySession(manualTrigger: Boolean) {
        if (isVerifying) return
        when (provider) {
            WebLoginProvider.YOUTUBE_MUSIC -> tryVerifyYtm(manualTrigger)
            WebLoginProvider.SPOTIFY -> tryVerifySpotify(manualTrigger)
        }
    }

    private fun tryVerifyYtm(manualTrigger: Boolean) {
        val cookieHeader = collectYtmCookieHeader()
        val hasSid = cookieHeader.contains("SID=") || cookieHeader.contains("__Secure-3PSID=")
        val hasSapisid = cookieHeader.contains("SAPISID=") ||
            cookieHeader.contains("__Secure-3PAPISID=") ||
            cookieHeader.contains("__Secure-1PAPISID=")
        if (!hasSid || !hasSapisid) {
            if (manualTrigger) {
                statusText.text = "Not signed in yet — finish signing in below"
            }
            return
        }
        if (!manualTrigger && cookieHeader == lastAttemptedTokenOrCookie) return

        lastAttemptedTokenOrCookie = cookieHeader
        isVerifying = true
        statusText.text = "Verifying YouTube Music session..."

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                repo.connectYtmCookiesSync(cookieHeader)
            }
            isVerifying = false
            result.onSuccess {
                setResult(RESULT_OK)
                finish()
            }.onFailure { err ->
                statusText.text = if (manualTrigger) {
                    err.message ?: "Not signed in yet"
                } else {
                    "Complete sign-in below..."
                }
            }
        }
    }

    private fun tryVerifySpotify(manualTrigger: Boolean) {
        val spDc = extractSpDc()
        if (spDc.isNullOrBlank()) {
            if (manualTrigger) {
                statusText.text = "Not signed in yet — use Continue with Google or Browser OAuth"
            }
            return
        }

        val currentUrl = webView.url.orEmpty()
        if (!currentUrl.startsWith("https://open.spotify.com") && !manualTrigger) {
            statusText.text = "Completing Spotify redirect..."
            return
        }

        webView.evaluateJavascript(
            "(function(){ if(!window.__sonidoReadSpotifyAuth){ return ''; } return JSON.stringify(window.__sonidoReadSpotifyAuth()); })()"
        ) { raw ->
            if (isVerifying) return@evaluateJavascript

            val unescaped = decodeJsJsonString(raw)
            val obj = unescaped?.let { runCatching { JSONObject(it) }.getOrNull() }
            val accessToken = obj?.optString("accessToken", "").orEmpty().trim()

            if (accessToken.isNotEmpty()) {
                // Immediately hide Spotify's "Playback disabled" banner once signed in
                showSyncingOverlay("Signed in to Spotify! Syncing your library...")

                val playlists = mutableListOf<DiscoveredSpotifyPlaylist>()
                val plArr = obj?.optJSONArray("playlists")
                if (plArr != null) {
                    for (i in 0 until plArr.length()) {
                        val item = plArr.optJSONObject(i) ?: continue
                        val pid = item.optString("id", "").trim()
                        val title = item.optString("title", "Spotify Playlist").trim()
                        val cover = item.optString("coverUrl", "").trim().ifEmpty { null }
                        if (pid.isNotEmpty()) {
                            playlists.add(DiscoveredSpotifyPlaylist(id = pid, title = title, coverUrl = cover))
                        }
                    }
                }

                // Wait at most 1 tick for sidebar playlists unless manual sync clicked
                if (!manualTrigger && playlists.isEmpty() && spotifyTokenSeenTicks < 1) {
                    spotifyTokenSeenTicks++
                    statusText.text = "Signed in! Loading your Spotify playlists..."
                    return@evaluateJavascript
                }
                if (!manualTrigger && accessToken == lastAttemptedTokenOrCookie) {
                    return@evaluateJavascript
                }

                lastAttemptedTokenOrCookie = accessToken
                isVerifying = true
                statusText.text = "Connecting Spotify web session..."
                showSyncingOverlay("Connecting Spotify & syncing playlists...")

                val clientToken = obj?.optString("clientToken", "").orEmpty().trim().ifEmpty { null }
                val expMs = obj?.optLong("expiresAtMs", 0L)?.takeIf { it > 0L }?.toULong()
                val displayName = obj?.optString("displayName", "").orEmpty().trim().ifEmpty { null }
                val avatarUrl = obj?.optString("avatarUrl", "").orEmpty().trim().ifEmpty { null }

                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        repo.connectSpotifyWebSessionSync(
                            spDc = spDc,
                            accessToken = accessToken,
                            clientToken = clientToken,
                            expiresAtMs = expMs,
                            displayNameHint = displayName,
                            avatarHint = avatarUrl,
                            discoveredPlaylists = playlists
                        )
                    }
                    isVerifying = false
                    result.onSuccess {
                        setResult(RESULT_OK)
                        finish()
                    }.onFailure { err ->
                        hideSyncingOverlay()
                        statusText.text = err.message ?: "Spotify web session failed"
                    }
                }
            } else if (manualTrigger || currentUrl.startsWith("https://open.spotify.com")) {
                if (!manualTrigger && spDc == lastAttemptedTokenOrCookie) return@evaluateJavascript
                lastAttemptedTokenOrCookie = spDc
                isVerifying = true
                statusText.text = "Connecting Spotify via sp_dc..."
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        repo.connectSpotifyCookieSync("sp_dc=$spDc")
                    }
                    isVerifying = false
                    result.onSuccess {
                        setResult(RESULT_OK)
                        finish()
                    }.onFailure { err ->
                        statusText.text = err.message ?: "Waiting for Spotify web token..."
                    }
                }
            }
        }
    }

    private fun showSyncingOverlay(message: String) {
        overlayText.text = message
        loadingOverlay.visibility = View.VISIBLE
        webView.visibility = View.INVISIBLE
    }

    private fun hideSyncingOverlay() {
        loadingOverlay.visibility = View.GONE
        webView.visibility = View.VISIBLE
    }

    private fun decodeJsJsonString(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return runCatching {
            val trimmed = raw.trim()
            if (trimmed.startsWith("\"")) {
                org.json.JSONTokener(trimmed).nextValue() as? String
            } else {
                trimmed
            }
        }.getOrNull()
    }

    private fun showSpotifyOAuthDialog() {
        val currentClientId = repo.library.value.accounts.spotifyClientId
        val input = EditText(this).apply {
            hint = "Spotify Developer App Client ID"
            setText(currentClientId)
            isSingleLine = true
        }
        AlertDialog.Builder(this)
            .setTitle("Spotify Browser OAuth")
            .setMessage("Opens your browser using PKCE (redirect URI: http://127.0.0.1:43821/callback). No WebView needed.")
            .setView(input)
            .setPositiveButton("Open Browser") { _, _ ->
                val cid = input.text?.toString()?.trim().orEmpty().ifEmpty { null }
                statusText.text = "Waiting for browser OAuth..."
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        repo.connectSpotifyAccountSync(cid)
                    }
                    res.onSuccess {
                        setResult(RESULT_OK)
                        finish()
                    }.onFailure { err ->
                        statusText.text = err.message ?: "Browser OAuth failed"
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showImportSpotifyLinkDialog() {
        val input = EditText(this).apply {
            hint = "https://open.spotify.com/playlist/..."
            isSingleLine = true
        }
        AlertDialog.Builder(this)
            .setTitle("Import Spotify Playlist / Album")
            .setMessage("Paste any public Spotify playlist, album, or track link — works without signing in.")
            .setView(input)
            .setPositiveButton("Import") { _, _ ->
                val url = input.text?.toString()?.trim().orEmpty()
                if (url.isNotEmpty()) {
                    statusText.text = "Importing Spotify link..."
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            repo.importSpotifyLinkSync(url)
                        }
                        res.onSuccess {
                            setResult(RESULT_OK)
                            finish()
                        }.onFailure { err ->
                            statusText.text = err.message ?: "Spotify link import failed"
                        }
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showManualCookieDialog() {
        val input = EditText(this).apply {
            hint = when (provider) {
                WebLoginProvider.YOUTUBE_MUSIC -> "Paste YouTube Music Cookie header or JSON"
                WebLoginProvider.SPOTIFY -> "Paste sp_dc value or Spotify Cookie header"
            }
            minLines = 3
        }
        AlertDialog.Builder(this)
            .setTitle("Paste Cookies (${provider.title})")
            .setView(input)
            .setPositiveButton("Connect") { _, _ ->
                val raw = input.text?.toString()?.trim().orEmpty()
                if (raw.isNotEmpty()) {
                    statusText.text = "Verifying pasted cookies..."
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            when (provider) {
                                WebLoginProvider.YOUTUBE_MUSIC -> repo.connectYtmCookiesSync(raw)
                                WebLoginProvider.SPOTIFY -> repo.connectSpotifyCookieSync(raw)
                            }
                        }
                        res.onSuccess {
                            setResult(RESULT_OK)
                            finish()
                        }.onFailure { err ->
                            statusText.text = err.message ?: "Cookie verification failed"
                        }
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onDestroy() {
        pollJob?.cancel()
        scope.cancel()
        runCatching { popupWebView?.destroy() }
        runCatching { webView.destroy() }
        super.onDestroy()
    }
}

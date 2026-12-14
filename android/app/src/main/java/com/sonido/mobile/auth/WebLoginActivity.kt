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
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.sonido.mobile.ResilientDns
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
import okhttp3.Request
import org.json.JSONObject
import uniffi.sonido_core.DiscoveredSpotifyPlaylist
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.concurrent.Executors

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
    private var dohProxy: LocalDohHttpProxy? = null
    private var dohProxyActive = false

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

        statusText.text = "Checking connection..."
        scope.launch {
            val probeHost = if (provider == WebLoginProvider.SPOTIFY) "accounts.spotify.com" else "accounts.google.com"
            val sysDnsOk = withContext(Dispatchers.IO) {
                runCatching { InetAddress.getAllByName(probeHost).isNotEmpty() }.getOrDefault(false)
            }
            if (!sysDnsOk) {
                statusText.text = "Enabling DoH DNS bridge for sign-in..."
                enableDohProxyIfSupported()
            }
            if (provider == WebLoginProvider.SPOTIFY) {
                statusText.text = "Initializing Spotify session..."
                withContext(Dispatchers.IO) { prewarmSpotifyCookies() }
            } else {
                statusText.text = "Sign in below — session syncs automatically"
            }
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
                        val desc = error?.description?.toString().orEmpty()
                        if ((error?.errorCode == ERROR_HOST_LOOKUP || desc.contains("ERR_NAME_NOT_RESOLVED", ignoreCase = true)) && !dohProxyActive) {
                            statusText.text = "Switching to DoH DNS bridge & retrying..."
                            scope.launch {
                                if (enableDohProxyIfSupported()) {
                                    view?.loadUrl(request.url?.toString() ?: provider.startUrl)
                                } else {
                                    statusText.text = "Load error: $desc"
                                }
                            }
                        } else {
                            statusText.text = "Load error: $desc"
                        }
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
            val req = Request.Builder()
                .url("https://open.spotify.com/")
                .header("User-Agent", webViewUserAgentForPrewarm())
                .build()
            SonidoApp.sharedHttpClient.newCall(req).execute().use { resp ->
                resp.body?.bytes()
                val cookies = resp.headers("Set-Cookie")
                val cm = CookieManager.getInstance()
                cookies.forEach { cookie ->
                    cm.setCookie("https://open.spotify.com", cookie)
                    cm.setCookie("https://accounts.spotify.com", cookie)
                }
                cm.flush()
            }
        }
    }

    private suspend fun enableDohProxyIfSupported(): Boolean {
        if (dohProxyActive) return true
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            Log.w("SonidoWebLogin", "WebView PROXY_OVERRIDE not supported on this device")
            return false
        }
        val port = withContext(Dispatchers.IO) {
            runCatching {
                val proxy = dohProxy ?: LocalDohHttpProxy().also { dohProxy = it }
                proxy.port
            }.onFailure {
                Log.e("SonidoWebLogin", "Failed to start local DoH proxy: ${it.message}", it)
            }.getOrNull()
        } ?: return false

        val applied = kotlinx.coroutines.suspendCancellableCoroutine<Boolean> { cont ->
            val config = ProxyConfig.Builder()
                .addProxyRule("http://127.0.0.1:$port")
                .build()
            ProxyController.getInstance().setProxyOverride(
                config,
                { r -> r.run() },
                { if (cont.isActive) cont.resumeWith(Result.success(true)) }
            )
        }
        dohProxyActive = applied
        Log.i("SonidoWebLogin", "DoH WebView proxy active on 127.0.0.1:$port")
        return applied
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
        if (dohProxyActive && WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            runCatching {
                ProxyController.getInstance().clearProxyOverride({ r -> r.run() }, {})
            }
        }
        runCatching { dohProxy?.close() }
        dohProxy = null
        runCatching { popupWebView?.destroy() }
        runCatching { webView.destroy() }
        super.onDestroy()
    }
}

/**
 * In-process loopback HTTP CONNECT proxy backed by ResilientDns (system DNS + DoH 1.1.1.1 / 8.8.8.8)
 * so Chromium WebView keeps end-to-end TLS & native CookieManager even on emulators with broken DNS.
 */
private class LocalDohHttpProxy : Closeable {
    private val server = ServerSocket(0, 64, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))
    private val workers = Executors.newCachedThreadPool()
    @Volatile private var running = true

    val port: Int get() = server.localPort

    init {
        Thread({
            while (running && !server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                workers.execute { handleClient(client) }
            }
        }, "sonido-doh-proxy").apply {
            isDaemon = true
            start()
        }
    }

    private fun handleClient(client: Socket) {
        var upstream: Socket? = null
        try {
            client.soTimeout = 15_000
            val clientIn = client.getInputStream()
            val clientOut = client.getOutputStream()
            val headerBlock = readHttpHeaderBlock(clientIn) ?: return
            val lines = headerBlock.split("\r\n").filter { it.isNotEmpty() }
            if (lines.isEmpty()) return
            val parts = lines[0].split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val target = parts[1]

            if (method == "CONNECT") {
                val colonIdx = target.lastIndexOf(':')
                val host = if (colonIdx > 0) target.substring(0, colonIdx) else target
                val destPort = if (colonIdx > 0) target.substring(colonIdx + 1).toIntOrNull() ?: 443 else 443
                val addrs = ResilientDns.lookup(host)
                val destSock = Socket().apply {
                    soTimeout = 0
                    connect(InetSocketAddress(addrs.first(), destPort), 8000)
                }
                upstream = destSock
                client.soTimeout = 0
                clientOut.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.US_ASCII))
                clientOut.flush()
                relayBidirectional(client, destSock, clientIn, clientOut, destSock.getInputStream(), destSock.getOutputStream())
            } else {
                val uri = runCatching { URI(target) }.getOrNull()
                val host = uri?.host ?: lines.firstOrNull { it.startsWith("Host:", ignoreCase = true) }
                    ?.substringAfter(":")?.trim()?.substringBefore(":") ?: return
                val destPort = if ((uri?.port ?: -1) > 0) uri!!.port else 80
                val path = (uri?.rawPath?.ifEmpty { "/" } ?: "/") + (uri?.rawQuery?.let { "?$it" } ?: "")
                val addrs = ResilientDns.lookup(host)
                val destSock = Socket().apply {
                    connect(InetSocketAddress(addrs.first(), destPort), 8000)
                }
                upstream = destSock
                client.soTimeout = 0
                val destOut = destSock.getOutputStream()
                val rebuilt = StringBuilder().apply {
                    append("$method $path HTTP/1.1\r\n")
                    lines.drop(1).forEach { hdr ->
                        if (!hdr.startsWith("Proxy-Connection:", ignoreCase = true)) {
                            append(hdr).append("\r\n")
                        }
                    }
                    append("\r\n")
                }.toString()
                destOut.write(rebuilt.toByteArray(Charsets.ISO_8859_1))
                destOut.flush()
                relayBidirectional(client, destSock, clientIn, clientOut, destSock.getInputStream(), destOut)
            }
        } catch (t: Throwable) {
            Log.w("SonidoDohProxy", "Tunnel error: ${t.message}")
            runCatching {
                client.getOutputStream().write("HTTP/1.1 502 Bad Gateway\r\n\r\n".toByteArray(Charsets.US_ASCII))
            }
        } finally {
            runCatching { upstream?.close() }
            runCatching { client.close() }
        }
    }

    private fun readHttpHeaderBlock(input: InputStream): String? {
        val bytes = ArrayList<Byte>(512)
        var state = 0
        while (bytes.size < 32768) {
            val b = input.read()
            if (b == -1) return null
            bytes.add(b.toByte())
            state = when {
                b == '\r'.code && (state == 0 || state == 2) -> state + 1
                b == '\n'.code && (state == 1 || state == 3) -> state + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (state == 4) break
        }
        return String(bytes.toByteArray(), Charsets.ISO_8859_1)
    }

    private fun relayBidirectional(
        sockA: Socket,
        sockB: Socket,
        inA: InputStream,
        outA: OutputStream,
        inB: InputStream,
        outB: OutputStream
    ) {
        val latch = java.util.concurrent.CountDownLatch(1)
        workers.execute {
            try {
                copyStream(inA, outB)
            } finally {
                runCatching { sockB.shutdownOutput() }
                latch.countDown()
            }
        }
        try {
            copyStream(inB, outA)
        } finally {
            runCatching { sockA.shutdownOutput() }
        }
        runCatching { latch.await(2, java.util.concurrent.TimeUnit.SECONDS) }
    }

    private fun copyStream(src: InputStream, dst: OutputStream) {
        val buf = ByteArray(16 * 1024)
        while (running) {
            val n = runCatching { src.read(buf) }.getOrDefault(-1)
            if (n <= 0) break
            dst.write(buf, 0, n)
            dst.flush()
        }
    }

    override fun close() {
        running = false
        runCatching { server.close() }
        runCatching { workers.shutdownNow() }
    }
}

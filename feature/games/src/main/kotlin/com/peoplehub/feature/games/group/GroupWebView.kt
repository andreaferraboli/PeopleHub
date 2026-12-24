package com.peoplehub.feature.games.group

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.Keep
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import com.peoplehub.core.domain.group.GroupSession
import com.peoplehub.core.ui.theme.PeopleHubTheme
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URL
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection

private const val BRIDGE = "PeopleHubGroup"

/** Keep the web origin's own persistent Auth store across WebViews. No native credentials cross the bridge. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun GroupWebView(session: GroupSession, model: GroupViewModel) {
    val backgroundArgb = PeopleHubTheme.colors.bg.toArgb()
    val illustrationStyle = com.peoplehub.core.ui.components.LocalIllustrationStyle.current.id
    key(session.id) {
        val activeStyle = remember { AtomicReference(illustrationStyle) }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    keepScreenOn = true
                    setBackgroundColor(backgroundArgb)
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        // Honor Hosting's immutable /assets/ responses. The pinned HTML stays no-store.
                        cacheMode = WebSettings.LOAD_DEFAULT
                        allowFileAccess = false
                        allowContentAccess = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        javaScriptCanOpenWindowsAutomatically = false
                    }
                    webViewClient = ControllerClient(session.url) { model.webFailed(session) }
                    addJavascriptInterface(ControllerBridge(this, session, model, activeStyle), BRIDGE)
                    loadUrl(session.url)
                }
            },
            update = { view ->
                if (activeStyle.getAndSet(illustrationStyle) != illustrationStyle && view.url == session.url) {
                    view.evaluateJavascript("window.dispatchEvent(new Event('peoplehub:illustration'))", null)
                }
            },
            onRelease = { view ->
                view.keepScreenOn = false
                view.removeJavascriptInterface(BRIDGE)
                view.stopLoading()
                (view.parent as? ViewGroup)?.removeView(view)
                view.destroy()
            },
        )
    }
}

@Keep
private class ControllerBridge(
    private val view: WebView,
    private val session: GroupSession,
    private val model: GroupViewModel,
    private val illustrationStyle: AtomicReference<String>,
) {
    @JavascriptInterface
    fun getIllustrationStyle(): String = illustrationStyle.get()

    @JavascriptInterface
    fun onReady(gameId: String?, uid: String?) {
        if (uid != null) dispatch(gameId) { model.ready(session, uid) }
    }

    @JavascriptInterface
    fun onEnded(gameId: String?) {
        dispatch(gameId) { model.ended(session) }
    }

    @JavascriptInterface
    fun close(gameId: String?) {
        dispatch(gameId) { model.close(session) }
    }

    /** "Play again with this group" from the controller's finale: same checks as close. */
    @JavascriptInterface
    fun rematch(gameId: String?) {
        dispatch(gameId) { model.rematch(session) }
    }

    private fun dispatch(gameId: String?, action: () -> Unit) {
        if (gameId != session.id) return
        view.post {
            if (view.isAttachedToWindow && view.url == session.url) action()
        }
    }
}

/**
 * JavascriptInterface is visible in every frame. Serve the pinned document with an additional
 * response policy before any HTML is parsed. No frames, inline scripts, plugins or foreign code.
 * Firebase's anonymous Auth and Firestore need cross-origin data connections only.
 */
private class ControllerClient(
    private val expected: String,
    private val onError: () -> Unit,
) : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        !request.isForMainFrame || request.url.toString() != expected

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        if (url != expected) {
            view.stopLoading()
            onError()
        }
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val uri = request.url
        val defaultHttps = uri.port == -1 || uri.port == 443
        if (uri.scheme != "https" || uri.host !in allowedHosts || !defaultHttps) return blocked()
        if (!request.isForMainFrame) return null
        if (uri.toString() != expected || request.method != "GET") return blocked()
        val response =
            try {
                document()
            } catch (_: IOException) {
                blocked()
            }
        if (response.statusCode != 200) view.post { if (view.isAttachedToWindow) onError() }
        return response
    }

    private fun document(): WebResourceResponse {
        val connection = URL(expected).openConnection() as HttpsURLConnection
        return try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            val contentType =
                connection.contentType
                    ?.substringBefore(';')
                    ?.trim()
                    ?.lowercase()
            if (connection.responseCode != 200 || contentType != "text/html") return blocked()
            val bytes = connection.inputStream.use { it.readBytes() }
            val headers =
                mapOf(
                    "Content-Security-Policy" to POLICY,
                    "Referrer-Policy" to "no-referrer",
                    "Cache-Control" to "no-store",
                    "X-Content-Type-Options" to "nosniff",
                )
            WebResourceResponse("text/html", "UTF-8", 200, "OK", headers, bytes.inputStream())
        } finally {
            connection.disconnect()
        }
    }

    private fun blocked() = WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(byteArrayOf()))

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame && view.isAttachedToWindow) onError()
    }

    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
        if (request.isForMainFrame && view.isAttachedToWindow) onError()
    }

    private companion object {
        val allowedHosts =
            setOf("peoplehub-af26.web.app", "identitytoolkit.googleapis.com", "securetoken.googleapis.com", "firestore.googleapis.com")
        const val POLICY =
            "default-src 'self'; base-uri 'none'; form-action 'none'; frame-src 'none'; object-src 'none'; " +
                "script-src 'self' 'wasm-unsafe-eval'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; " +
                "connect-src 'self' https://identitytoolkit.googleapis.com https://securetoken.googleapis.com " +
                "https://firestore.googleapis.com"
    }
}

package app.philosophyreader.reader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import app.philosophyreader.BuildConfig
import app.philosophyreader.ui.theme.PhilTheme
import kotlinx.coroutines.flow.Flow

/**
 * WebView that keeps the native selection handles but never shows the stock
 * copy/share toolbar: the reader draws its own selection bar in Compose.
 */
class SelectionWebView(context: Context) : WebView(context) {
    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? =
        super.startActionMode(EmptyMenuCallback(callback), type)

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? =
        super.startActionMode(EmptyMenuCallback(callback))

    private class EmptyMenuCallback(private val inner: ActionMode.Callback?) : ActionMode.Callback2() {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            inner?.onCreateActionMode(mode, menu); menu.clear(); return true
        }
        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
            inner?.onPrepareActionMode(mode, menu); menu.clear(); return true
        }
        override fun onActionItemClicked(mode: ActionMode, item: MenuItem) = false
        override fun onDestroyActionMode(mode: ActionMode) { inner?.onDestroyActionMode(mode) }
    }
}

private const val ASSET_HOST = "appassets.androidplatform.net"
const val READER_URL = "https://$ASSET_HOST/assets/reader/reader.html"

@SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
@Composable
fun ReaderWebView(
    js: Flow<String>,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    onCreated: () -> Unit = {},
) {
    val context = LocalContext.current
    val bg = PhilTheme.colors.bg.toArgb()
    val webView = remember {
        onCreated()
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        val loader = WebViewAssetLoader.Builder()
            .setDomain(ASSET_HOST)
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
        SelectionWebView(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = false
                allowFileAccess = false
                allowContentAccess = false
                textZoom = 100
                builtInZoomControls = false
                setSupportZoom(false)
                mediaPlaybackRequiresUserGesture = true
            }
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                    loader.shouldInterceptRequest(request.url)

                // The reader never navigates; links are handled by the app.
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                WebViewCompat.addWebMessageListener(this, "bridge", setOf("https://$ASSET_HOST")) { _, message, _, _, _ ->
                    message.data?.let(onMessage)
                }
            } else {
                addJavascriptInterface(object {
                    @android.webkit.JavascriptInterface
                    fun postMessage(s: String) { post { onMessage(s) } }
                }, "bridge")
            }
            loadUrl(READER_URL)
        }
    }
    LaunchedEffect(webView, js) {
        js.collect { code -> webView.evaluateJavascript(code, null) }
    }
    DisposableEffect(webView) {
        onDispose { webView.stopLoading(); webView.destroy() }
    }
    AndroidView(factory = { webView }, modifier = modifier, update = { it.setBackgroundColor(bg) })
}

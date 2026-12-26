package eu.kanade.tachiyomi.util.system

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

object WebViewUtil {
	const val MINIMUM_WEBVIEW_VERSION = 118

	fun getInferredUserAgent(context: Context): String {
		return normalizeWebViewUserAgent(WebView(context).getDefaultUserAgentString())
	}

	fun getVersion(context: Context): String {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
			return ""
		}
		val webView = WebView.getCurrentWebViewPackage() ?: return ""
		val label = webView.applicationInfo?.loadLabel(context.packageManager)?.toString().orEmpty()
		return "$label ${webView.versionName}"
	}

	fun supportsWebView(context: Context): Boolean {
		return runCatching { CookieManager.getInstance() }.isSuccess &&
			context.packageManager.hasSystemFeature(PackageManager.FEATURE_WEBVIEW)
	}
}

fun WebView.isOutdated(): Boolean = getWebViewMajorVersion() < WebViewUtil.MINIMUM_WEBVIEW_VERSION

suspend fun WebView.getHtml(): String = suspendCancellableCoroutine { continuation ->
	evaluateJavascript("document.documentElement.outerHTML") { html ->
		continuation.resume(html)
	}
}

@SuppressLint("SetJavaScriptEnabled")
fun WebView.setDefaultSettings() {
	with(settings) {
		javaScriptEnabled = true
		domStorageEnabled = true
		useWideViewPort = true
		loadWithOverviewMode = true
		cacheMode = WebSettings.LOAD_DEFAULT
		setSupportMultipleWindows(true)
		setSupportZoom(true)
		builtInZoomControls = true
		displayZoomControls = false
	}
	CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
}

private val UA_ANDROID_REGEX = Regex("; Android .*?\\)")
private val UA_VERSION_REGEX = Regex("Version/.* Chrome/")
private val CHROME_MAJOR_VERSION_REGEX = Regex(""".*Chrome/(\d+)\..*""")

internal fun normalizeWebViewUserAgent(userAgent: String): String =
	userAgent.replace(UA_ANDROID_REGEX, "; Android 10; K)")
		.replace(UA_VERSION_REGEX, "Chrome/")

private fun WebView.getWebViewMajorVersion(): Int {
	val match = CHROME_MAJOR_VERSION_REGEX.matchEntire(getDefaultUserAgentString())
	return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
}

private fun WebView.getDefaultUserAgentString(): String {
	val original = settings.userAgentString
	settings.userAgentString = null
	val default = settings.userAgentString
	settings.userAgentString = original
	return default
}

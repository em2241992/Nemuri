package org.koitharu.kotatsu.ai.data

import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Executes model weight GET downloads with explicit HuggingFace redirect handling so optional
 * Bearer tokens are sent to huggingface.co / unsigned hf.co endpoints and stripped before
 * pre-signed Xet/S3 CDN redirects.
 */
internal object HuggingFaceDownloadHelper {

	private const val MAX_REDIRECTS = 8
	private const val USER_AGENT = "Nemuri/1.0"

	fun executeGet(
		client: OkHttpClient,
		initialUrl: String,
		hfToken: String,
		onCallCreated: (Call) -> Unit,
	): Response {
		val noRedirectClient = client.newBuilder()
			.followRedirects(false)
			.followSslRedirects(false)
			.build()
		val trimmedToken = hfToken.trim()
		var currentUrl = initialUrl
		var hop = 0
		while (true) {
			val requestBuilder = Request.Builder()
				.url(currentUrl)
				.header("User-Agent", USER_AGENT)
				.get()
			val parsed = requestBuilder.build().url
			if (trimmedToken.isNotEmpty() && shouldAttachBearer(parsed)) {
				requestBuilder.header("Authorization", "Bearer $trimmedToken")
			}
			val call = noRedirectClient.newCall(requestBuilder.build())
			onCallCreated(call)
			val response = call.execute()
			if (response.code in REDIRECT_CODES && hop < MAX_REDIRECTS) {
				val location = response.header("Location")
				val nextUrl = if (!location.isNullOrBlank()) {
					response.request.url.resolve(location)?.toString()
				} else {
					null
				}
				response.close()
				if (nextUrl != null) {
					currentUrl = nextUrl
					hop++
					continue
				}
			}
			return response
		}
	}

	private fun shouldAttachBearer(url: HttpUrl): Boolean {
		val host = url.host.lowercase()
		if (host == "huggingface.co" || host.endsWith(".huggingface.co")) {
			return true
		}
		if (host == "hf.co" || host.endsWith(".hf.co")) {
			val query = url.encodedQuery.orEmpty().lowercase()
			val isPresigned = query.contains("x-amz-signature=") ||
				query.contains("signature=") ||
				query.contains("jwt=") ||
				query.contains("expires=")
			return !isPresigned
		}
		return false
	}

	private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
}

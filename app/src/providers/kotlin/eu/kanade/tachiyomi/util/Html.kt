package eu.kanade.tachiyomi.util

import okhttp3.Response
import org.jsoup.Jsoup

fun Response.asJsoup(html: String? = null) = Jsoup.parse(html ?: body.string(), request.url.toString())

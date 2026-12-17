package io.github.hevebii.offlinelens

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** A newer version of the app, published on GitHub. */
data class AppUpdate(val versionName: String, val buildNumber: Int, val downloadUrl: String)

/**
 * Looks on GitHub for a newer Android version of the app. Each Android release is tagged
 * "android-<build number>" and carries the app as OfflineLens.apk.
 */
object UpdateChecker {
  private const val RELEASES = "https://api.github.com/repos/HevEbii/offline-lens/releases?per_page=20"
  private val TAG = Regex("^android-(\\d+)$")

  suspend fun check(currentBuild: Int): AppUpdate? =
    withContext(Dispatchers.IO) {
      runCatching {
        val conn = URL(RELEASES).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val releases = JSONArray(body)
        var best: AppUpdate? = null
        for (i in 0 until releases.length()) {
          val r = releases.getJSONObject(i)
          if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
          val build = TAG.find(r.optString("tag_name"))?.groupValues?.get(1)?.toIntOrNull() ?: continue
          val assets = r.optJSONArray("assets") ?: continue
          var url: String? = null
          for (j in 0 until assets.length()) {
            val a = assets.getJSONObject(j)
            if (a.optString("name").endsWith(".apk")) url = a.optString("browser_download_url")
          }
          if (url != null && build > currentBuild && build > (best?.buildNumber ?: 0)) {
            best = AppUpdate(r.optString("name").ifBlank { "1.0.$build" }, build, url)
          }
        }
        best
      }.getOrNull()
    }
}

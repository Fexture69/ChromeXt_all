package org.matrix.chromext

import java.io.ByteArrayOutputStream
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup

internal sealed interface RepositorySource {
  val title: String
  val key: String
}

internal enum class CatalogSource(override val title: String) : RepositorySource {
  GREASY("Greasy Fork"), CAT("ScriptCat"), OPEN("OpenUserJS"),
  GITHUB("GitHub"), GITLAB("GitLab"), SLEAZY("Sleazy Fork");

  override val key get() = name

  fun pageUrl(query: String, page: Int = 1, api: Boolean = false): String {
    val q = encode(query)
    return when (this) {
      GREASY, SLEAZY -> {
        val domain = if (this == GREASY) "greasyfork.org" else "sleazyfork.org"
        val root = if (api) "https://api.$domain/zh-CN/scripts.json" else "https://$domain/zh-CN/scripts"
        "$root?filter_locale=0&page=$page" + if (q.isEmpty()) "" else "&q=$q"
      }
      CAT -> "https://scriptcat.org/zh-CN/search?page=$page" +
          if (q.isEmpty()) "&sort=today_download" else "&keyword=$q"
      OPEN -> "https://openuserjs.org/?p=$page" + if (q.isEmpty()) "" else "&q=$q"
      GITHUB -> {
        val terms = encode("$query topic:userscript is:public".trim())
        if (api) "https://api.github.com/search/repositories?q=$terms&per_page=20&page=$page" +
            if (q.isEmpty()) "&sort=stars" else ""
        else "https://github.com/search?type=repositories&q=$terms"
      }
      GITLAB -> if (api) "https://gitlab.com/api/v4/projects?visibility=public&topic=userscript" +
          "&simple=true&per_page=20&page=$page&order_by=star_count" + if (q.isEmpty()) "" else "&search=$q"
        else "https://gitlab.com/explore/projects/topics/userscript?name=$q"
    }
  }
}

internal data class CatalogItem(
  val source: RepositorySource,
  val title: String,
  val detail: String,
  val page: String,
  val download: String? = null,
  val projectId: Long = 0,
  val branch: String = "HEAD"
)

internal fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+","%20")
private fun encodePath(path: String) = path.split('/').joinToString("/") { encode(it) }

internal object ScriptCatalog {
  fun search(source: RepositorySource, query: String, page: Int): List<CatalogItem> =
      when (source) {
        is CatalogSource -> parse(source, read(source.pageUrl(query, page, api = true)))
        is CustomSource -> source.search(query, page, ::read)
      }

  // Parse metadata only. Construct destinations on the known source, never follow a supplied code URL.
  fun parse(source: CatalogSource, text: String): List<CatalogItem> {
    if (source == CatalogSource.CAT || source == CatalogSource.OPEN) return parseLinks(source, text)
    val records = if (source == CatalogSource.GITHUB) JSONObject(text).getJSONArray("items") else JSONArray(text)
    return (0 until minOf(records.length(), 100)).mapNotNull { index ->
      val record = records.optJSONObject(index) ?: return@mapNotNull null
      if (source == CatalogSource.GITHUB || source == CatalogSource.GITLAB) {
        project(source, record)
      } else {
        val description = record.optString("description").takeUnless { it == "null" }.orEmpty().take(240)
        val id = record.optLong("id")
        val name = record.optString("name").trim()
        if (id <= 0 || name.isEmpty() || record.optString("code_url").endsWith(".css", true))
          return@mapNotNull null
        val domain = if (source == CatalogSource.GREASY) "greasyfork.org" else "sleazyfork.org"
        val url = "https://$domain/zh-CN/scripts/$id"
        val author = record.optJSONArray("users")?.optJSONObject(0)?.optString("name").orEmpty()
        CatalogItem(source, name.take(160), listOf(author, description).filter { it.isNotBlank() }.joinToString(" · "),
            url, "https://update.$domain/scripts/$id/script.user.js")
      }
    }.distinctBy { it.page }
  }

  fun project(source: CatalogSource, record: JSONObject): CatalogItem? {
    val description = record.optString("description").takeUnless { it == "null" }.orEmpty().take(240)
    val github = source == CatalogSource.GITHUB
    val name = record.optString(if (github) "full_name" else "path_with_namespace")
    if (!validPath(name) || !name.contains('/')) return null
    val host = if (github) "github.com" else "gitlab.com"
    val stars = record.optLong(if (github) "stargazers_count" else "star_count")
    return CatalogItem(source, name, "★ $stars  $description", "https://$host/${encodePath(name)}",
        projectId = record.optLong("id"),
        branch = record.optString("default_branch").takeIf { validPath(it) && it != "null" } ?: "HEAD")
  }

  private fun parseLinks(source: CatalogSource, html: String): List<CatalogItem> {
    val cat = source == CatalogSource.CAT
    val doc = Jsoup.parse(html, source.pageUrl(""))
    val catPath = Regex("""/(?:[\w-]+/)?script-show-page/(\d+)""")
    val links = doc.select(if (cat) "a[href*=/script-show-page/]" else "a[href*=/scripts/]")
    val items = linkedMapOf<String, CatalogItem>()
    for (link in links) {
      val title = link.text().trim().take(160)
      if (title.isEmpty()) continue
      val uri = runCatching { URI(link.absUrl("href")) }.getOrNull() ?: continue
      val path = uri.path?.trimEnd('/') ?: continue
      val item = if (cat) {
        if (uri.host != "scriptcat.org" || link.closest("aside") != null) continue
        if (link.parents().any { it.children().any { child ->
              child.ownText() == "最新脚本" && child.tagName() != "a"
            } && it.select("a[href*=/script-show-page/]").size <= 10 }) continue
        val id = catPath.matchEntire(path)?.groupValues?.get(1) ?: continue
        val page = "https://scriptcat.org/zh-CN/script-show-page/$id"
        CatalogItem(source, title, "Script #$id", page, page)
      } else {
        if (uri.host != "openuserjs.org" || !path.startsWith("/scripts/")) continue
        val slug = path.removePrefix("/scripts/")
        if (!validPath(slug) || slug.count { it == '/' } != 1) continue
        val encoded = encodePath(slug)
        CatalogItem(source, title, slug.substringBefore('/'), "https://openuserjs.org/scripts/$encoded",
            "https://openuserjs.org/install/$encoded.user.js")
      }
      items.putIfAbsent(item.page, item)
      if (items.size >= (if (cat) 20 else 100)) break
    }
    if (items.isEmpty()) {
      require(doc.title().contains(if (cat) "ScriptCat" else "OpenUserJS", true)) { "Site challenge or unexpected page" }
    }
    return items.values.toList()
  }

  private fun validPath(path: String) = path.split('/').none {
    it.isBlank() || it == "." || it == ".." || '\\' in it
  }

  // Inspect public repositories only on demand. Only list installable userscripts.
  fun files(repo: CatalogItem, fetch: (String) -> String = ::read): List<CatalogItem> {
    val github = repo.source == CatalogSource.GITHUB
    val items = mutableListOf<CatalogItem>()
    val project = encodePath(repo.title)
    val ref = encodePath(repo.branch)
    for (page in 1..5) {
      val tree = if (github) {
        val response = fetch("https://api.github.com/repos/$project/git/trees/${encode(repo.branch)}?recursive=1")
        JSONObject(response).getJSONArray("tree")
      } else {
        require(repo.source == CatalogSource.GITLAB && repo.projectId > 0)
        JSONArray(fetch("https://gitlab.com/api/v4/projects/${repo.projectId}/repository/tree?recursive=true&per_page=100&page=$page"))
      }
      for (index in 0 until tree.length()) {
        val file = tree.optJSONObject(index) ?: continue
        val path = file.optString("path")
        if (file.optString("type") != "blob" || !path.endsWith(".user.js",true) || !validPath(path)) continue
        val encoded = encodePath(path)
        val link = if (github) "${repo.page}/blob/$ref/$encoded" else "${repo.page}/-/blob/$ref/$encoded"
        items.add(CatalogItem(repo.source, path, repo.title, link, link))
      }
      if (github || tree.length() < 100) break
    }
    return items
  }

  private fun read(url: String): String {
    val conn = URL(url).openConnection() as HttpURLConnection
    try {
      conn.connectTimeout = 8000
      conn.readTimeout = 12000
      conn.instanceFollowRedirects = false
      conn.setRequestProperty("User-Agent", "ScriptHub/4.2 (Android; +https://github.com/YJ-Lazy/ChromeXt_all)")
      val status = conn.responseCode
      if (status == 429 || status == 403) error("Rate limited or challenge required")
      check(status in 200..299) { "HTTP $status" }
      return conn.inputStream.use { input ->
        val buffer = ByteArray(8192)
        val output = ByteArrayOutputStream()
        while (true) {
          if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
          val count = input.read(buffer)
          if (count < 0) break
          check(output.size() + count <= 4 * 1024 * 1024) { "Response too large" }
          output.write(buffer, 0, count)
        }
        output.toString("UTF-8")
      }
    } finally {
      conn.disconnect()
    }
  }
}

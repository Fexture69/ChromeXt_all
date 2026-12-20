package org.matrix.chromext

import java.net.URI
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup

internal data class CustomSource(
  override val title: String,
  val address: String,
  val combined: Boolean = false,
  override val key: String = UUID.randomUUID().toString()
) : RepositorySource {
  val paged get() = "{page}" in address

  init {
    require(title.isNotBlank() && title.length <= 32) { "Enter a source name of 1 to 32 characters" }
    require(address.length in 1..2048 && '#' !in address) { "Enter a full address without # or a fragment" }
    val sample = https(url("test", 1))
    require(sample != null && sample.rawAuthority == https(url("other", 2))?.rawAuthority) {
      "Use an HTTPS address; placeholders belong in the path or query"
    }
  }

  fun url(query: String, page: Int = 1) =
      address.replace("{q}", encode(query)).replace("{page}", page.toString())

  fun search(query: String, page: Int, fetch: (String) -> String): List<CatalogItem> {
    if (page > 1 && !paged) return emptyList()
    val base = checkNotNull(https(url(query, page))) { "Invalid source address" }
    val path = base.path.trim('/').removeSuffix(".git")
    val host = base.host.lowercase()
    val entries = when {
      path.endsWith(".user.js", true) -> listOf(CatalogItem(this, path.substringAfterLast('/'),
          title, base.toASCIIString(), base.toASCIIString()))
      host == "github.com" && path.count { it == '/' } == 1 ->
          project(CatalogSource.GITHUB, path, fetch)
      host == "gitlab.com" && '/' in path && "/-/" !in path ->
          project(CatalogSource.GITLAB, path, fetch)
      else -> {
        val endpoint = when {
          host == "github.com" && base.rawPath.split('/').getOrNull(3) == "blob" ->
              URI("https://raw.githubusercontent.com" + base.rawPath.replaceFirst("/blob/", "/"))
          host == "gitlab.com" && "/-/blob/" in base.rawPath ->
              URI("https://gitlab.com" + base.rawPath.replaceFirst("/-/blob/", "/-/raw/"))
          else -> base
        }
        parse(endpoint, fetch(endpoint.toASCIIString()).trimStart('\uFEFF',' ','\n','\r','\t'))
      }
    }
    if (query.isEmpty() || "{q}" in address) return entries
    return entries.filter { it.title.contains(query, true) || it.detail.contains(query, true) }
  }

  private fun project(source: CatalogSource, path: String, fetch: (String) -> String): List<CatalogItem> {
    val github = source == CatalogSource.GITHUB
    val response = if (github) fetch("https://api.github.com/repos/" + path.split('/').joinToString("/") { encode(it) })
        else fetch("https://gitlab.com/api/v4/projects/" + encode(path))
    val project = ScriptCatalog.project(source, JSONObject(response)) ?: error("Cannot read project data")
    return ScriptCatalog.files(project, fetch).map { it.copy(source = this) }
  }

  private fun parse(base: URI, text: String): List<CatalogItem> {
    val items = linkedMapOf<String, CatalogItem>()
    fun resolve(raw: String): String? {
      if (raw.isBlank()) return null
      val target = runCatching { base.resolve(raw.trim().replace(" ", "%20")).toASCIIString() }.getOrNull()
      return target?.takeIf { https(it) != null }
    }
    fun add(name: String, detail: String, raw: String, page: String = "") {
      val link = resolve(raw) ?: return
      val label = name.ifBlank { URI(link).path.substringAfterLast('/').ifBlank { title } }
      items.putIfAbsent(link, CatalogItem(this, label.take(160), detail.take(240), resolve(page) ?: link, link))
    }
    if (text.startsWith("<")) {
      for (anchor in Jsoup.parse(text, base.toASCIIString()).select("a[href]")) {
        val link = resolve(anchor.attr("href")) ?: continue
        if (URI(link).path.endsWith(".user.js", true)) add(anchor.text(), "", link)
      }
      check(items.isNotEmpty() || "{q}" in address) { "No .user.js links on the page" }
    } else {
      val rows = when (text.firstOrNull()) {
        '[' -> JSONArray(text)
        '{' -> {
          val root = JSONObject(text)
          listOf("scripts", "items", "results", "data").firstNotNullOfOrNull { root.optJSONArray(it) }
              ?: error("JSON has no script list")
        }
        else -> error("Provide a public repository, JSON list or script page")
      }
      for (index in 0 until rows.length()) {
        when (val row = rows.opt(index)) {
          is String -> add("", "", row)
          is JSONObject -> {
            fun field(vararg keys: String) = keys.firstNotNullOfOrNull {
              (row.opt(it) as? String)?.trim()?.takeIf { value -> value.isNotEmpty() }
            }.orEmpty()
            val download = field("downloadURL", "downloadUrl", "download_url", "code_url", "download", "url")
            add(field("name", "title"), field("description", "detail"), download, field("page", "homepage", "url"))
          }
        }
      }
      check(rows.length() == 0 || items.isNotEmpty()) { "The list has no usable HTTPS script address" }
    }
    return items.values.toList()
  }

  companion object {
    private fun https(value: String): URI? = runCatching { URI(value) }.getOrNull()?.takeIf {
      it.scheme.equals("https", true) && !it.host.isNullOrBlank() && it.rawUserInfo == null &&
          (it.port == -1 || it.port in 1..65535)
    }

    fun serialize(sources: List<CustomSource>): String = JSONArray().apply {
      sources.forEach { put(JSONObject().put("key", it.key).put("title", it.title)
          .put("address", it.address).put("combined", it.combined)) }
    }.toString()

    fun restore(json: String): List<CustomSource> {
      val rows = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
      return (0 until rows.length()).mapNotNull { index ->
        runCatching {
          val row = rows.getJSONObject(index)
          CustomSource(row.getString("title"), row.getString("address"), row.optBoolean("combined"), row.getString("key"))
        }.getOrNull()
      }.distinctBy { it.key }
    }
  }
}

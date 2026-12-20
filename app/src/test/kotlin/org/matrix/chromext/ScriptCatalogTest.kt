package org.matrix.chromext

import java.net.URI
import org.junit.Assert.*
import org.junit.Test

class ScriptCatalogTest {
  @Test fun keywordsAreEncodedAndCannotChangePageOrHost() {
    for (source in CatalogSource.entries) {
      val uri = URI(source.pageUrl("中文 &page=9#foo", 2, api = true))
      assertEquals("https", uri.scheme)
      assertNull(uri.fragment)
      assertTrue(uri.rawQuery.contains("%E4%B8%AD%E6%96%87%20%26page%3D9%23foo"))
      assertTrue(uri.rawQuery.split('&').contains(if (source == CatalogSource.OPEN) "p=2" else "page=2"))
    }
  }

  @Test fun forkResultsDeduplicateAndIgnoreExternalDownloadUrls() {
    val payload = """[{"name":"Test","id":7,"code_url":"https://unknown.example/x.user.js"},
                    {"id":7,"name":"Duplicate"},{"id":-1,"name":"Invalid"}]"""
    val result = ScriptCatalog.parse(CatalogSource.GREASY, payload).single()
    assertEquals("Test", result.title)
    assertEquals("https://update.greasyfork.org/scripts/7/script.user.js", result.download)
    val other = ScriptCatalog.parse(CatalogSource.SLEAZY, payload).single()
    assertEquals("https://sleazyfork.org/zh-CN/scripts/7", other.page)
  }

  @Test fun scriptCatOnlyReturnsDetailsFromTheExpectedSite() {
    val html = """<a href="/zh-CN/script-show-page/82"><b>Test</b></a>
        <a href="/zh-CN/script-show-page/82/version">Version</a>
        <a href="https://other.example/script-show-page/1">Other site</a>
        <aside><a href="/zh-CN/script-show-page/34">Recommended</a></aside>"""
    val item = ScriptCatalog.parse(CatalogSource.CAT, html).single()
    assertEquals("Test", item.title)
    assertEquals("https://scriptcat.org/zh-CN/script-show-page/82", item.download)
  }

  @Test fun openUserJsPreservesEncodedNames() {
    val item = ScriptCatalog.parse(CatalogSource.OPEN,
        """<a href="/scripts/author/A%20B">A B</a><a href="/scripts/author/A/source">Source</a>""").single()
    assertEquals("https://openuserjs.org/install/author/A%20B.user.js", item.download)
  }

  @Test fun repositoryEntriesAreNotDirectDownloads() {
    val github = ScriptCatalog.parse(CatalogSource.GITHUB,
        """{"items":[{"full_name":"owner/repo","default_branch":"trunk"},{"full_name":"a/../b"}]}""").single()
    assertEquals("https://github.com/owner/repo", github.page)
    assertEquals("trunk", github.branch)
    assertNull(github.download)
    val gitlab = ScriptCatalog.parse(CatalogSource.GITLAB,
        """[{"path_with_namespace":"org/group/repo","id":89}]""").single()
    assertEquals(89L, gitlab.projectId)
    assertNull(gitlab.download)
  }
}

class CustomSourceTest {
  @Test fun savedSettingsKeepTheirIdentityAndOptIn() {
    val source = CustomSource("Example", "https://scripts.example/catalog.json")
    assertFalse(source.combined)
    val updated = source.copy(title = "Renamed", combined = true)
    assertEquals(source.key, updated.key)
    val saved = CustomSource.serialize(listOf(updated))
    assertEquals(listOf(updated), CustomSource.restore(saved))
    assertTrue(CustomSource.restore("not json").isEmpty())
    assertTrue(CustomSource.restore(CustomSource.serialize(emptyList())).isEmpty())
  }

  @Test fun templateKeepsTheHostFixedAndEncodesQueries() {
    val source = CustomSource("Test", "https://api.example/find?q={q}&p={page}")
    assertTrue(source.paged)
    val item = source.search("中 &p=8", 3) {
      assertEquals("https://api.example/find?q=%E4%B8%AD%20%26p%3D8&p=3", it)
      """{"items":[{"title":"Result","downloadURL":"/s.user.js","url":"/info"}]}"""
    }.single()
    assertEquals("https://api.example/s.user.js", item.download)
    assertEquals("https://api.example/info", item.page)
  }

  @Test fun invalidAddressesAreRejected() {
    listOf("http://example.com", "file:///tmp/test", "https://a:b@example.com/",
        "https://{q}.example.com/", "https://example.org/{unknown}", "https://example.org/#q={q}").forEach {
      assertThrows(IllegalArgumentException::class.java) { CustomSource("Test", it) }
    }
  }

  @Test fun staticSourcesFilterLocallyAndSkipLaterPages() {
    val source = CustomSource("Local filter", "https://scripts.example/lists/main.json")
    val item = source.search("reader", 1) {
      assertEquals(source.address, it)
      """{"scripts":[{"name":"Test","description":"Reader","url":"A B.user.js"},
          "other.user.js","javascript:alert(1)","http://example.org/b.user.js"]}"""
    }.single()
    assertEquals("https://scripts.example/lists/A%20B.user.js", item.download)
    assertTrue(source.search("", 2) { error("unexpected request") }.isEmpty())
  }

  @Test fun htmlOnlyListsDistinctHttpsScriptLinks() {
    val source = CustomSource("Page", "https://scripts.example/list/")
    val item = source.search("", 1) {
      """<a href="a.user.js">Test</a><a href="a.user.js">Duplicate</a>
        <a href="b.js">b</a><a href="http://unsafe.example/a.user.js">c</a>"""
    }.single()
    assertEquals("https://scripts.example/list/a.user.js", item.download)
    val direct = source.copy(address = item.download!!)
    assertEquals(item.download, direct.search("", 1) { error("unexpected request") }.single().download)
  }

  @Test fun repositoriesUseTheDefaultBranchAndOnlyReturnUserscripts() {
    val gh = CustomSource("GitHub repo", "https://github.com/owner/repo.git")
    val file = gh.search("", 1) {
      when (it) {
        "https://api.github.com/repos/owner/repo" -> """{"full_name":"owner/repo","default_branch":"dev"}"""
        "https://api.github.com/repos/owner/repo/git/trees/dev?recursive=1" ->
            """{"tree":[{"type":"blob","path":"src/a.user.js"},{"type":"blob","path":"README.md"}]}"""
        else -> error(it)
      }
    }.single()
    assertEquals(gh, file.source)
    assertEquals("https://github.com/owner/repo/blob/dev/src/a.user.js", file.download)
    val gl = CustomSource("GitLab repo", "https://gitlab.com/team/group/repo")
    val second = gl.search("", 1) {
      when (it) {
        "https://gitlab.com/api/v4/projects/team%2Fgroup%2Frepo" ->
            """{"id":2,"path_with_namespace":"team/group/repo","default_branch":"master"}"""
        "https://gitlab.com/api/v4/projects/2/repository/tree?recursive=true&per_page=100&page=1" ->
            """[{"type":"blob","path":"b.user.js"}]"""
        else -> error(it)
      }
    }.single()
    assertEquals("https://gitlab.com/team/group/repo/-/blob/master/b.user.js", second.download)
  }
}

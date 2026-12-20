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
    val payload = """[{"name":"测试","id":7,"code_url":"https://unknown.example/x.user.js"},
                    {"id":7,"name":"重复"},{"id":-1,"name":"无效"}]"""
    val result = ScriptCatalog.parse(CatalogSource.GREASY, payload).single()
    assertEquals("测试", result.title)
    assertEquals("https://update.greasyfork.org/scripts/7/script.user.js", result.download)
    val other = ScriptCatalog.parse(CatalogSource.SLEAZY, payload).single()
    assertEquals("https://sleazyfork.org/zh-CN/scripts/7", other.page)
  }

  @Test fun scriptCatOnlyReturnsDetailsFromTheExpectedSite() {
    val html = """<a href="/zh-CN/script-show-page/82"><b>测试</b></a>
        <a href="/zh-CN/script-show-page/82/version">版本</a>
        <a href="https://other.example/script-show-page/1">其他网站</a>
        <aside><a href="/zh-CN/script-show-page/34">推荐</a></aside>"""
    val item = ScriptCatalog.parse(CatalogSource.CAT, html).single()
    assertEquals("测试", item.title)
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

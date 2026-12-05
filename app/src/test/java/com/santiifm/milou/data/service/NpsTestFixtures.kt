package com.santiifm.milou.data.service

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/** NoPayStation list rows for the PS Vita scraper's tests: its column layout, with fake zRIFs. */
internal object NpsTestList {
    val HEADER = listOf(
        "Title ID", "Region", "Name", "PKG direct link", "zRIF", "Content ID", "Last Modification Date",
        "Original Name", "File Size", "SHA256", "Required FW", "App Version",
    )

    /** Not a licence: base64 of "fake zrif N". */
    fun zrif(n: Int): String = Base64.getEncoder().encodeToString("fake zrif $n".toByteArray())

    fun row(
        titleId: String, region: String, name: String, zrif: String,
        link: String = "http://zeus.dl.playstation.net/cdn/fake/$titleId.pkg",
        contentId: String = "UP9000-${titleId}_00-FAKEFAKEFAKEFAKE", size: String = "1000", sha: String = "",
    ) = listOf(titleId, region, name, link, zrif, contentId, "2016-01-01 00:00:00", "", size, sha, "3.600", "01.00")

    fun tsv(vararg rows: List<String>, columns: List<String> = HEADER): String =
        (listOf(columns) + rows).joinToString("\r\n", postfix = "\r\n") { it.joinToString("\t") }
}

/** Pages on a local port: each path answers with its status, content type and body. */
internal class TestPages : AutoCloseable {
    private class Page(val status: Int, val type: String, val body: ByteArray)

    private val pages = ConcurrentHashMap<String, Page>()
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/") { exchange ->
            val page = pages[exchange.requestURI.path] ?: Page(404, "text/plain", "no such page".toByteArray())
            exchange.responseHeaders.add("Content-Type", page.type)
            exchange.sendResponseHeaders(page.status, if (page.body.isEmpty()) -1 else page.body.size.toLong())
            exchange.responseBody.use { it.write(page.body) }
        }
        start()
    }

    fun serve(path: String, body: String, status: Int = 200, type: String = "text/tab-separated-values; charset=utf-8") {
        pages[path] = Page(status, type, body.toByteArray())
    }

    fun url(path: String) = "http://127.0.0.1:${server.address.port}$path"

    override fun close() = server.stop(0)
}

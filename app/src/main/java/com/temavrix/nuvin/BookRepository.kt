package com.temavrix.nuvin

import android.net.Uri
import android.util.Xml
import io.github.jan.supabase.postgrest.from
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.request.get
import io.ktor.client.call.body
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.StringReader
import java.util.zip.ZipInputStream

object BookRepository {

    private const val BUCKET = "ebooks"

    suspend fun getBooks(): List<Book> {
        return SupabaseClient.client
            .from("books")
            .select()
            .decodeList<Book>()
    }

    suspend fun getBookCover(filePath: String): ByteArray? =
        withContext(Dispatchers.IO) {

            val client = HttpClient(Android) {
                expectSuccess = true
            }

            try {
                val encodedPath = Uri.encode(filePath, "/")
                val url = "${SupabaseClient.PROJECT_URL}/storage/v1/object/public/$BUCKET/$encodedPath"
                val epubBytes: ByteArray = client.get(url).body()
                extractCover(epubBytes)
            } catch (e: Exception) {
                e.printStackTrace()
                null
            } finally {
                client.close()
            }
        }

    fun extractCover(epub: ByteArray): ByteArray? {

        val container = readZipEntry(
            epub,
            "META-INF/container.xml"
        ) ?: return null

        val opfPath = findOpfPath(container) ?: return null
        val opf = readZipEntry(epub, opfPath) ?: return null
        val coverId = findCoverId(opf)
        val coverHref = findCoverHref(opf, coverId) ?: return null
        val directory = opfPath.substringBeforeLast('/', "")

        val coverPath = if (directory.isEmpty()) {
            coverHref
        } else {
            "$directory/$coverHref"
        }

        return readZipEntry(epub, coverPath)
    }

    private fun readZipEntry(
        epub: ByteArray,
        path: String
    ): ByteArray? {

        val zip = ZipInputStream(ByteArrayInputStream(epub))

        zip.use {
            while (true) {
                val entry = it.nextEntry ?: break

                if (entry.name == path) {
                    return it.readBytes()
                }
            }
        }

        return null
    }

    private fun findOpfPath(xml: ByteArray): String? {

        val parser = Xml.newPullParser()
        parser.setInput(
            StringReader(String(xml, Charsets.UTF_8))
        )

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG &&
                parser.name == "rootfile"
            ) {
                return parser.getAttributeValue(
                    null,
                    "full-path"
                )
            }
        }

        return null
    }

    private fun findCoverId(xml: ByteArray): String? {

        val parser = Xml.newPullParser()
        parser.setInput(
            StringReader(String(xml, Charsets.UTF_8))
        )

        while (parser.next() != XmlPullParser.END_DOCUMENT) {

            if (parser.eventType == XmlPullParser.START_TAG &&
                parser.name == "meta"
            ) {
                val name = parser.getAttributeValue(null, "name")

                if (name == "cover") {
                    return parser.getAttributeValue(null, "content")
                }
            }
        }

        return null
    }

    private fun findCoverHref(
        xml: ByteArray,
        coverId: String?
    ): String? {

        val parser = Xml.newPullParser()
        parser.setInput(
            StringReader(String(xml, Charsets.UTF_8))
        )

        while (parser.next() != XmlPullParser.END_DOCUMENT) {

            if (parser.eventType == XmlPullParser.START_TAG &&
                parser.name == "item"
            ) {

                val id = parser.getAttributeValue(null, "id")
                val href = parser.getAttributeValue(null, "href")
                val properties =
                    parser.getAttributeValue(null, "properties")

                val isEpub2Cover = coverId != null && id == coverId
                val isEpub3Cover =
                    properties?.split(" ")?.contains("cover-image") == true

                if ((isEpub2Cover || isEpub3Cover) && href != null) {
                    return Uri.decode(href.substringBefore("#").substringBefore("?"))
                }
            }
        }

        return null
    }
}
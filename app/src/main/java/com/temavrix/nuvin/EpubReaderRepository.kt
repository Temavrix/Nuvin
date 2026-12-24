
package com.temavrix.nuvin

import android.content.Context
import android.net.Uri
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

data class EpubChapter(
    val title: String,
    val file: File
)

data class EpubDocument(
    val chapters: List<EpubChapter>
)

object EpubReaderRepository {

    private const val BUCKET = "ebooks"

    suspend fun loadBook(
        context: Context,
        book: Book
    ): EpubDocument = withContext(Dispatchers.IO) {

        val root = File(context.cacheDir, "epub_${book.id}")
        if (!root.exists()) root.mkdirs()

        val opfFile = File(root, "package.opf")

        // Reuse the extracted EPUB when it is already cached.
        var packageFile: File? = findOpfFile(root)

        if (packageFile == null) {
            root.deleteRecursively()
            root.mkdirs()

            val encodedPath = book.filePath
                .split("/")
                .joinToString("/") { Uri.encode(it) }

            val url = URL(
                "${SupabaseClient.PROJECT_URL}/storage/v1/object/public/$BUCKET/$encodedPath"
            )

            val saved = OfflineStore(context).epub(book.id)
            val source = if (saved.exists()) saved.toURI().toURL() else url
            val connection = source.openConnection()
            connection.connectTimeout = 15000
            connection.readTimeout = 30000

            try {
                connection.inputStream.use { input ->
                    ZipInputStream(input).use { zip ->
                        while (true) {
                            val entry = zip.nextEntry ?: break

                            val outputFile = File(root, entry.name)
                            val canonicalRoot = root.canonicalPath + File.separator
                            val canonicalOutput = outputFile.canonicalPath

                            // Prevent ZIP path traversal.
                            require(
                                canonicalOutput.startsWith(canonicalRoot) || canonicalOutput == root.canonicalPath
                            ) {
                                "Invalid EPUB archive entry"
                            }

                            if (entry.isDirectory) {
                                outputFile.mkdirs()
                            } else {
                                outputFile.parentFile?.mkdirs()
                                outputFile.outputStream().use { output ->
                                    zip.copyTo(output)
                                }
                            }

                            zip.closeEntry()
                        }
                    }
                }
            } finally {
                (connection as? HttpURLConnection)?.disconnect()
            }

            packageFile = findOpfFile(root)
        }

        val opf = packageFile ?: throw IllegalStateException("EPUB package file was not found.")

        val chapters = parseSpine(root, opf)

        if (chapters.isEmpty()) {
            throw IllegalStateException("No readable chapters found in this EPUB.")
        }

        EpubDocument(chapters)
    }

    private fun findOpfFile(root: File): File? {
        val container = File(root, "META-INF/container.xml")
        if (!container.exists()) return null

        val parser = Xml.newPullParser()
        container.inputStream().use {
            parser.setInput(it, null)

            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (
                    parser.eventType == XmlPullParser.START_TAG &&
                    parser.name == "rootfile"
                ) {
                    val path = parser.getAttributeValue(null, "full-path")
                    if (path != null) {
                        return File(root, Uri.decode(path))
                    }
                }
            }
        }

        return null
    }

    private data class ManifestItem(
        val id: String,
        val href: String
    )

    private fun parseSpine(
        root: File,
        opf: File
    ): List<EpubChapter> {

        val manifest = mutableMapOf<String, ManifestItem>()
        val spineIds = mutableListOf<String>()

        val parser = Xml.newPullParser()

        opf.inputStream().use {
            parser.setInput(it, null)

            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG) continue

                when (parser.name) {
                    "item" -> {
                        val id = parser.getAttributeValue(null, "id")
                        val href = parser.getAttributeValue(null, "href")

                        if (id != null && href != null) {
                            manifest[id] = ManifestItem(id, href)
                        }
                    }

                    "itemref" -> {
                        val id = parser.getAttributeValue(null, "idref")
                        if (id != null) spineIds.add(id)
                    }
                }
            }
        }

        val result = mutableListOf<EpubChapter>()

        spineIds.forEachIndexed { index, id ->
            val item = manifest[id] ?: return@forEachIndexed

            val href = Uri.decode(
                item.href.substringBefore("#").substringBefore("?")
            )

            val chapterFile = File(opf.parentFile, href).canonicalFile

            if (
                !chapterFile.path.startsWith(root.canonicalPath + File.separator) ||
                !chapterFile.isFile
            ) {
                return@forEachIndexed
            }

            val html = chapterFile.readText(Charsets.UTF_8)
            val title = extractTitle(html)
                ?: "Chapter ${index + 1}"

            result.add(EpubChapter(title, chapterFile))
        }

        return result
    }

    private fun extractTitle(html: String): String? {
        val titleRegex = Regex(
            "<title[^>]*>(.*?)</title>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )

        val headingRegex = Regex(
            "<h1[^>]*>(.*?)</h1>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )

        val match = titleRegex.find(html) ?: headingRegex.find(html)
        ?: return null

        return match.groupValues[1]
            .replace(Regex("<[^>]*>"), "")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .trim()
            .takeIf { it.isNotBlank() }
    }
}

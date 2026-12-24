package com.temavrix.nuvin

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URL

class OfflineStore(context: Context) {
    private val dir = File(context.filesDir, "offline").apply { mkdirs() }

    fun epub(id: String) = File(dir, "$id.epub")
    private fun info(id: String) = File(dir, "$id.json")
    private fun coverFile(id: String) = File(dir, "$id.cover")

    fun cover(id: String): ByteArray? = coverFile(id).takeIf { it.exists() }?.readBytes()

    fun books(): List<Book> = dir.listFiles().orEmpty()
        .filter { it.extension == "json" }
        .map { Json.decodeFromString<Book>(it.readText()) }
        .sortedBy { it.title }

    suspend fun download(book: Book) = withContext(Dispatchers.IO) {
        val path = Uri.encode(book.filePath, "/")
        val url = URL("${SupabaseClient.PROJECT_URL}/storage/v1/object/public/ebooks/$path")
        val temp = File(dir, "${book.id}.part")

        url.openStream().use { input ->
            temp.outputStream().use { input.copyTo(it) }
        }
        check(temp.renameTo(epub(book.id))) { "Could not save the book" }

        BookRepository.extractCover(epub(book.id).readBytes())
            ?.let { coverFile(book.id).writeBytes(it) }
        info(book.id).writeText(Json.encodeToString(book))
    }

    fun remove(id: String) {
        epub(id).delete()
        info(id).delete()
        coverFile(id).delete()
    }
}
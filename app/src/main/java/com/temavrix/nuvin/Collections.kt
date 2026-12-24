package com.temavrix.nuvin

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

class CollectionStore(context: Context) {
    private val prefs = context.getSharedPreferences("nuvin_collections", Context.MODE_PRIVATE)

    fun load(): Map<String, Set<String>> = prefs.all.keys.sorted()
        .associateWith { prefs.getStringSet(it, emptySet()).orEmpty().toSet() }

    fun set(name: String, bookId: String, saved: Boolean) {
        val ids = load()[name].orEmpty()
        prefs.edit().putStringSet(name, if (saved) ids + bookId else ids - bookId).apply()
    }

    fun delete(name: String) = prefs.edit().remove(name).apply()
}

@Composable
fun SaveToCollectionDialog(
    bookId: String,
    collections: Map<String, Set<String>>,
    onSet: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save to collection") },
        text = {
            Column(Modifier.heightIn(max = 350.dp).verticalScroll(rememberScrollState())) {
                collections.forEach { (name, ids) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = bookId in ids, onCheckedChange = { onSet(name, it) })
                        Text(name)
                    }
                }
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New collection") },
                    singleLine = true
                )
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        onSet(newName.trim(), true)
                        newName = ""
                    }
                ) { Text("Create and save") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
fun CollectionsScreen(
    books: List<DisplayBook>,
    collections: Map<String, Set<String>>,
    modifier: Modifier,
    onOpen: (Book) -> Unit,
    onDelete: (String) -> Unit
) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        if (collections.isEmpty()) Text("No collections yet. Tap ⋮ on a book to create one.")

        collections.forEach { (name, ids) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(2f), style = MaterialTheme.typography.titleMedium.copy(color = Color(0xFF2196F3)))
                TextButton(onClick = { onDelete(name) }, colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF2196F3))) { Text("Delete") }
            }
            books.filter { it.book.id in ids }.chunked(3).forEach { rowBooks ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rowBooks.forEach { item ->
                        val coverModifier = Modifier
                            .weight(1f)
                            .aspectRatio(2f / 3f)
                            .clickable { onOpen(item.book) }

                        if (item.cover != null) {
                            Image(
                                bitmap = item.cover,
                                contentDescription = "Cover of ${item.book.title}",
                                modifier = coverModifier,
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Box(modifier = coverModifier, contentAlignment = Alignment.Center) {
                                Text("No cover")
                            }
                        }
                    }

                    // Fill empty slots so covers in the last row stay the same size
                    repeat(3 - rowBooks.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

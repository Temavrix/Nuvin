package com.temavrix.nuvin

import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.temavrix.nuvin.ui.theme.NuvinTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

data class DisplayBook(
    val book: Book,
    val cover: androidx.compose.ui.graphics.ImageBitmap?
)

class MainActivity : FragmentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            NuvinTheme {
                var books by remember { mutableStateOf<List<DisplayBook>>(emptyList()) }
                var loading by remember { mutableStateOf(true) }
                var error by remember { mutableStateOf<String?>(null) }
                var selectedBook by remember { mutableStateOf<Book?>(null) }
                var selectedTab by remember { mutableIntStateOf(0) }
                val store = remember { CollectionStore(this@MainActivity) }
                var collections by remember { mutableStateOf(store.load()) }
                var bookToSave by remember { mutableStateOf<Book?>(null) }
                val offline = remember { OfflineStore(this@MainActivity) }
                val scope = rememberCoroutineScope()
                var downloaded by remember { mutableStateOf(offline.books().map { it.id }.toSet()) }
                var downloading by remember { mutableStateOf(emptySet<String>()) }

                LaunchedEffect(Unit) {
                    try {
                        val fetchedBooks = try {
                            BookRepository.getBooks()
                        } catch (e: Exception) {
                            offline.books().ifEmpty { throw e }
                        }

                        books = fetchedBooks.map { book ->
                            val coverBytes = offline.cover(book.id) ?: BookRepository.getBookCover(book.filePath)

                            val bitmap = coverBytes?.let {
                                withContext(Dispatchers.Default) {
                                    BitmapFactory.decodeByteArray(
                                        it, 0, it.size
                                    )?.asImageBitmap()
                                }
                            }

                            DisplayBook(book, bitmap)
                        }
                    } catch (e: Exception) {
                        error = e.message ?: "Unable to load books"
                    } finally {
                        loading = false
                    }
                }

                if (selectedBook != null) {
                    EpubReaderScreen(
                        book = selectedBook!!,
                        onBack = {
                            selectedBook = null
                        }
                    )
                } else {
                    Scaffold(
                        containerColor = Color(0xFF2b2b2b), // your colour
                        topBar = {
                            TopAppBar(
                                title = {Text(if (selectedTab == 0) "Your Library" else "Bookshelves") }
                            )
                        },
                        bottomBar = {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    icon = { Text("📖") },
                                    label = { Text("Library") }
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    icon = { Text("🗂️") },
                                    label = { Text("Your Shelves") }
                                )
                            }
                        }
                    ) { padding ->
                        when {
                            loading -> {
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(padding),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator()
                                }
                            }

                            error != null -> {
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(padding),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Error: $error")
                                }
                            }

                            selectedTab == 1 -> CollectionsScreen(
                                books = books,
                                collections = collections,
                                modifier = Modifier.fillMaxSize().padding(padding),
                                onOpen = { selectedBook = it },
                                onDelete = {
                                    store.delete(it)
                                    collections = store.load()
                                }
                            )

                            books.isEmpty() -> {
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(padding),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("No books available")
                                }
                            }

                            else -> {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize().padding(padding),
                                    contentPadding = PaddingValues(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(
                                        items = books,
                                        key = { it.book.id }
                                    ) { item ->

                                        Card(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    selectedBook = item.book
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                                            ) {
                                                if (item.cover != null) {
                                                    Image(
                                                        bitmap = item.cover,
                                                        contentDescription = "Cover of ${item.book.title}",
                                                        modifier = Modifier
                                                            .width(100.dp)
                                                            .height(170.dp),
                                                        contentScale = ContentScale.Crop
                                                    )
                                                } else {
                                                    Box(
                                                        modifier = Modifier
                                                            .width(100.dp)
                                                            .height(170.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text("No cover")
                                                    }
                                                }

                                                Column(
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Text(
                                                        text = item.book.title,
                                                        style = MaterialTheme.typography.titleMedium
                                                    )

                                                    Spacer(
                                                        modifier = Modifier.height(6.dp)
                                                    )

                                                    Text(
                                                        text = item.book.author,
                                                        style = MaterialTheme.typography.bodyMedium
                                                    )

                                                    Spacer(
                                                        modifier = Modifier.height(8.dp)
                                                    )

                                                    Text(
                                                        text = item.book.description ?: "No description available",
                                                        style = MaterialTheme.typography.bodySmall
                                                    )
                                                }
                                                Box {
                                                    var menuOpen by remember { mutableStateOf(false) }
                                                    val id = item.book.id

                                                    IconButton(onClick = { menuOpen = true }) {
                                                        Text("⋮", style = MaterialTheme.typography.titleLarge)
                                                    }

                                                    DropdownMenu(
                                                        expanded = menuOpen,
                                                        onDismissRequest = { menuOpen = false }
                                                    ) {
                                                        DropdownMenuItem(
                                                            text = { Text("Save to collection") },
                                                            onClick = {
                                                                menuOpen = false
                                                                bookToSave = item.book
                                                            }
                                                        )
                                                        DropdownMenuItem(
                                                            text = {
                                                                Text(
                                                                    when (id) {
                                                                        in downloading -> "Downloading…"
                                                                        in downloaded -> "Remove download"
                                                                        else -> "Download"
                                                                    }
                                                                )
                                                            },
                                                            enabled = id !in downloading,
                                                            onClick = {
                                                                menuOpen = false
                                                                if (id in downloaded) {
                                                                    offline.remove(id)
                                                                    downloaded = downloaded - id
                                                                } else {
                                                                    downloading = downloading + id
                                                                    scope.launch {
                                                                        try {
                                                                            offline.download(item.book)
                                                                            downloaded = downloaded + id
                                                                        } catch (e: Exception) {
                                                                            android.widget.Toast.makeText(
                                                                                this@MainActivity, "Download failed",
                                                                                android.widget.Toast.LENGTH_SHORT
                                                                            ).show()
                                                                        } finally {
                                                                            downloading = downloading - id
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                bookToSave?.let { book ->
                                    SaveToCollectionDialog(
                                        bookId = book.id,
                                        collections = collections,
                                        onSet = { name, saved ->
                                            store.set(name, book.id, saved)
                                            collections = store.load()
                                        },
                                        onDismiss = { bookToSave = null }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

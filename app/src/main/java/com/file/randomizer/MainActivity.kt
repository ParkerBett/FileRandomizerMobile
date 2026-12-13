package com.file.randomizer

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.SecureRandom

private const val NAME_LENGTH = 8
private const val ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
private val secureRandom = SecureRandom()

private data class RenameItem(
    val file: DocumentFile,
    val oldName: String,
    val newName: String
)

private data class RenameResult(
    val files: List<DocumentFile>,
    val message: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF8DCF5F),
                    onPrimary = Color(0xFF172016),
                    secondary = Color(0xFFB5D99A),
                    background = Color(0xFF101510),
                    onBackground = Color(0xFFE8EFE5),
                    surface = Color(0xFF1B231C),
                    onSurface = Color(0xFFE8EFE5),
                    surfaceVariant = Color(0xFF2A352B),
                    onSurfaceVariant = Color(0xFFB9C7B8),
                    outline = Color(0xFF526451)
                )
            ) {
                FileRandomizerScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileRandomizerScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var folderUri by remember { mutableStateOf<Uri?>(null) }
    var folderLabel by remember { mutableStateOf("No folder selected") }
    var files by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var preview by remember { mutableStateOf<List<RenameItem>>(emptyList()) }
    var status by remember { mutableStateOf("Choose a folder to get started.") }
    var showConfirm by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isProcessing = true
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                    val folderInfo = withContext(Dispatchers.IO) {
                        val folder = DocumentFile.fromTreeUri(context, uri)
                        val listedFiles = folder?.listFiles()?.filter { it.isFile }?.toList() ?: emptyList()
                        (folder?.name ?: "Selected folder") to listedFiles
                    }
                    folderUri = uri
                    folderLabel = folderInfo.first
                    files = folderInfo.second
                    preview = emptyList()
                    status = "${files.size} file(s) found. Subfolders are left untouched."
                } catch (e: Exception) {
                    status = "Couldn't access folder: ${e.localizedMessage ?: "permission error"}"
                } finally {
                    isProcessing = false
                }
            }
        }
    }

    fun generatePreview() {
        val sourceFiles = files
        scope.launch {
            isProcessing = true
            try {
                val generated = withContext(Dispatchers.IO) {
                    buildPreview(sourceFiles)
                }
                preview = generated
                status = "Preview ready for ${generated.size} file(s). No files have been changed."
            } catch (e: Exception) {
                status = "Couldn't prepare preview: ${e.localizedMessage ?: "unknown error"}"
            } finally {
                isProcessing = false
            }
        }
    }

    fun performRename() {
        val itemsToRename = preview
        val selectedFolder = folderUri
        scope.launch {
            isProcessing = true
            try {
                val result = withContext(Dispatchers.IO) {
                    val failures = mutableListOf<String>()
                    var success = 0
                    // Stage first so swaps and filename collisions cannot overwrite one another.
                    val staged = mutableListOf<Pair<RenameItem, String>>()
                    itemsToRename.forEachIndexed { index, item ->
                        val tempName = ".fr_tmp_${System.nanoTime()}_$index"
                        if (item.file.renameTo(tempName)) staged += item to tempName
                        else failures += "${item.oldName}: couldn't stage file"
                    }
                    staged.forEach { (item, _) ->
                        if (item.file.renameTo(item.newName)) {
                            success++
                        } else {
                            item.file.renameTo(item.oldName) // best-effort restoration
                            failures += "${item.oldName}: couldn't apply new name"
                        }
                    }
                    val refreshed = selectedFolder?.let { DocumentFile.fromTreeUri(context, it) }
                    val updatedFiles = refreshed?.listFiles()?.filter { it.isFile }?.toList() ?: emptyList()
                    val message = buildString {
                        append("$success file(s) renamed successfully.")
                        if (failures.isNotEmpty()) {
                            append(" ${failures.size} failed: ${failures.take(3).joinToString("; ")}")
                        }
                    }
                    RenameResult(updatedFiles, message)
                }
                files = result.files
                preview = emptyList()
                status = result.message
                showConfirm = false
            } catch (e: Exception) {
                status = "Processing stopped: ${e.localizedMessage ?: "unknown error"}"
            } finally {
                isProcessing = false
            }
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { if (!isProcessing) showConfirm = false },
            title = { Text("Rename ${preview.size} files?") },
            text = { Text("This changes the actual filenames in \"$folderLabel\". Extensions are preserved. This cannot be automatically undone.") },
            confirmButton = {
                TextButton(onClick = { performRename() }, enabled = !isProcessing) {
                    Text("Rename files")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }, enabled = !isProcessing) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("File Randomizer", fontWeight = FontWeight.Bold)
                        Text("Give your files a fresh identity", style = MaterialTheme.typography.labelSmall)
                    }
                }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Selected folder", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(folderLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${files.size} files", style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = { folderPicker.launch(null) },
                        enabled = !isProcessing,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Select folder")
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { generatePreview() },
                    enabled = folderUri != null && files.isNotEmpty() && !isProcessing,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Preview")
                }
                Button(
                    onClick = { showConfirm = true },
                    enabled = preview.isNotEmpty() && !isProcessing,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Shuffle, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Randomize")
                }
            }

            if (isProcessing) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("Working in the background…", style = MaterialTheme.typography.bodyMedium)
                }
            }

            Text(status, style = MaterialTheme.typography.bodyMedium)

            if (preview.isNotEmpty()) {
                Text("Rename preview", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(preview, key = { it.oldName }) { item ->
                        Card {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(item.oldName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("↓", color = MaterialTheme.colorScheme.primary)
                                Text(item.newName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
                Text(
                    "Your files stay on your device. Only their names change; file contents are untouched.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun buildPreview(sourceFiles: List<DocumentFile>): List<RenameItem> {
    val currentFiles = sourceFiles.filter { it.exists() && it.isFile }
    val existingNames = currentFiles.mapNotNull { it.name }.toSet()
    val generated = mutableSetOf<String>()
    return currentFiles.mapNotNull { file ->
        val oldName = file.name ?: return@mapNotNull null
        val dot = oldName.lastIndexOf('.')
        val extension = if (dot > 0 && dot < oldName.lastIndex) oldName.substring(dot) else ""
        var candidate: String
        var attempts = 0
        do {
            candidate = randomName() + extension
            attempts++
        } while ((candidate in existingNames || candidate in generated) && attempts < 10000)
        if (attempts >= 10000) return@mapNotNull null
        generated += candidate
        RenameItem(file, oldName, candidate)
    }
}

private fun randomName(): String = buildString(NAME_LENGTH) {
    repeat(NAME_LENGTH) { append(ALPHABET[secureRandom.nextInt(ALPHABET.length)]) }
}

package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.NoteSortOrder
import com.example.data.db.FolderEntity
import com.example.data.db.NoteEntity
import com.example.data.db.NoteSerializers
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.example.data.db.AttachmentEntity
import com.example.data.db.AttachmentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.zip.ZipFile

private val docThumbnailCache = object : LruCache<String, Bitmap>(24) {}

@Composable
fun LibraryGridScreen(
    currentFilter: LibraryFilter,
    notes: List<NoteEntity>,
    noteAttachments: Map<String, AttachmentEntity> = emptyMap(),
    folders: List<FolderEntity>,
    searchQuery: String,
    isGridView: Boolean,
    sortOrder: NoteSortOrder,
    onSearchQueryChange: (String) -> Unit,
    onOpenDrawer: () -> Unit,
    onSelectFolder: (FolderEntity) -> Unit,
    onQuickImportPdf: () -> Unit,
    onCreateQuickSketch: () -> Unit,
    onToggleView: () -> Unit,
    onChangeSortOrder: (NoteSortOrder) -> Unit,
    onOpenNote: (NoteEntity) -> Unit,
    onCreateNote: () -> Unit,
    onTogglePin: (NoteEntity) -> Unit,
    onSoftDeleteNote: (NoteEntity) -> Unit,
    onRestoreNote: (NoteEntity) -> Unit,
    onDeletePermanently: (NoteEntity) -> Unit,
    onEmptyRecycleBin: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchExpanded by remember { mutableStateOf(searchQuery.isNotEmpty()) }
    var overflowMenuExpanded by remember { mutableStateOf(false) }

    val screenTitle = when (currentFilter) {
        LibraryFilter.AllNotes -> stringResource(R.string.library_folders_title)
        LibraryFilter.OpenedFiles -> stringResource(R.string.drawer_opened_files)
        LibraryFilter.RecycleBin -> stringResource(R.string.drawer_recycle_bin)
        is LibraryFilter.Folder -> currentFilter.name
    }

    val isRecycleBin = currentFilter is LibraryFilter.RecycleBin
    val isAllNotes = currentFilter is LibraryFilter.AllNotes
    val isOpenedFiles = currentFilter is LibraryFilter.OpenedFiles

    val folderCounts = remember(notes) {
        notes.groupingBy { it.folderId.orEmpty() }.eachCount()
    }

    val subtitleText = if (isAllNotes && folders.isNotEmpty()) {
        stringResource(R.string.library_subtitle_counts, folders.size, notes.size)
    } else {
        stringResource(R.string.library_subtitle_notes, notes.size)
    }

    val nowCal = remember { Calendar.getInstance() }
    val todayDay = nowCal.get(Calendar.DAY_OF_YEAR)
    val thisMonth = nowCal.get(Calendar.MONTH)
    val thisYear = nowCal.get(Calendar.YEAR)

    fun isSameDay(ts: Long): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = ts }
        return cal.get(Calendar.YEAR) == thisYear && cal.get(Calendar.DAY_OF_YEAR) == todayDay
    }

    val pinnedNotes = remember(notes, isRecycleBin, isOpenedFiles) {
        if (isRecycleBin || isOpenedFiles) emptyList() else notes.filter { it.isPinned }
    }
    val nonPinnedNotes = remember(notes, isRecycleBin, isOpenedFiles) {
        if (isRecycleBin || isOpenedFiles) notes else notes.filterNot { it.isPinned }
    }
    val todayNotes = remember(nonPinnedNotes, isRecycleBin) {
        if (isRecycleBin) emptyList()
        else nonPinnedNotes.filter { isSameDay(it.updatedAt) }.sortedByDescending { it.updatedAt }
    }
    val thisMonthNotes = remember(nonPinnedNotes, isRecycleBin) {
        nonPinnedNotes.filter { note ->
            val cal = Calendar.getInstance().apply { timeInMillis = note.updatedAt }
            val inThisMonth = cal.get(Calendar.YEAR) == thisYear && cal.get(Calendar.MONTH) == thisMonth
            if (isRecycleBin) inThisMonth else inThisMonth && !isSameDay(note.updatedAt)
        }
    }
    val olderGroups = remember(nonPinnedNotes) {
        val monthFmt = SimpleDateFormat("MMM", Locale.getDefault())
        nonPinnedNotes
            .filterNot { note ->
                val cal = Calendar.getInstance().apply { timeInMillis = note.updatedAt }
                cal.get(Calendar.YEAR) == thisYear && cal.get(Calendar.MONTH) == thisMonth
            }
            .groupBy { note -> monthFmt.format(Date(note.updatedAt)) }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            if (!isRecycleBin) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .navigationBarsPadding()
                        .size(58.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onCreateNote)
                        .testTag("new_note_fab")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_compose_note),
                            contentDescription = stringResource(R.string.fab_new_note),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
                .statusBarsPadding()
        ) {
            // Centered One UI Samsung Notes Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 28.dp, bottom = 14.dp, start = 24.dp, end = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = screenTitle,
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 30.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Minimal Action Icon Bar (Menu ≡  ...  PDF+  Search  ⋮)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onOpenDrawer,
                    modifier = Modifier.testTag("open_drawer_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = stringResource(R.string.cd_open_drawer),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                if (isRecycleBin && notes.isNotEmpty()) {
                    TextButton(
                        onClick = onEmptyRecycleBin,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("empty_bin_button")
                    ) {
                        Text(
                            text = stringResource(R.string.btn_empty_bin),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                } else if (!isRecycleBin) {
                    IconButton(
                        onClick = onQuickImportPdf,
                        modifier = Modifier.testTag("quick_import_pdf_button")
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_pdf),
                            contentDescription = stringResource(R.string.cd_import_pdf),
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            searchExpanded = !searchExpanded
                            if (!searchExpanded && searchQuery.isNotEmpty()) onSearchQueryChange("")
                        },
                        modifier = Modifier.testTag("library_search_toggle")
                    ) {
                        Icon(
                            imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = stringResource(R.string.search_notes_hint),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { overflowMenuExpanded = true },
                            modifier = Modifier.testTag("sort_notes_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.cd_more_options),
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        DropdownMenu(
                            expanded = overflowMenuExpanded,
                            onDismissRequest = { overflowMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_quick_sketch)) },
                                onClick = {
                                    overflowMenuExpanded = false
                                    onCreateQuickSketch()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.cd_toggle_view)) },
                                onClick = {
                                    overflowMenuExpanded = false
                                    onToggleView()
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.sort_newest),
                                        fontWeight = if (sortOrder == NoteSortOrder.NEWEST) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    overflowMenuExpanded = false
                                    onChangeSortOrder(NoteSortOrder.NEWEST)
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.sort_oldest),
                                        fontWeight = if (sortOrder == NoteSortOrder.OLDEST) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    overflowMenuExpanded = false
                                    onChangeSortOrder(NoteSortOrder.OLDEST)
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.sort_title),
                                        fontWeight = if (sortOrder == NoteSortOrder.TITLE) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    overflowMenuExpanded = false
                                    onChangeSortOrder(NoteSortOrder.TITLE)
                                }
                            )
                        }
                    }
                }
            }

            // Expandable Search Field (hidden by default for clean Samsung Notes look)
            AnimatedVisibility(visible = searchExpanded) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text(stringResource(R.string.search_notes_hint)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.btn_cancel)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("library_search_input")
                )
            }

            if (notes.isEmpty() && (!isAllNotes || folders.isEmpty() || searchQuery.isNotBlank())) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_notes),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = stringResource(
                                when {
                                    isRecycleBin -> R.string.empty_bin_title
                                    isOpenedFiles -> R.string.empty_opened_files_title
                                    else -> R.string.empty_notes_title
                                }
                            ),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = stringResource(
                                when {
                                    isRecycleBin -> R.string.empty_bin_desc
                                    isOpenedFiles -> R.string.empty_opened_files_desc
                                    else -> R.string.empty_notes_desc
                                }
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        if (!isRecycleBin && searchQuery.isBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(
                                onClick = onQuickImportPdf,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_pdf),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.empty_open_doc))
                            }
                        }
                    }
                }
            } else {
                val columns = if (isGridView) GridCells.Fixed(2) else GridCells.Fixed(1)
                LazyVerticalGrid(
                    columns = columns,
                    contentPadding = PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = 6.dp,
                        bottom = 96.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Authentic Samsung Notes Folder Tab Cards
                    if (isAllNotes && searchQuery.isBlank() && folders.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                folders.forEach { folder ->
                                    SamsungFolderTile(
                                        name = folder.name,
                                        count = folderCounts[folder.id] ?: 0,
                                        onClick = { onSelectFolder(folder) }
                                    )
                                }
                            }
                        }
                    }

                    // Show helpful clean empty state underneath folder tabs when there are no notes yet
                    if (notes.isEmpty() && isAllNotes && searchQuery.isBlank()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 64.dp, start = 24.dp, end = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_notes),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.size(48.dp)
                                )
                                Text(
                                    text = stringResource(R.string.empty_notes_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = stringResource(R.string.empty_notes_desc),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                TextButton(
                                    onClick = onQuickImportPdf,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_pdf),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.empty_open_doc))
                                }
                            }
                        }
                    }

                    if (todayNotes.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader(stringResource(R.string.group_today))
                        }
                        items(todayNotes, key = { "today_${it.id}" }) { note ->
                            SamsungNoteCard(
                                note = note,
                                primaryAttachment = noteAttachments[note.id],
                                isToday = true,
                                isGridView = isGridView,
                                isRecycleBin = false,
                                onClick = { onOpenNote(note) },
                                onTogglePin = { onTogglePin(note) },
                                onSoftDelete = { onSoftDeleteNote(note) },
                                onRestore = { onRestoreNote(note) },
                                onDeleteForever = { onDeletePermanently(note) }
                            )
                        }
                    }

                    if (pinnedNotes.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader(stringResource(R.string.group_pinned))
                        }
                        items(pinnedNotes, key = { "pin_${it.id}" }) { note ->
                            SamsungNoteCard(
                                note = note,
                                primaryAttachment = noteAttachments[note.id],
                                isToday = isSameDay(note.updatedAt),
                                isGridView = isGridView,
                                isRecycleBin = false,
                                onClick = { onOpenNote(note) },
                                onTogglePin = { onTogglePin(note) },
                                onSoftDelete = { onSoftDeleteNote(note) },
                                onRestore = { onRestoreNote(note) },
                                onDeleteForever = { onDeletePermanently(note) }
                            )
                        }
                    }

                    if (thisMonthNotes.isNotEmpty()) {
                        if (!isRecycleBin) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                SectionHeader(stringResource(R.string.group_this_month))
                            }
                        }
                        items(thisMonthNotes, key = { "cur_${it.id}" }) { note ->
                            SamsungNoteCard(
                                note = note,
                                primaryAttachment = noteAttachments[note.id],
                                isToday = false,
                                isGridView = isGridView,
                                isRecycleBin = isRecycleBin,
                                onClick = { onOpenNote(note) },
                                onTogglePin = { onTogglePin(note) },
                                onSoftDelete = { onSoftDeleteNote(note) },
                                onRestore = { onRestoreNote(note) },
                                onDeleteForever = { onDeletePermanently(note) }
                            )
                        }
                    }

                    olderGroups.forEach { (monthLabel, monthNotes) ->
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader(monthLabel)
                        }
                        items(monthNotes, key = { "old_${it.id}" }) { note ->
                            SamsungNoteCard(
                                note = note,
                                primaryAttachment = noteAttachments[note.id],
                                isToday = false,
                                isGridView = isGridView,
                                isRecycleBin = isRecycleBin,
                                onClick = { onOpenNote(note) },
                                onTogglePin = { onTogglePin(note) },
                                onSoftDelete = { onSoftDeleteNote(note) },
                                onRestore = { onRestoreNote(note) },
                                onDeleteForever = { onDeletePermanently(note) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp
        ),
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
    )
}

@Composable
private fun SamsungFolderTile(
    name: String,
    count: Int,
    onClick: () -> Unit
) {
    val tabBg = MaterialTheme.colorScheme.surfaceVariant
    val backTab = Color(0xFF4F4F54)
    val frontTab = Color(0xFF636368)
    Box(
        modifier = Modifier
            .width(106.dp)
            .height(104.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Back folder shape
            drawRoundRect(
                color = backTab,
                topLeft = Offset(0f, 0f),
                size = Size(w, h),
                cornerRadius = CornerRadius(24f, 24f)
            )
            // Peeking white note sheets
            drawRoundRect(
                color = Color(0xFFE6E6EA),
                topLeft = Offset(w * 0.08f, h * 0.06f),
                size = Size(w * 0.84f, h * 0.55f),
                cornerRadius = CornerRadius(12f, 12f)
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(w * 0.14f, h * 0.10f),
                size = Size(w * 0.72f, h * 0.50f),
                cornerRadius = CornerRadius(10f, 10f)
            )
            // Front folder notch shape
            val path = Path().apply {
                moveTo(0f, h * 0.24f)
                lineTo(w * 0.42f, h * 0.24f)
                lineTo(w * 0.52f, h * 0.34f)
                lineTo(w, h * 0.34f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(path = path, color = frontTab)
            // Subtle bottom highlight sheen
            drawRoundRect(
                color = tabBg.copy(alpha = 0.08f),
                topLeft = Offset(0f, h * 0.34f),
                size = Size(w, h * 0.66f),
                cornerRadius = CornerRadius(18f, 18f)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Bottom
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.85f)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun SamsungNoteCard(
    note: NoteEntity,
    primaryAttachment: AttachmentEntity?,
    isToday: Boolean,
    isGridView: Boolean,
    isRecycleBin: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onSoftDelete: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    var menuExpanded by remember(note.id) { mutableStateOf(false) }
    val strokes = remember(note.inkStrokesJson) { NoteSerializers.decodeStrokes(note.inkStrokesJson) }
    val shortDate = remember(note.updatedAt, isToday) {
        val pattern = if (isToday) "h:mm a" else "d MMM"
        SimpleDateFormat(pattern, Locale.getDefault()).format(Date(note.updatedAt))
    }

    var docThumbnail by remember(primaryAttachment?.id) {
        mutableStateOf(primaryAttachment?.id?.let { docThumbnailCache.get(it) })
    }

    LaunchedEffect(primaryAttachment?.id, primaryAttachment?.localPath, primaryAttachment?.type) {
        val att = primaryAttachment ?: return@LaunchedEffect
        if (docThumbnail != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            loadDocumentThumbnail(att)
        }
        if (loaded != null) {
            docThumbnailCache.put(att.id, loaded)
            docThumbnail = loaded
        }
    }

    val badgeInfo = remember(primaryAttachment?.type, note.hasPdf) {
        when (primaryAttachment?.type) {
            AttachmentType.WORD.name -> R.string.office_badge_word to Color(0xFF4A90E2)
            AttachmentType.EXCEL.name -> R.string.office_badge_excel to Color(0xFF34C759)
            AttachmentType.POWERPOINT.name -> R.string.office_badge_ppt to Color(0xFFFF9F0A)
            AttachmentType.PDF.name -> R.string.badge_pdf to Color(0xFFFF5B5B)
            else -> if (note.hasPdf) R.string.badge_pdf to Color(0xFFFF5B5B) else null
        }
    }

    if (!isGridView) {
        // Compact List Row
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuExpanded = true }
                )
                .testTag("note_card_${note.id}")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    val thumb = docThumbnail
                    when {
                        thumb != null -> Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = note.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        strokes.isNotEmpty() -> InkThumbnail(strokes = strokes, modifier = Modifier.fillMaxSize().padding(4.dp))
                        else -> Icon(
                            painter = painterResource(
                                id = if (note.hasPdf || primaryAttachment != null) R.drawable.ic_pdf else R.drawable.ic_notes
                            ),
                            contentDescription = null,
                            tint = badgeInfo?.second ?: MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = note.title.ifBlank { stringResource(R.string.editor_title_hint) },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (note.plainTextIndex.isNotBlank()) {
                        Text(
                            text = note.plainTextIndex,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = shortDate,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                    )
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.cd_more_options),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    NoteOverflowMenu(
                        expanded = menuExpanded,
                        isRecycleBin = isRecycleBin,
                        isPinned = note.isPinned,
                        onDismiss = { menuExpanded = false },
                        onTogglePin = onTogglePin,
                        onSoftDelete = onSoftDelete,
                        onRestore = onRestore,
                        onDeleteForever = onDeleteForever
                    )
                }
            }
        }
        return
    }

    // Authentic Samsung Notes Grid Card: rounded preview box + centered title & date/time BELOW
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = { menuExpanded = true }
            )
            .testTag("note_card_${note.id}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.92f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
        ) {
            val thumb = docThumbnail
            when {
                thumb != null -> Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = note.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                strokes.isNotEmpty() -> InkThumbnail(
                    strokes = strokes,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                )
                else -> Text(
                    text = note.plainTextIndex.ifBlank { note.title },
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    maxLines = 9,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                )
            }

            if (note.isPinned && !isRecycleBin) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_pin),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(14.dp)
                )
            }

            if (badgeInfo != null) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                ) {
                    Text(
                        text = stringResource(badgeInfo.first),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = badgeInfo.second,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Box(modifier = Modifier.align(Alignment.TopStart)) {
                NoteOverflowMenu(
                    expanded = menuExpanded,
                    isRecycleBin = isRecycleBin,
                    isPinned = note.isPinned,
                    onDismiss = { menuExpanded = false },
                    onTogglePin = onTogglePin,
                    onSoftDelete = onSoftDelete,
                    onRestore = onRestore,
                    onDeleteForever = onDeleteForever
                )
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        Text(
            text = note.title.ifBlank { stringResource(R.string.editor_title_hint) },
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Text(
            text = shortDate,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        if (isRecycleBin) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                IconButton(onClick = onRestore) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_restore),
                        contentDescription = stringResource(R.string.btn_restore),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onDeleteForever) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.btn_delete_forever),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun NoteOverflowMenu(
    expanded: Boolean,
    isRecycleBin: Boolean,
    isPinned: Boolean,
    onDismiss: () -> Unit,
    onTogglePin: () -> Unit,
    onSoftDelete: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        if (isRecycleBin) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.btn_restore)) },
                onClick = {
                    onDismiss()
                    onRestore()
                }
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.btn_delete_forever),
                        color = MaterialTheme.colorScheme.error
                    )
                },
                onClick = {
                    onDismiss()
                    onDeleteForever()
                }
            )
        } else {
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (isPinned) R.string.editor_unpin else R.string.editor_pin
                        )
                    )
                },
                onClick = {
                    onDismiss()
                    onTogglePin()
                }
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.editor_move_to_bin),
                        color = MaterialTheme.colorScheme.error
                    )
                },
                onClick = {
                    onDismiss()
                    onSoftDelete()
                }
            )
        }
    }
}

private fun loadDocumentThumbnail(att: AttachmentEntity): Bitmap? {
    val file = File(att.localPath)
    if (!file.exists()) return null
    return runCatching {
        when (att.type) {
            AttachmentType.PDF.name -> {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount <= 0) return null
                        renderer.openPage(0).use { page ->
                            val targetW = 360
                            val ratio = targetW.toFloat() / page.width.coerceAtLeast(1)
                            val targetH = (page.height * ratio).toInt().coerceIn(1, 520)
                            val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bmp
                        }
                    }
                }
            }
            AttachmentType.IMAGE.name -> {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                BitmapFactory.decodeFile(file.absolutePath, opts)
            }
            AttachmentType.POWERPOINT.name -> {
                ZipFile(file).use { zip ->
                    val preferredPath = zip.getEntry("ppt/slides/_rels/slide1.xml.rels")?.let { relEntry ->
                        val relXml = zip.getInputStream(relEntry).bufferedReader().use { it.readText() }
                        Regex("""Target="([^"]*media/[^"]+)"""")
                            .findAll(relXml)
                            .map { match ->
                                match.groupValues[1]
                                    .removePrefix("../")
                                    .removePrefix("/")
                                    .let { if (it.startsWith("ppt/")) it else "ppt/$it" }
                            }
                            .firstOrNull { path ->
                                path.substringAfterLast('.').lowercase() in setOf("png", "jpg", "jpeg", "webp")
                            }
                    }
                    val mediaEntry = preferredPath?.let { zip.getEntry(it) }
                        ?.takeIf { it.size in 2048L..4_000_000L }
                        ?: zip.entries().asSequence()
                            .filter {
                                it.name.startsWith("ppt/media/") &&
                                    it.name.substringAfterLast('.').lowercase() in setOf("png", "jpg", "jpeg", "webp") &&
                                    it.size in 2048L..4_000_000L
                            }
                            .sortedBy { it.name }
                            .firstOrNull()
                        ?: return null
                    val bytes = zip.getInputStream(mediaEntry).use { it.readBytes() }
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                }
            }
            else -> null
        }
    }.getOrNull()
}

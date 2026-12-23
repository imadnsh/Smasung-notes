package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.db.AttachmentEntity
import com.example.data.db.AttachmentType
import com.example.data.db.BlockType
import com.example.data.db.FolderEntity
import com.example.data.db.InkStroke
import com.example.data.db.RichBlock
import com.example.data.docs.TargetConvertFormat
import com.example.ui.theme.GalaxyGlassEnd
import com.example.ui.theme.GalaxyGlassMid
import com.example.ui.theme.GalaxyGlassStart
import com.example.ui.theme.HighlightTintDark
import com.example.ui.theme.HighlightTintLight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
    title: String,
    blocks: List<RichBlock>,
    strokes: List<InkStroke>,
    attachments: List<AttachmentEntity>,
    folders: List<FolderEntity>,
    currentFolderId: String?,
    direction: String,
    fontSizeSp: Float,
    isPinned: Boolean,
    isDarkTheme: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onBack: () -> Unit,
    onTitleChanged: (String) -> Unit,
    onBlocksChanged: (List<RichBlock>) -> Unit,
    onStrokesChanged: (List<InkStroke>) -> Unit,
    onDirectionChanged: (String) -> Unit,
    onFontSizeChanged: (Float) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onPickImage: () -> Unit,
    onPickPdf: () -> Unit,
    onCaptureCamera: () -> Unit = {},
    onOpenAttachmentWorkspace: (AttachmentEntity) -> Unit,
    onRemoveAttachment: (AttachmentEntity) -> Unit,
    onExportText: () -> Unit,
    onExportJson: () -> Unit,
    onConvertNote: (TargetConvertFormat) -> Unit = {},
    onMoveToFolder: (String?) -> Unit,
    onTogglePin: () -> Unit,
    onMoveToRecycleBin: () -> Unit,
    onOpenAiSheet: () -> Unit,
    startInInkMode: Boolean = false,
    isSelectingForAi: Boolean = false,
    onCancelAiSelection: () -> Unit = {},
    onConfirmAiSelection: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var readingMode by remember { mutableStateOf(false) }
    var fullScreen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var noteSearchQuery by remember { mutableStateOf("") }
    var showNoteStyleDialog by remember { mutableStateOf(false) }
    var showPageSettingsDialog by remember { mutableStateOf(false) }
    var paperTemplate by remember { mutableStateOf(0) } // 0=Plain, 1=Ruled, 2=Dots, 3=Grid
    var inkMode by remember(startInInkMode) { mutableStateOf(startInInkMode) }
    var showFormatPanel by remember { mutableStateOf(false) }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }
    var moreToolsOpen by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var focusedBlockId by remember { mutableStateOf(blocks.firstOrNull()?.id) }
    var selectedBlockIds by remember(isSelectingForAi, blocks) {
        mutableStateOf(
            if (isSelectingForAi) blocks.filter { it.text.isNotBlank() }.map { it.id }.toSet()
            else emptySet()
        )
    }

    val stickyTemplate = stringResource(R.string.sticky_note_template)
    val tableHeader = stringResource(R.string.table_template_header)
    val tableRow1 = stringResource(R.string.table_template_row1)
    val tableRow2 = stringResource(R.string.table_template_row2)

    val matchingBlockIds = remember(blocks, noteSearchQuery, searchOpen) {
        val q = noteSearchQuery.trim()
        if (!searchOpen || q.isEmpty()) emptySet()
        else blocks.filter { it.text.contains(q, ignoreCase = true) }.map { it.id }.toSet()
    }

    BackHandler {
        when {
            fullScreen -> fullScreen = false
            searchOpen -> {
                searchOpen = false
                noteSearchQuery = ""
            }
            isSelectingForAi -> onCancelAiSelection()
            inkMode -> inkMode = false
            else -> onBack()
        }
    }

    val noteLayoutDir = if (direction == "LTR") LayoutDirection.Ltr else LayoutDirection.Rtl
    val highlightBg = if (isDarkTheme) HighlightTintDark else HighlightTintLight

    val wordCount = remember(blocks) {
        blocks.sumOf { b -> b.text.trim().split(Regex("\\s+")).count { it.isNotEmpty() } }
    }
    val charCount = remember(blocks) { blocks.sumOf { it.text.length } }

    fun mutateFocusedBlock(transform: (RichBlock) -> RichBlock) {
        val targetId = focusedBlockId ?: blocks.lastOrNull()?.id ?: return
        onBlocksChanged(blocks.map { if (it.id == targetId) transform(it) else it })
    }

    fun appendBlock(type: BlockType, initialText: String = "") {
        val newBlock = RichBlock(type = type, text = initialText)
        onBlocksChanged(blocks + newBlock)
        focusedBlockId = newBlock.id
    }

    if (inkMode) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    navigationIcon = {
                        IconButton(onClick = { inkMode = false }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back)
                            )
                        }
                    },
                    title = {
                        Text(
                            text = title.ifBlank { stringResource(R.string.tool_pen_mode) },
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                )
            }
        ) { pad ->
            InkCanvasWorkspace(
                strokes = strokes,
                onStrokesChanged = onStrokesChanged,
                onDone = { inkMode = false },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad)
            )
        }
        return
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (!fullScreen) {
            // Minimal Samsung Notes Top Bar: <  Title  [book]  [+]  [⋮]
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("editor_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                title = {
                    BasicTextField(
                        value = title,
                        onValueChange = onTitleChanged,
                        readOnly = readingMode,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleLarge.copy(
                            color = MaterialTheme.colorScheme.onBackground,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        decorationBox = { inner ->
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (title.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.editor_title_hint),
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                        maxLines = 1
                                    )
                                }
                                inner()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("editor_title_input")
                    )
                },
                actions = {
                    IconButton(
                        onClick = { readingMode = !readingMode },
                        modifier = Modifier.testTag("editor_reading_mode_button")
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_book_open),
                            contentDescription = stringResource(R.string.cd_reading_mode),
                            tint = if (readingMode) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { attachMenuOpen = true },
                            modifier = Modifier.testTag("editor_attach_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.cd_add_attachment),
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        DropdownMenu(
                            expanded = attachMenuOpen,
                            onDismissRequest = { attachMenuOpen = false },
                            containerColor = SamsungMenuBg,
                            shape = RoundedCornerShape(22.dp)
                        ) {
                            SamsungInsertMenuContent(
                                onDismiss = { attachMenuOpen = false },
                                onPickPdf = onPickPdf,
                                onPickImage = onPickImage,
                                onCaptureCamera = onCaptureCamera,
                                onOpenDrawing = { inkMode = true },
                                onInsertSticky = { appendBlock(BlockType.HIGHLIGHT, stickyTemplate) },
                                onInsertTable = {
                                    appendBlock(BlockType.BOX, "$tableHeader\n$tableRow1\n$tableRow2")
                                }
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { overflowOpen = true },
                            modifier = Modifier.testTag("editor_overflow_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.cd_more_options),
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        DropdownMenu(
                            expanded = overflowOpen,
                            onDismissRequest = { overflowOpen = false },
                            containerColor = SamsungMenuBg,
                            shape = RoundedCornerShape(22.dp)
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_search), color = Color.White) },
                                onClick = {
                                    overflowOpen = false
                                    searchOpen = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_note_style), color = Color.White) },
                                onClick = {
                                    overflowOpen = false
                                    showNoteStyleDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_page_settings), color = Color.White) },
                                onClick = {
                                    overflowOpen = false
                                    showPageSettingsDialog = true
                                }
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_full_screen), color = Color.White) },
                                onClick = {
                                    overflowOpen = false
                                    fullScreen = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.editor_move_to_folder), color = Color.White) },
                                onClick = {
                                    overflowOpen = false
                                    showMoveDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_finger_drawing), color = Color.White) },
                                onClick = {
                                    overflowOpen = false
                                    inkMode = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_save_as), color = Color.White) },
                                onClick = {
                                    overflowOpen = false
                                    onExportText()
                                }
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.menu_convert_section),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.55f)
                                    )
                                },
                                enabled = false,
                                onClick = {}
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_convert_to_word), color = Color.White) },
                                onClick = {
                                    overflowOpen = false
                                    onConvertNote(TargetConvertFormat.WORD)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_convert_to_ppt), color = Color.White) },
                                onClick = {
                                    overflowOpen = false
                                    onConvertNote(TargetConvertFormat.POWERPOINT)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_convert_to_excel), color = Color.White) },
                                onClick = {
                                    overflowOpen = false
                                    onConvertNote(TargetConvertFormat.EXCEL)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_convert_to_pdf), color = Color.White) },
                                onClick = {
                                    overflowOpen = false
                                    onConvertNote(TargetConvertFormat.PDF)
                                }
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                            OverflowBottomActionRow(
                                isPinned = isPinned,
                                onTogglePin = {
                                    overflowOpen = false
                                    onTogglePin()
                                },
                                onShare = {
                                    overflowOpen = false
                                    onExportText()
                                },
                                onExport = {
                                    overflowOpen = false
                                    onExportJson()
                                },
                                onDelete = {
                                    overflowOpen = false
                                    onMoveToRecycleBin()
                                }
                            )
                        }
                    }
                }
            )
            }
        },
        bottomBar = {
            if (!readingMode && !fullScreen) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .navigationBarsPadding()
                        .imePadding()
                ) {
                    if (showFormatPanel) {
                        val focused = blocks.firstOrNull { it.id == focusedBlockId }
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FilterChip(
                                        selected = focused?.bold == true,
                                        onClick = { mutateFocusedBlock { it.copy(bold = !it.bold) } },
                                        label = { Text("B", fontWeight = FontWeight.Bold) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                    FilterChip(
                                        selected = focused?.italic == true,
                                        onClick = { mutateFocusedBlock { it.copy(italic = !it.italic) } },
                                        label = { Text("I", fontStyle = FontStyle.Italic) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                    FilterChip(
                                        selected = focused?.underline == true,
                                        onClick = { mutateFocusedBlock { it.copy(underline = !it.underline) } },
                                        label = { Text("U", textDecoration = TextDecoration.Underline) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                    FilterChip(
                                        selected = focused?.type == BlockType.HEADING,
                                        onClick = {
                                            mutateFocusedBlock {
                                                it.copy(
                                                    type = if (it.type == BlockType.HEADING) BlockType.PARAGRAPH
                                                    else BlockType.HEADING
                                                )
                                            }
                                        },
                                        label = { Text(stringResource(R.string.editor_add_heading)) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                    FilterChip(
                                        selected = direction == "RTL",
                                        onClick = {
                                            onDirectionChanged(if (direction == "RTL") "LTR" else "RTL")
                                        },
                                        label = { Text(direction) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("editor_direction_toggle")
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "${fontSizeSp.toInt()}sp",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Slider(
                                        value = fontSizeSp,
                                        onValueChange = onFontSizeChanged,
                                        valueRange = 13f..26f,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                    // Authentic Samsung Notes Docked Bottom Toolbar:
                    // (pen)   [✓]   T   [T]   Aa▾   ▾   ✨   ↩
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        // Circle-outlined pen button matching Samsung Notes
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { inkMode = true }
                                .testTag("toolbar_ink_button")
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_draw),
                                        contentDescription = stringResource(R.string.tool_pen_mode),
                                        tint = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { appendBlock(BlockType.CHECKLIST) },
                            modifier = Modifier.testTag("toolbar_checklist_button")
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_checklist),
                                contentDescription = stringResource(R.string.tool_checklist),
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        // Plain Text T
                        IconButton(
                            onClick = { appendBlock(BlockType.PARAGRAPH) },
                            modifier = Modifier.testTag("toolbar_text_button")
                        ) {
                            Text(
                                text = "T",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 19.sp
                                ),
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }

                        // Boxed [T]
                        IconButton(
                            onClick = { appendBlock(BlockType.BOX) },
                            modifier = Modifier.testTag("toolbar_box_button")
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_textbox),
                                contentDescription = stringResource(R.string.tool_box),
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        // Aa ▾ format toggle
                        TextButton(
                            onClick = { showFormatPanel = !showFormatPanel },
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("toolbar_format_button")
                        ) {
                            Text(
                                text = "Aa▾",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = if (showFormatPanel) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onBackground
                            )
                        }

                        // More quick tools dropdown ▾
                        Box {
                            IconButton(
                                onClick = { moreToolsOpen = true },
                                modifier = Modifier.testTag("toolbar_more_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.ai_more_tools),
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            DropdownMenu(
                                expanded = moreToolsOpen,
                                onDismissRequest = { moreToolsOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_add_heading)) },
                                    onClick = {
                                        moreToolsOpen = false
                                        appendBlock(BlockType.HEADING)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_add_bullet)) },
                                    onClick = {
                                        moreToolsOpen = false
                                        appendBlock(BlockType.BULLET)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_add_highlight)) },
                                    onClick = {
                                        moreToolsOpen = false
                                        appendBlock(BlockType.HIGHLIGHT)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_redo)) },
                                    enabled = canRedo,
                                    onClick = {
                                        moreToolsOpen = false
                                        onRedo()
                                    }
                                )
                            }
                        }

                        // Crisp Galaxy AI Sparkles icon (matches Samsung Notes!)
                        IconButton(
                            onClick = onOpenAiSheet,
                            modifier = Modifier.testTag("toolbar_ai_button")
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_sparkle),
                                contentDescription = stringResource(R.string.cd_ai_sparkle),
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        // Undo arrow ↩
                        IconButton(
                            onClick = onUndo,
                            enabled = canUndo
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_undo),
                                contentDescription = "Undo",
                                tint = if (canUndo) MaterialTheme.colorScheme.onBackground
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
        ) {
            // Subtle paper style background canvas (Plain / Ruled / Dots / Grid)
            if (paperTemplate != 0) {
                val patternColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.14f)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 32.dp.toPx()
                    when (paperTemplate) {
                        1 -> {
                            var y = step
                            while (y < size.height) {
                                drawLine(patternColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                                y += step
                            }
                        }
                        2 -> {
                            var y = step
                            while (y < size.height) {
                                var x = step
                                while (x < size.width) {
                                    drawCircle(patternColor, radius = 2.2f, center = Offset(x, y))
                                    x += step
                                }
                                y += step
                            }
                        }
                        3 -> {
                            var y = step
                            while (y < size.height) {
                                drawLine(patternColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                                y += step
                            }
                            var x = step
                            while (x < size.width) {
                                drawLine(patternColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                                x += step
                            }
                        }
                    }
                }
            }

            Column(modifier = Modifier.fillMaxSize()) {
                // Inline Search inside note bar
                if (searchOpen && !fullScreen) {
                    Surface(
                        color = SamsungMenuBg,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                        ) {
                            BasicTextField(
                                value = noteSearchQuery,
                                onValueChange = { noteSearchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                decorationBox = { inner ->
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        if (noteSearchQuery.isEmpty()) {
                                            Text(
                                                text = stringResource(R.string.menu_search_in_note),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Color.White.copy(alpha = 0.5f)
                                            )
                                        }
                                        inner()
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("editor_search_input")
                            )
                            if (noteSearchQuery.isNotBlank()) {
                                Text(
                                    text = if (matchingBlockIds.isEmpty()) {
                                        stringResource(R.string.menu_no_matches)
                                    } else {
                                        stringResource(R.string.menu_matches_count, matchingBlockIds.size)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (matchingBlockIds.isEmpty()) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    searchOpen = false
                                    noteSearchQuery = ""
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.btn_cancel),
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }

                CompositionLocalProvider(LocalLayoutDirection provides noteLayoutDir) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            top = 12.dp,
                            bottom = if (isSelectingForAi) 140.dp else 16.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                // Sleek Attachments Strip (only shown when attachments exist)
                if (attachments.isNotEmpty()) {
                    item(key = "editor_attachments") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            attachments.forEach { att ->
                                val isPdf = att.type == AttachmentType.PDF.name
                                val isWord = att.type == AttachmentType.WORD.name
                                val isExcel = att.type == AttachmentType.EXCEL.name
                                val isPpt = att.type == AttachmentType.POWERPOINT.name
                                val isOffice = isWord || isExcel || isPpt
                                val accentColor = when {
                                    isWord -> Color(0xFF4A90E2)
                                    isExcel -> Color(0xFF34C759)
                                    isPpt -> Color(0xFFFF9F0A)
                                    else -> MaterialTheme.colorScheme.primary
                                }
                                val badgeLabel = when {
                                    isWord -> stringResource(R.string.office_badge_word)
                                    isExcel -> stringResource(R.string.office_badge_excel)
                                    isPpt -> stringResource(R.string.office_badge_ppt)
                                    isPdf -> stringResource(R.string.badge_pdf)
                                    else -> null
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .clickable { onOpenAttachmentWorkspace(att) }
                                        .testTag("attachment_card_${att.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (isOffice && badgeLabel != null) {
                                            Surface(
                                                color = accentColor.copy(alpha = 0.18f),
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = badgeLabel,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontWeight = FontWeight.Bold
                                                    ),
                                                    color = accentColor,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        } else {
                                            Icon(
                                                painter = painterResource(
                                                    id = if (isPdf) R.drawable.ic_pdf else R.drawable.ic_add_photo
                                                ),
                                                contentDescription = null,
                                                tint = accentColor,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = att.displayName,
                                                style = MaterialTheme.typography.labelLarge,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = when {
                                                    isOffice -> stringResource(R.string.editor_open_document)
                                                    isPdf -> "${stringResource(R.string.editor_open_document)} · ${stringResource(R.string.meta_pages, att.pageCount.coerceAtLeast(1))}"
                                                    else -> stringResource(R.string.editor_open_workspace)
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (!readingMode) {
                                            IconButton(onClick = { onRemoveAttachment(att) }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = stringResource(R.string.btn_delete),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Inline Ink Sketch Preview Card
                if (strokes.isNotEmpty()) {
                    item(key = "editor_ink_preview") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clickable(enabled = !readingMode) { inkMode = true }
                                .testTag("editor_ink_preview_card")
                        ) {
                            InkThumbnail(
                                strokes = strokes,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(10.dp)
                            )
                        }
                    }
                }

                // Clean Distraction-Free Rich Content Blocks
                itemsIndexed(blocks, key = { _, b -> b.id }) { index, block ->
                    val blockAlign = when (block.alignment) {
                        "CENTER" -> TextAlign.Center
                        "END" -> TextAlign.End
                        else -> TextAlign.Start
                    }
                    val baseSize = when (block.type) {
                        BlockType.HEADING -> (fontSizeSp + 4f).sp
                        else -> fontSizeSp.sp
                    }
                    val textStyle = TextStyle(
                        fontFamily = MaterialTheme.typography.bodyLarge.fontFamily,
                        fontSize = baseSize,
                        lineHeight = (baseSize.value * 1.55f).sp,
                        fontWeight = if (block.bold || block.type == BlockType.HEADING) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (block.italic) FontStyle.Italic else FontStyle.Normal,
                        textDecoration = when {
                            block.type == BlockType.CHECKLIST && block.checked -> TextDecoration.LineThrough
                            block.underline -> TextDecoration.Underline
                            else -> TextDecoration.None
                        },
                        textAlign = blockAlign,
                        color = if (block.type == BlockType.CHECKLIST && block.checked) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onBackground
                        }
                    )

                    val isSelectedForAi = isSelectingForAi && block.id in selectedBlockIds
                    val isSearchMatch = block.id in matchingBlockIds
                    val selectionBlue = Color(0xFF7B93E8)
                    val containerMod = when {
                        isSelectedForAi -> Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(selectionBlue.copy(alpha = 0.25f))
                            .border(1.dp, Color(0xFF2D7FF9), RoundedCornerShape(12.dp))
                            .clickable {
                                selectedBlockIds = selectedBlockIds - block.id
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                        isSelectingForAi -> Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                if (block.text.isNotBlank()) {
                                    selectedBlockIds = selectedBlockIds + block.id
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                        isSearchMatch -> Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                        block.type == BlockType.HIGHLIGHT -> Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(highlightBg)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                        block.type == BlockType.BOX -> Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                        else -> Modifier.fillMaxWidth()
                    }

                    Row(
                        modifier = containerMod,
                        verticalAlignment = Alignment.Top
                    ) {
                        if (block.type == BlockType.CHECKLIST) {
                            Checkbox(
                                checked = block.checked,
                                onCheckedChange = { checked ->
                                    if (!readingMode) {
                                        onBlocksChanged(
                                            blocks.map {
                                                if (it.id == block.id) it.copy(checked = checked) else it
                                            }
                                        )
                                    }
                                },
                                modifier = Modifier.padding(end = 4.dp)
                            )
                        } else if (block.type == BlockType.BULLET) {
                            Text(
                                text = "•",
                                style = textStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 12.dp, top = 2.dp)
                            )
                        }

                        BasicTextField(
                            value = block.text,
                            onValueChange = { newText ->
                                focusedBlockId = block.id
                                onBlocksChanged(
                                    blocks.map {
                                        if (it.id == block.id) it.copy(text = newText) else it
                                    }
                                )
                            },
                            readOnly = readingMode || isSelectingForAi,
                            enabled = !isSelectingForAi,
                            textStyle = textStyle,
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            decorationBox = { inner ->
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    if (block.text.isEmpty() && index == 0) {
                                        Text(
                                            text = stringResource(R.string.editor_body_hint),
                                            style = textStyle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                        )
                                    }
                                    inner()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 4.dp)
                                .clickable { focusedBlockId = block.id }
                                .testTag("editor_block_$index")
                        )

                        if (!readingMode && blocks.size > 1 && focusedBlockId == block.id) {
                            IconButton(
                                onClick = {
                                    val updated = blocks.filterNot { it.id == block.id }
                                    onBlocksChanged(updated)
                                    focusedBlockId = updated.firstOrNull()?.id
                                },
                                modifier = Modifier.testTag("delete_block_$index")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_delete_block),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
            }
            }

            // Floating exit pill when in Full Screen mode
            if (fullScreen) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xCC1E1E22),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .clickable { fullScreen = false }
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            text = stringResource(R.string.menu_exit_full_screen),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                    }
                }
            }

            // Stacked Samsung Notes AI Selection Pills inside Editor
            if (isSelectingForAi) {
                val glassPillBrush = remember {
                    Brush.linearGradient(
                        listOf(
                            GalaxyGlassStart.copy(alpha = 0.92f),
                            GalaxyGlassMid.copy(alpha = 0.90f),
                            GalaxyGlassEnd.copy(alpha = 0.92f)
                        )
                    )
                }
                val nonBlankIds = remember(blocks) { blocks.filter { it.text.isNotBlank() }.map { it.id }.toSet() }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 14.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectedBlockIds.size < nonBlankIds.size) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xE82A2A2E),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .clickable { selectedBlockIds = nonBlankIds }
                                .testTag("editor_select_all_pill")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.editor_select_all),
                                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                                    color = Color.White
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xE82A2A2E),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onCancelAiSelection)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.btn_cancel),
                                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                                    color = Color.White
                                )
                            }
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .background(glassPillBrush)
                                .clickable(enabled = selectedBlockIds.isNotEmpty()) {
                                    val selectedText = blocks
                                        .filter { it.id in selectedBlockIds && it.text.isNotBlank() }
                                        .joinToString("\n") { it.text }
                                    onConfirmAiSelection(selectedText)
                                }
                                .padding(horizontal = 22.dp, vertical = 12.dp)
                                .testTag("editor_generate_summary_pill")
                        ) {
                            Text(
                                text = stringResource(R.string.pdf_generate_summary),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp
                                ),
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNoteStyleDialog) {
        AlertDialog(
            onDismissRequest = { showNoteStyleDialog = false },
            containerColor = SamsungMenuBg,
            title = { Text(stringResource(R.string.menu_note_style), color = Color.White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val templates = listOf(
                            0 to stringResource(R.string.ink_template_plain),
                            1 to stringResource(R.string.ink_template_ruled),
                            2 to stringResource(R.string.ink_template_dots),
                            3 to stringResource(R.string.ink_template_grid)
                        )
                        templates.forEach { (id, label) ->
                            FilterChip(
                                selected = paperTemplate == id,
                                onClick = { paperTemplate = id },
                                label = { Text(label) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${stringResource(R.string.editor_font_size)}: ${fontSizeSp.toInt()}sp",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }
                    Slider(
                        value = fontSizeSp,
                        onValueChange = onFontSizeChanged,
                        valueRange = 13f..26f
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = direction == "RTL",
                            onClick = { onDirectionChanged("RTL") },
                            label = { Text(stringResource(R.string.editor_direction_rtl)) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                        FilterChip(
                            selected = direction == "LTR",
                            onClick = { onDirectionChanged("LTR") },
                            label = { Text(stringResource(R.string.editor_direction_ltr)) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNoteStyleDialog = false }) {
                    Text(stringResource(R.string.ink_done), color = MaterialTheme.colorScheme.primary)
                }
            }
        )
    }

    if (showPageSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showPageSettingsDialog = false },
            containerColor = SamsungMenuBg,
            title = { Text(stringResource(R.string.menu_page_settings), color = Color.White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${stringResource(R.string.meta_words, wordCount)} · ${stringResource(R.string.meta_chars, charCount)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White
                    )
                    Text(
                        text = stringResource(R.string.meta_strokes, strokes.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    Text(
                        text = "${stringResource(R.string.editor_font_size)}: ${fontSizeSp.toInt()}sp · $direction",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    Text(
                        text = "${stringResource(R.string.badge_pdf)} / IMG: ${attachments.size}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showPageSettingsDialog = false }) {
                    Text(stringResource(R.string.ink_done), color = MaterialTheme.colorScheme.primary)
                }
            }
        )
    }

    if (showMoveDialog) {
        AlertDialog(
            onDismissRequest = { showMoveDialog = false },
            title = { Text(stringResource(R.string.editor_move_to_folder)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            onMoveToFolder(null)
                            showMoveDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.drawer_all_notes))
                    }
                    folders.forEach { folder ->
                        TextButton(
                            onClick = {
                                onMoveToFolder(folder.id)
                                showMoveDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = folder.name,
                                fontWeight = if (folder.id == currentFolderId) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showMoveDialog = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }
}

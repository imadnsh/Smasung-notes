package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Rect as AndroidRect
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider
import com.example.R
import com.example.data.PdfReadingMode
import com.example.data.db.AttachmentEntity
import com.example.data.db.AttachmentType
import com.example.data.docs.DocumentFormatResolver
import com.example.data.docs.PdfTextExtractor
import com.example.data.docs.TargetConvertFormat
import com.example.ui.theme.BadgeAmber
import com.example.ui.theme.GalaxyGlassEnd
import com.example.ui.theme.GalaxyGlassMid
import com.example.ui.theme.GalaxyGlassStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val SelectionHandleBlue = Color(0xFF2D7FF9)
private val SelectionBandBlue = Color(0xFF7B93E8)
internal val SamsungMenuBg = Color(0xFF26262A)
private const val MAX_SELECTION_PAGES = 5

/**
 * Samsung Notes–style continuous vertical PDF/image viewer with:
 * - True two-finger pinch-to-zoom (1x–4x), pan, and double-tap zoom
 * - Multi-page vertical range selection with draggable blue teardrop handles
 * - Full Samsung Notes + Insert menu and ⋮ Overflow menu (Page sorter, Full screen, Zoom, Save, Pin, Share, Delete)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfWorkspaceScreen(
    attachment: AttachmentEntity,
    isPinned: Boolean = false,
    defaultReadingMode: PdfReadingMode = PdfReadingMode.VISION_OCR,
    onBack: () -> Unit,
    onRunVisionOcr: (croppedBitmap: Bitmap) -> Unit,
    onSummarizeExtractedText: (String) -> Unit = {},
    onConvertDocument: (TargetConvertFormat, String) -> Unit = { _, _ -> },
    onPickPdf: () -> Unit = {},
    onPickImage: () -> Unit = {},
    onCaptureCamera: () -> Unit = {},
    onOpenDrawing: () -> Unit = {},
    onTogglePin: () -> Unit = {},
    onShareNote: () -> Unit = {},
    onExportJson: () -> Unit = {},
    onDeleteNote: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isPdf = attachment.type == AttachmentType.PDF.name
    val scope = rememberCoroutineScope()
    var pageCount by remember(attachment.id) { mutableIntStateOf(attachment.pageCount.coerceAtLeast(1)) }
    val pageBitmaps = remember(attachment.id) { mutableStateMapOf<Int, Bitmap>() }
    val pageAspects = remember(attachment.id) { mutableStateMapOf<Int, Float>() }
    var loadError by remember(attachment.id) { mutableStateOf(false) }

    // Direct Text vs Vision OCR reading mode (default driven by Settings)
    var activeReadingMode by remember(attachment.id, defaultReadingMode, isPdf) {
        mutableStateOf(if (isPdf) defaultReadingMode else PdfReadingMode.VISION_OCR)
    }
    var extractedPages by remember(attachment.id) { mutableStateOf<List<String>>(emptyList()) }
    var isExtractingText by remember(attachment.id) { mutableStateOf(false) }
    var textSelectionMode by remember(attachment.id) { mutableStateOf(false) }
    var selectedTextPages by remember(attachment.id) { mutableStateOf<Set<Int>>(emptySet()) }
    val copiedMsg = stringResource(R.string.ai_copied_msg)

    // Selection Mode ("Select to end of next page / Select maximum / Generate summary")
    var selectionMode by remember { mutableStateOf(false) }
    var selStartPage by remember(attachment.id) { mutableIntStateOf(0) }
    var selStartFrac by remember(attachment.id) { mutableFloatStateOf(0.08f) }
    var selEndPage by remember(attachment.id) { mutableIntStateOf(0) }
    var selEndFrac by remember(attachment.id) { mutableFloatStateOf(0.92f) }
    var isStitching by remember { mutableStateOf(false) }

    // Two-finger pinch-to-zoom & pan state
    var zoomScale by remember(attachment.id) { mutableFloatStateOf(1.0f) }
    var panOffset by remember(attachment.id) { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    // Menus & dialogs
    var cropMode by remember { mutableStateOf(false) }
    var fullScreen by remember { mutableStateOf(false) }
    var showPageSorter by remember { mutableStateOf(false) }
    var showPageSettings by remember { mutableStateOf(false) }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var activeCropPage by remember(attachment.id) { mutableIntStateOf(0) }
    var dragStart by remember(attachment.id, activeCropPage) { mutableStateOf<Offset?>(null) }
    var dragEnd by remember(attachment.id, activeCropPage) { mutableStateOf<Offset?>(null) }
    var cropContainerSize by remember(attachment.id, activeCropPage) { mutableStateOf(IntSize.Zero) }

    val listState = rememberLazyListState()
    val visiblePageIndex by remember {
        derivedStateOf { listState.firstVisibleItemIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0)) }
    }

    BackHandler(enabled = selectionMode || textSelectionMode || cropMode || fullScreen) {
        when {
            fullScreen -> fullScreen = false
            textSelectionMode -> textSelectionMode = false
            selectionMode -> selectionMode = false
            cropMode -> {
                cropMode = false
                dragStart = null
                dragEnd = null
            }
        }
    }

    LaunchedEffect(attachment.id) {
        loadError = false
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(attachment.localPath)
                if (!file.exists()) error("Missing file")
                if (isPdf) {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            val total = renderer.pageCount.coerceAtLeast(1)
                            withContext(Dispatchers.Main) { pageCount = total }
                            val renderCount = total.coerceAtMost(20)
                            for (i in 0 until renderCount) {
                                renderer.openPage(i).use { page ->
                                    val aspect = page.width.toFloat() / page.height.coerceAtLeast(1)
                                    val scale = min(2.0f, 1440f / max(page.width, page.height).coerceAtLeast(1))
                                    val bw = (page.width * scale).toInt().coerceAtLeast(1)
                                    val bh = (page.height * scale).toInt().coerceAtLeast(1)
                                    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                                    bmp.eraseColor(android.graphics.Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    withContext(Dispatchers.Main) {
                                        pageAspects[i] = aspect
                                        pageBitmaps[i] = bmp
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: error("Decode failed")
                    val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                    withContext(Dispatchers.Main) {
                        pageCount = 1
                        pageAspects[0] = aspect
                        pageBitmaps[0] = bmp
                    }
                }
            }.onFailure {
                withContext(Dispatchers.Main) { loadError = true }
            }
        }
    }

    // Lazily extract direct embedded PDF text via PDFBox-Android (offline)
    LaunchedEffect(attachment.id, isPdf) {
        if (isPdf) {
            isExtractingText = true
            val pages = PdfTextExtractor.extractAllPages(context, File(attachment.localPath))
            extractedPages = pages
            if (pages.isNotEmpty() && pageCount < pages.size) pageCount = pages.size
            isExtractingText = false
        }
    }

    val cropMetrics = remember(pageBitmaps[activeCropPage], dragStart, dragEnd, cropContainerSize) {
        val bmp = pageBitmaps[activeCropPage]
        val s = dragStart
        val e = dragEnd
        if (bmp != null && s != null && e != null && cropContainerSize.width > 0 && cropContainerSize.height > 0) {
            computeCropBounds(bmp, cropContainerSize.width.toFloat(), cropContainerSize.height.toFloat(), s, e)
        } else null
    }

    val normalizedStartPage = min(selStartPage, selEndPage)
    val normalizedEndPage = max(selStartPage, selEndPage)
    val normalizedStartFrac = when {
        selStartPage < selEndPage -> selStartFrac
        selStartPage > selEndPage -> selEndFrac
        else -> min(selStartFrac, selEndFrac)
    }
    val normalizedEndFrac = when {
        selStartPage < selEndPage -> selEndFrac
        selStartPage > selEndPage -> selStartFrac
        else -> max(selStartFrac, selEndFrac)
    }

    fun resetZoom() {
        zoomScale = 1f
        panOffset = Offset.Zero
    }

    fun enterSelectionMode() {
        cropMode = false
        dragStart = null
        dragEnd = null
        resetZoom()
        selStartPage = visiblePageIndex
        selStartFrac = 0.08f
        selEndPage = visiblePageIndex
        selEndFrac = 0.92f
        selectionMode = true
    }

    fun generateFromSelection() {
        if (isStitching) return
        scope.launch {
            isStitching = true
            val stitched = withContext(Dispatchers.Default) {
                stitchSelectedPages(
                    pageBitmaps = pageBitmaps.toMap(),
                    startPage = normalizedStartPage,
                    startFrac = normalizedStartFrac,
                    endPage = normalizedEndPage,
                    endFrac = normalizedEndFrac
                )
            }
            isStitching = false
            if (stitched != null) {
                selectionMode = false
                onRunVisionOcr(stitched)
            }
        }
    }

    fun triggerRectCropOcr() {
        val bmp = pageBitmaps[activeCropPage] ?: return
        val bounds = cropMetrics ?: return
        val cropped = Bitmap.createBitmap(bmp, bounds.left, bounds.top, bounds.width, bounds.height)
        cropMode = false
        dragStart = null
        dragEnd = null
        onRunVisionOcr(cropped)
    }

    val glassPillBrush = remember {
        Brush.linearGradient(
            listOf(
                GalaxyGlassStart.copy(alpha = 0.92f),
                GalaxyGlassMid.copy(alpha = 0.90f),
                GalaxyGlassEnd.copy(alpha = 0.92f)
            )
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (!fullScreen) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (selectionMode || cropMode) {
                                    selectionMode = false
                                    cropMode = false
                                    dragStart = null
                                    dragEnd = null
                                } else {
                                    onBack()
                                }
                            },
                            modifier = Modifier.testTag("pdf_workspace_back")
                        ) {
                            Icon(
                                imageVector = if (selectionMode || cropMode) Icons.Rounded.Close
                                else Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    },
                    title = {
                        Text(
                            text = if (selectionMode) {
                                if (normalizedStartPage == normalizedEndPage) {
                                    stringResource(R.string.pdf_selection_page_badge, normalizedStartPage + 1)
                                } else {
                                    stringResource(
                                        R.string.pdf_selection_range_badge,
                                        normalizedStartPage + 1,
                                        normalizedEndPage + 1
                                    )
                                }
                            } else attachment.displayName,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 18.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                selectionMode = false
                                cropMode = !cropMode
                                if (!cropMode) {
                                    dragStart = null
                                    dragEnd = null
                                } else {
                                    resetZoom()
                                    activeCropPage = visiblePageIndex
                                }
                            },
                            modifier = Modifier.testTag("pdf_crop_mode_chip")
                        ) {
                            Icon(
                                painter = painterResource(
                                    id = if (cropMode) R.drawable.ic_book_open else R.drawable.ic_crop
                                ),
                                contentDescription = stringResource(R.string.pdf_mode_crop),
                                tint = if (cropMode) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        // Full Samsung Notes + Insert Menu
                        Box {
                            IconButton(
                                onClick = { attachMenuOpen = true },
                                modifier = Modifier.testTag("pdf_insert_menu_button")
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
                                    onOpenDrawing = onOpenDrawing,
                                    onInsertSticky = null,
                                    onInsertTable = null
                                )
                            }
                        }

                        // Full Samsung Notes ⋮ Overflow Menu
                        Box {
                            IconButton(
                                onClick = { moreMenuOpen = true },
                                modifier = Modifier.testTag("pdf_overflow_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = stringResource(R.string.cd_more_options),
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            DropdownMenu(
                                expanded = moreMenuOpen,
                                onDismissRequest = { moreMenuOpen = false },
                                containerColor = SamsungMenuBg,
                                shape = RoundedCornerShape(22.dp)
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_page_sorter), color = Color.White) },
                                    onClick = {
                                        moreMenuOpen = false
                                        showPageSorter = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_page_settings), color = Color.White) },
                                    onClick = {
                                        moreMenuOpen = false
                                        showPageSettings = true
                                    }
                                )
                                HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_full_screen), color = Color.White) },
                                    onClick = {
                                        moreMenuOpen = false
                                        fullScreen = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.pdf_zoom_fit), color = Color.White) },
                                    onClick = {
                                        moreMenuOpen = false
                                        resetZoom()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_finger_drawing), color = Color.White) },
                                    onClick = {
                                        moreMenuOpen = false
                                        onOpenDrawing()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_save_as), color = Color.White) },
                                    onClick = {
                                        moreMenuOpen = false
                                        onExportJson()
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
                                        moreMenuOpen = false
                                        val allText = extractedPages.filter { it.isNotBlank() }.joinToString("\n\n")
                                        onConvertDocument(TargetConvertFormat.WORD, allText)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_convert_to_ppt), color = Color.White) },
                                    onClick = {
                                        moreMenuOpen = false
                                        val allText = extractedPages.filter { it.isNotBlank() }.joinToString("\n\n")
                                        onConvertDocument(TargetConvertFormat.POWERPOINT, allText)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_convert_to_excel), color = Color.White) },
                                    onClick = {
                                        moreMenuOpen = false
                                        val allText = extractedPages.filter { it.isNotBlank() }.joinToString("\n\n")
                                        onConvertDocument(TargetConvertFormat.EXCEL, allText)
                                    }
                                )
                                HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                                OverflowBottomActionRow(
                                    isPinned = isPinned,
                                    onTogglePin = {
                                        moreMenuOpen = false
                                        onTogglePin()
                                    },
                                    onShare = {
                                        moreMenuOpen = false
                                        onShareNote()
                                    },
                                    onExport = {
                                        moreMenuOpen = false
                                        onExportJson()
                                    },
                                    onDelete = {
                                        moreMenuOpen = false
                                        onDeleteNote()
                                    }
                                )
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (!fullScreen) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .navigationBarsPadding()
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isPdf) {
                            // Sleek Text | OCR mode toggle pill
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF1E1E24),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                ) {
                                    val isText = activeReadingMode == PdfReadingMode.DIRECT_TEXT
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .heightIn(min = 40.dp)
                                            .clip(CircleShape)
                                            .background(if (!isText) MaterialTheme.colorScheme.primary else Color.Transparent)
                                            .clickable {
                                                textSelectionMode = false
                                                activeReadingMode = PdfReadingMode.VISION_OCR
                                            }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                            .testTag("pdf_toggle_ocr_mode")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.pdf_ocr_mode_label),
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (!isText) Color.White else Color.White.copy(alpha = 0.65f)
                                        )
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .heightIn(min = 40.dp)
                                            .clip(CircleShape)
                                            .background(if (isText) MaterialTheme.colorScheme.primary else Color.Transparent)
                                            .clickable {
                                                selectionMode = false
                                                cropMode = false
                                                activeReadingMode = PdfReadingMode.DIRECT_TEXT
                                            }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                            .testTag("pdf_toggle_text_mode")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.pdf_text_mode_label),
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (isText) Color.White else Color.White.copy(alpha = 0.65f)
                                        )
                                    }
                                }
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    selectionMode = false
                                    cropMode = !cropMode
                                    if (cropMode) {
                                        resetZoom()
                                        activeCropPage = visiblePageIndex
                                    }
                                }
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_crop),
                                    contentDescription = stringResource(R.string.pdf_mode_crop),
                                    tint = if (cropMode) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        Text(
                            text = "${visiblePageIndex + 1}/$pageCount",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showPageSorter = true }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )

                        Spacer(modifier = Modifier.weight(1f))

                        IconButton(
                            onClick = {
                                if (isPdf && activeReadingMode == PdfReadingMode.DIRECT_TEXT) {
                                    if (textSelectionMode && selectedTextPages.isNotEmpty()) {
                                        val selectedText = selectedTextPages.sorted()
                                            .mapNotNull { extractedPages.getOrNull(it) }
                                            .filter { it.isNotBlank() }
                                            .joinToString("\n\n")
                                        textSelectionMode = false
                                        if (selectedText.isNotBlank()) onSummarizeExtractedText(selectedText)
                                    } else {
                                        val nonBlank = extractedPages.mapIndexedNotNull { idx, t ->
                                            if (t.isNotBlank()) idx else null
                                        }
                                        if (nonBlank.isEmpty()) {
                                            activeReadingMode = PdfReadingMode.VISION_OCR
                                            enterSelectionMode()
                                        } else {
                                            selectedTextPages = nonBlank.toSet()
                                            textSelectionMode = true
                                        }
                                    }
                                } else {
                                    when {
                                        cropMode && cropMetrics != null -> triggerRectCropOcr()
                                        selectionMode -> generateFromSelection()
                                        else -> enterSelectionMode()
                                    }
                                }
                            },
                            enabled = (activeReadingMode == PdfReadingMode.DIRECT_TEXT && !isExtractingText) ||
                                (pageBitmaps[visiblePageIndex] != null && !isStitching),
                            modifier = Modifier.testTag("run_vision_ocr_button")
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_sparkle),
                                contentDescription = stringResource(R.string.pdf_generate_summary),
                                tint = if (selectionMode || textSelectionMode || (cropMode && cropMetrics != null)) {
                                    SelectionHandleBlue
                                } else MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(23.dp)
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
                .onSizeChanged { viewportSize = it }
                // Two-finger pinch-to-zoom & pan + double-tap zoom
                .pointerInput(cropMode) {
                    if (!cropMode) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (zoomScale > 1.05f) {
                                    resetZoom()
                                } else {
                                    zoomScale = 2.0f
                                    panOffset = Offset.Zero
                                }
                            }
                        )
                    }
                }
                .pointerInput(cropMode, viewportSize) {
                    if (!cropMode) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2) {
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    val newScale = (zoomScale * zoomChange).coerceIn(1f, 4f)
                                    val maxPanX = (viewportSize.width * (newScale - 1f)) * 0.5f
                                    val maxPanY = (viewportSize.height * (newScale - 1f)) * 0.5f
                                    zoomScale = newScale
                                    panOffset = if (newScale <= 1.01f) {
                                        Offset.Zero
                                    } else {
                                        Offset(
                                            x = (panOffset.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                            y = (panOffset.y + panChange.y).coerceIn(-maxPanY, maxPanY)
                                        )
                                    }
                                    event.changes.forEach { it.consume() }
                                } else if (pressedCount == 1 && zoomScale > 1.05f) {
                                    val panChange = event.calculatePan()
                                    if (panChange.getDistance() > 2f) {
                                        val maxPanX = (viewportSize.width * (zoomScale - 1f)) * 0.5f
                                        val maxPanY = (viewportSize.height * (zoomScale - 1f)) * 0.5f
                                        panOffset = Offset(
                                            x = (panOffset.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                            y = (panOffset.y + panChange.y).coerceIn(-maxPanY, maxPanY)
                                        )
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                }
        ) {
            if (loadError) {
                Text(
                    text = stringResource(R.string.pdf_error_open),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else if (isPdf && activeReadingMode == PdfReadingMode.DIRECT_TEXT) {
                // Direct selectable PDF text viewer (no OCR required!)
                if (isExtractingText && extractedPages.isEmpty()) {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = stringResource(R.string.pdf_text_extracting),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 10.dp,
                            bottom = if (textSelectionMode) 150.dp else 20.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (textSelectionMode) {
                            item(key = "pdf_text_sel_hint") {
                                Text(
                                    text = stringResource(R.string.pdf_select_text_hint),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SelectionHandleBlue,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                        }
                        val total = max(pageCount, extractedPages.size)
                        items(count = total, key = { "txt_$it" }) { idx ->
                            val pageText = extractedPages.getOrNull(idx).orEmpty()
                            val isSelected = textSelectionMode && idx in selectedTextPages
                            val isArabic = remember(pageText) { DocumentFormatResolver.containsArabic(pageText) }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) SelectionBandBlue.copy(alpha = 0.2f) else Color(0xFF17171B),
                                border = BorderStroke(
                                    if (isSelected) 1.5.dp else 1.dp,
                                    if (isSelected) SelectionHandleBlue else Color.White.copy(alpha = 0.08f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (textSelectionMode && pageText.isNotBlank()) {
                                            Modifier.clickable {
                                                selectedTextPages = if (isSelected) {
                                                    selectedTextPages - idx
                                                } else {
                                                    selectedTextPages + idx
                                                }
                                            }
                                        } else Modifier
                                    )
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = Color.White.copy(alpha = 0.09f)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.pdf_page_indicator, idx + 1, total),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White.copy(alpha = 0.85f),
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                        if (pageText.isNotBlank() && !textSelectionMode) {
                                            TextButton(
                                                onClick = {
                                                    val cm = context.getSystemService(ClipboardManager::class.java)
                                                    cm?.setPrimaryClip(ClipData.newPlainText("PDF Page ${idx + 1}", pageText))
                                                    onShowMessage(copiedMsg)
                                                }
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.pdf_copy_page_text),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }

                                    if (pageText.isBlank()) {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = stringResource(R.string.pdf_text_empty_title),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = Color.White.copy(alpha = 0.9f)
                                            )
                                            Text(
                                                text = stringResource(R.string.pdf_text_empty_desc),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color.White.copy(alpha = 0.65f)
                                            )
                                            TextButton(
                                                onClick = { activeReadingMode = PdfReadingMode.VISION_OCR }
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.pdf_switch_to_ocr),
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    } else {
                                        CompositionLocalProvider(
                                            LocalLayoutDirection provides if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
                                        ) {
                                            if (textSelectionMode) {
                                                Text(
                                                    text = pageText,
                                                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp),
                                                    color = Color.White.copy(alpha = 0.92f)
                                                )
                                            } else {
                                                SelectionContainer {
                                                    Text(
                                                        text = pageText,
                                                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp),
                                                        color = Color.White.copy(alpha = 0.92f)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (textSelectionMode) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 14.dp, bottom = 14.dp),
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val allNonBlank = extractedPages.mapIndexedNotNull { i, s -> if (s.isNotBlank()) i else null }.toSet()
                            if (selectedTextPages.size < allNonBlank.size) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xE82A2A2E),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(CircleShape)
                                        .clickable { selectedTextPages = allNonBlank }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.pdf_select_all_pages),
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
                                        .clickable { textSelectionMode = false }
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
                                        .heightIn(min = 50.dp)
                                        .clip(CircleShape)
                                        .background(glassPillBrush)
                                        .clickable(enabled = selectedTextPages.isNotEmpty()) {
                                            val text = selectedTextPages.sorted()
                                                .mapNotNull { extractedPages.getOrNull(it) }
                                                .filter { it.isNotBlank() }
                                                .joinToString("\n\n")
                                            textSelectionMode = false
                                            if (text.isNotBlank()) onSummarizeExtractedText(text)
                                        }
                                        .padding(horizontal = 22.dp, vertical = 12.dp)
                                        .testTag("pdf_text_generate_summary_pill")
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
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        }
                ) {
                    LazyColumn(
                        state = listState,
                        userScrollEnabled = !cropMode && zoomScale <= 1.05f,
                        contentPadding = PaddingValues(top = 2.dp, bottom = if (selectionMode) 180.dp else 16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(count = pageCount, key = { it }) { idx ->
                            val bmp = pageBitmaps[idx]
                            val aspect = pageAspects[idx] ?: (595f / 842f)
                            val isInSelection = selectionMode && idx in normalizedStartPage..normalizedEndPage
                            val pageStartFrac = when {
                                !isInSelection -> 0f
                                idx == normalizedStartPage -> normalizedStartFrac
                                else -> 0f
                            }
                            val pageEndFrac = when {
                                !isInSelection -> 0f
                                idx == normalizedEndPage -> normalizedEndFrac
                                else -> 1f
                            }

                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(aspect)
                                    .background(Color(0xFF161618))
                                    .onSizeChanged {
                                        if (idx == activeCropPage) cropContainerSize = it
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                val pageHeightPx = with(LocalDensity.current) { maxHeight.toPx() }.coerceAtLeast(1f)

                                if (bmp == null) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(26.dp),
                                        strokeWidth = 2.2.dp
                                    )
                                } else {
                                    val img = remember(bmp) { bmp.asImageBitmap() }
                                    Image(
                                        bitmap = img,
                                        contentDescription = "${attachment.displayName} ${idx + 1}",
                                        contentScale = ContentScale.FillWidth,
                                        modifier = Modifier.fillMaxSize()
                                    )

                                    if (isInSelection) {
                                        Canvas(modifier = Modifier.fillMaxSize()) {
                                            val topY = size.height * pageStartFrac
                                            val botY = size.height * pageEndFrac
                                            drawRect(
                                                color = SelectionBandBlue.copy(alpha = 0.28f),
                                                topLeft = Offset(0f, topY),
                                                size = Size(size.width, (botY - topY).coerceAtLeast(0f))
                                            )
                                            if (idx == normalizedStartPage) {
                                                drawLine(
                                                    color = SelectionHandleBlue,
                                                    start = Offset(0f, topY),
                                                    end = Offset(size.width, topY),
                                                    strokeWidth = 4f
                                                )
                                            }
                                            if (idx == normalizedEndPage) {
                                                drawLine(
                                                    color = SelectionHandleBlue,
                                                    start = Offset(0f, botY),
                                                    end = Offset(size.width, botY),
                                                    strokeWidth = 4f
                                                )
                                            }
                                        }

                                        if (idx == normalizedStartPage) {
                                            val topOffsetY = (pageHeightPx * pageStartFrac).roundToInt()
                                            SelectionTeardropHandle(
                                                pointingUp = true,
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .offset { IntOffset(-16, topOffsetY - 40) }
                                                    .pointerInput(idx, pageHeightPx) {
                                                        detectVerticalDragGestures { _, dragAmount ->
                                                            val delta = dragAmount / pageHeightPx
                                                            selStartFrac = (selStartFrac + delta).coerceIn(
                                                                0f,
                                                                if (selStartPage == selEndPage) {
                                                                    (selEndFrac - 0.08f).coerceAtLeast(0.02f)
                                                                } else 0.96f
                                                            )
                                                        }
                                                    }
                                                    .testTag("pdf_sel_start_handle")
                                            )
                                        }

                                        if (idx == normalizedEndPage) {
                                            val botOffsetY = (pageHeightPx * pageEndFrac).roundToInt()
                                            SelectionTeardropHandle(
                                                pointingUp = false,
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .offset { IntOffset(16, botOffsetY - 8) }
                                                    .pointerInput(idx, pageHeightPx) {
                                                        detectVerticalDragGestures { _, dragAmount ->
                                                            val delta = dragAmount / pageHeightPx
                                                            selEndFrac = (selEndFrac + delta).coerceIn(
                                                                if (selStartPage == selEndPage) {
                                                                    (selStartFrac + 0.08f).coerceAtMost(0.98f)
                                                                } else 0.04f,
                                                                1f
                                                            )
                                                        }
                                                    }
                                                    .testTag("pdf_sel_end_handle")
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color.Black.copy(alpha = 0.58f),
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(10.dp)
                                    ) {
                                        Text(
                                            text = "${idx + 1}/$pageCount",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }

                                    if (cropMode) {
                                        val accent = MaterialTheme.colorScheme.primary
                                        Canvas(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .testTag("pdf_crop_overlay_$idx")
                                                .pointerInput(idx, attachment.id) {
                                                    awaitEachGesture {
                                                        val down = awaitFirstDown(requireUnconsumed = false)
                                                        down.consume()
                                                        activeCropPage = idx
                                                        dragStart = down.position
                                                        dragEnd = down.position
                                                        while (true) {
                                                            val event = awaitPointerEvent()
                                                            val change = event.changes.firstOrNull() ?: break
                                                            if (!change.pressed) break
                                                            change.consume()
                                                            dragEnd = change.position
                                                        }
                                                    }
                                                }
                                        ) {
                                            if (idx == activeCropPage) {
                                                val s = dragStart
                                                val e = dragEnd
                                                if (s != null && e != null) {
                                                    val rect = Rect(
                                                        left = min(s.x, e.x),
                                                        top = min(s.y, e.y),
                                                        right = max(s.x, e.x),
                                                        bottom = max(s.y, e.y)
                                                    )
                                                    drawRect(color = Color.Black.copy(alpha = 0.35f), size = size)
                                                    drawRect(
                                                        color = Color.White.copy(alpha = 0.14f),
                                                        topLeft = rect.topLeft,
                                                        size = Size(rect.width, rect.height)
                                                    )
                                                    drawRect(
                                                        color = accent,
                                                        topLeft = rect.topLeft,
                                                        size = Size(rect.width, rect.height),
                                                        style = Stroke(width = 4f)
                                                    )
                                                    val handleR = 10f
                                                    drawCircle(accent, handleR, rect.topLeft)
                                                    drawCircle(accent, handleR, rect.topRight)
                                                    drawCircle(accent, handleR, rect.bottomLeft)
                                                    drawCircle(accent, handleR, rect.bottomRight)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Subtle zoom reset badge when zoomed in via pinch
                if (zoomScale > 1.05f) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xCC1E1E22),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = ::resetZoom)
                            .testTag("pdf_zoom_reset_pill")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                            Text(
                                text = "${(zoomScale * 100).roundToInt()}% · ${stringResource(R.string.pdf_zoom_fit)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White
                            )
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

                // Stacked Samsung Notes Selection Pills
                if (selectionMode) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 14.dp, bottom = 14.dp),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (normalizedEndPage < pageCount - 1) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xE82A2A2E),
                                shadowElevation = 6.dp,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        val nextEnd = (normalizedEndPage + 1).coerceAtMost(pageCount - 1)
                                        selStartPage = normalizedStartPage
                                        selStartFrac = normalizedStartFrac
                                        selEndPage = nextEnd
                                        selEndFrac = 1f
                                        scope.launch { listState.animateScrollToItem(nextEnd) }
                                    }
                                    .testTag("pdf_select_next_page_pill")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.pdf_select_next_page),
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 14.sp
                                        ),
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        if (pageCount > 1 && normalizedEndPage < (normalizedStartPage + MAX_SELECTION_PAGES - 1).coerceAtMost(pageCount - 1)) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xE82A2A2E),
                                shadowElevation = 6.dp,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        val maxEnd = (normalizedStartPage + MAX_SELECTION_PAGES - 1)
                                            .coerceAtMost(pageCount - 1)
                                        selStartPage = normalizedStartPage
                                        selStartFrac = 0f
                                        selEndPage = maxEnd
                                        selEndFrac = 1f
                                        scope.launch { listState.animateScrollToItem(maxEnd) }
                                    }
                                    .testTag("pdf_select_maximum_pill")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.pdf_select_maximum),
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 14.sp
                                        ),
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .heightIn(min = 50.dp)
                                .clip(CircleShape)
                                .background(glassPillBrush)
                                .clickable(enabled = !isStitching) { generateFromSelection() }
                                .padding(horizontal = 24.dp, vertical = 13.dp)
                                .testTag("pdf_generate_summary_pill")
                        ) {
                            if (isStitching) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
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
                } else if (cropMode && cropMetrics != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 16.dp)
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .background(glassPillBrush)
                            .clickable(onClick = ::triggerRectCropOcr)
                            .padding(horizontal = 22.dp, vertical = 12.dp)
                            .testTag("pdf_extract_crop_pill")
                    ) {
                        Text(
                            text = stringResource(R.string.pdf_generate_summary),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                    }
                }
            }
        }
    }

    // Page Sorter Thumbnail Grid Dialog
    if (showPageSorter) {
        AlertDialog(
            onDismissRequest = { showPageSorter = false },
            containerColor = SamsungMenuBg,
            title = { Text(stringResource(R.string.menu_page_sorter), color = Color.White) },
            text = {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 360.dp)
                ) {
                    items(pageCount) { idx ->
                        val bmp = pageBitmaps[idx]
                        val isCurrent = idx == visiblePageIndex
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                if (isCurrent) 2.dp else 1.dp,
                                if (isCurrent) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.2f)
                            ),
                            modifier = Modifier
                                .aspectRatio(0.72f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    showPageSorter = false
                                    scope.launch { listState.animateScrollToItem(idx) }
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Page ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp))
                                }
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.Black.copy(alpha = 0.7f),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(4.dp)
                                ) {
                                    Text(
                                        text = "${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPageSorter = false }) {
                    Text(stringResource(R.string.btn_cancel), color = Color.White)
                }
            }
        )
    }

    // Page Settings Dialog
    if (showPageSettings) {
        AlertDialog(
            onDismissRequest = { showPageSettings = false },
            containerColor = SamsungMenuBg,
            title = { Text(stringResource(R.string.menu_page_settings), color = Color.White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = attachment.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White
                    )
                    Text(
                        text = stringResource(R.string.pdf_page_indicator, visiblePageIndex + 1, pageCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                    Text(
                        text = "Zoom: ${(zoomScale * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    resetZoom()
                    showPageSettings = false
                }) {
                    Text(stringResource(R.string.pdf_zoom_fit), color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPageSettings = false }) {
                    Text(stringResource(R.string.btn_cancel), color = Color.White)
                }
            }
        )
    }
}

/** Shared Samsung Notes–style + Insert Menu content used in both Editor and PDF Viewer. */
@Composable
internal fun SamsungInsertMenuContent(
    onDismiss: () -> Unit,
    onPickPdf: () -> Unit,
    onPickImage: () -> Unit,
    onCaptureCamera: () -> Unit,
    onOpenDrawing: () -> Unit,
    onInsertSticky: (() -> Unit)?,
    onInsertTable: (() -> Unit)?
) {
    DropdownMenuItem(
        text = { Text(stringResource(R.string.editor_attach_pdf), color = Color.White) },
        leadingIcon = {
            Icon(
                painter = painterResource(id = R.drawable.ic_pdf),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        },
        onClick = {
            onDismiss()
            onPickPdf()
        }
    )
    HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
    DropdownMenuItem(
        text = { Text(stringResource(R.string.editor_attach_image), color = Color.White) },
        leadingIcon = {
            Icon(
                painter = painterResource(id = R.drawable.ic_add_photo),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        },
        onClick = {
            onDismiss()
            onPickImage()
        }
    )
    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_insert_camera), color = Color.White) },
        leadingIcon = {
            Icon(
                painter = painterResource(id = R.drawable.ic_camera),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        },
        onClick = {
            onDismiss()
            onCaptureCamera()
        }
    )
    DropdownMenuItem(
        text = { Text(stringResource(R.string.menu_insert_drawing), color = Color.White) },
        leadingIcon = {
            Icon(
                painter = painterResource(id = R.drawable.ic_draw),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        },
        onClick = {
            onDismiss()
            onOpenDrawing()
        }
    )
    if (onInsertSticky != null) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.menu_insert_sticky), color = Color.White) },
            leadingIcon = {
                Icon(
                    painter = painterResource(id = R.drawable.ic_sticky),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            },
            onClick = {
                onDismiss()
                onInsertSticky()
            }
        )
    }
    if (onInsertTable != null) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.menu_insert_table), color = Color.White) },
            leadingIcon = {
                Icon(
                    painter = painterResource(id = R.drawable.ic_table),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            },
            onClick = {
                onDismiss()
                onInsertTable()
            }
        )
    }
}

/** Shared Samsung Notes–style bottom quick-action row inside ⋮ Overflow Menu (Star, Share, Export, Delete). */
@Composable
internal fun OverflowBottomActionRow(
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onTogglePin) {
            Icon(
                painter = painterResource(id = R.drawable.ic_star),
                contentDescription = stringResource(R.string.editor_pin),
                tint = if (isPinned) BadgeAmber else Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(onClick = onShare) {
            Icon(
                painter = painterResource(id = R.drawable.ic_upload),
                contentDescription = stringResource(R.string.menu_share),
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(onClick = onExport) {
            Icon(
                painter = painterResource(id = R.drawable.ic_download),
                contentDescription = stringResource(R.string.menu_save_as),
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = stringResource(R.string.editor_move_to_bin),
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SelectionTeardropHandle(
    pointingUp: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(48.dp)
    ) {
        Canvas(modifier = Modifier.size(28.dp)) {
            val w = size.width
            val h = size.height
            val path = Path().apply {
                if (pointingUp) {
                    moveTo(w * 0.5f, 0f)
                    cubicTo(w * 0.1f, h * 0.45f, 0f, h * 0.72f, w * 0.5f, h)
                    cubicTo(w, h * 0.72f, w * 0.9f, h * 0.45f, w * 0.5f, 0f)
                } else {
                    moveTo(w * 0.5f, h)
                    cubicTo(w * 0.1f, h * 0.55f, 0f, h * 0.28f, w * 0.5f, 0f)
                    cubicTo(w, h * 0.28f, w * 0.9f, h * 0.55f, w * 0.5f, h)
                }
                close()
            }
            drawPath(path = path, color = SelectionHandleBlue)
        }
    }
}

private fun stitchSelectedPages(
    pageBitmaps: Map<Int, Bitmap>,
    startPage: Int,
    startFrac: Float,
    endPage: Int,
    endFrac: Float
): Bitmap? {
    data class Slice(val bitmap: Bitmap, val srcTop: Int, val srcBottom: Int)

    val slices = mutableListOf<Slice>()
    for (p in startPage..endPage) {
        val bmp = pageBitmaps[p] ?: continue
        val sF = if (p == startPage) startFrac.coerceIn(0f, 0.98f) else 0f
        val eF = if (p == endPage) endFrac.coerceIn((sF + 0.02f).coerceAtMost(1f), 1f) else 1f
        val top = (bmp.height * sF).toInt().coerceIn(0, bmp.height - 1)
        val bot = (bmp.height * eF).toInt().coerceIn(top + 1, bmp.height)
        slices.add(Slice(bmp, top, bot))
    }
    if (slices.isEmpty()) return null
    if (slices.size == 1) {
        val s = slices[0]
        return Bitmap.createBitmap(s.bitmap, 0, s.srcTop, s.bitmap.width, s.srcBottom - s.srcTop)
    }

    val targetWidth = min(1150, slices.maxOf { it.bitmap.width })
    val gap = 6
    val scaledHeights = slices.map { s ->
        val sliceH = s.srcBottom - s.srcTop
        val ratio = targetWidth.toFloat() / s.bitmap.width.coerceAtLeast(1)
        (sliceH * ratio).toInt().coerceAtLeast(1)
    }
    val rawTotalH = scaledHeights.sum() + gap * (slices.size - 1)
    val maxTotalH = 2800
    val finalScale = if (rawTotalH > maxTotalH) maxTotalH.toFloat() / rawTotalH else 1f
    val outW = (targetWidth * finalScale).toInt().coerceAtLeast(1)
    val outH = (rawTotalH * finalScale).toInt().coerceAtLeast(1)

    val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(out)
    canvas.drawColor(android.graphics.Color.WHITE)
    val paint = AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG)
    val dividerPaint = AndroidPaint().apply { color = android.graphics.Color.parseColor("#E0E0E4") }

    var curY = 0
    slices.forEachIndexed { idx, s ->
        val dstH = (scaledHeights[idx] * finalScale).toInt().coerceAtLeast(1)
        val srcRect = AndroidRect(0, s.srcTop, s.bitmap.width, s.srcBottom)
        val dstRect = AndroidRect(0, curY, outW, (curY + dstH).coerceAtMost(outH))
        canvas.drawBitmap(s.bitmap, srcRect, dstRect, paint)
        curY += dstH
        if (idx < slices.lastIndex && curY < outH) {
            val scaledGap = (gap * finalScale).toInt().coerceAtLeast(2)
            canvas.drawRect(0f, curY.toFloat(), outW.toFloat(), (curY + scaledGap).toFloat(), dividerPaint)
            curY += scaledGap
        }
    }
    return out
}

private data class CropPixelBounds(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
)

private fun computeCropBounds(
    source: Bitmap,
    viewW: Float,
    viewH: Float,
    p1: Offset,
    p2: Offset
): CropPixelBounds? {
    val bmpW = source.width.toFloat()
    val bmpH = source.height.toFloat()
    val scale = min(viewW / bmpW, viewH / bmpH)
    val fittedW = bmpW * scale
    val fittedH = bmpH * scale
    val offsetX = (viewW - fittedW) * 0.5f
    val offsetY = (viewH - fittedH) * 0.5f

    val rawLeft = ((min(p1.x, p2.x) - offsetX) / scale).toInt()
    val rawTop = ((min(p1.y, p2.y) - offsetY) / scale).toInt()
    val rawRight = ((max(p1.x, p2.x) - offsetX) / scale).toInt()
    val rawBottom = ((max(p1.y, p2.y) - offsetY) / scale).toInt()

    if (abs(rawRight - rawLeft) < 24 || abs(rawBottom - rawTop) < 24) return null

    val pad = (min(bmpW, bmpH) * 0.015f).toInt().coerceAtLeast(10)
    val left = (rawLeft - pad).coerceIn(0, source.width - 1)
    val top = (rawTop - pad).coerceIn(0, source.height - 1)
    val right = (rawRight + pad).coerceIn(left + 1, source.width)
    val bottom = (rawBottom + pad).coerceIn(top + 1, source.height)

    return CropPixelBounds(left = left, top = top, width = right - left, height = bottom - top)
}

package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.db.AttachmentEntity
import com.example.data.db.AttachmentType
import com.example.data.docs.DocumentFormatResolver
import com.example.data.docs.DocumentPayload
import com.example.data.docs.ExcelSheetData
import com.example.data.docs.OfficeDocumentParser
import com.example.data.docs.ParsedDocument
import com.example.data.docs.PowerPointSlideData
import com.example.data.docs.TargetConvertFormat
import com.example.data.docs.WordElement
import kotlinx.coroutines.launch
import java.io.File

private val WordAccent = Color(0xFF4A90E2)
private val ExcelAccent = Color(0xFF34C759)
private val PptAccent = Color(0xFFFF9F0A)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfficeWorkspaceScreen(
    attachment: AttachmentEntity,
    isPinned: Boolean = false,
    onBack: () -> Unit,
    onSummarizeText: (String) -> Unit,
    onConvertDocument: (TargetConvertFormat, ParsedDocument?) -> Unit,
    onTogglePin: () -> Unit = {},
    onShareText: (String) -> Unit = {},
    onExportJson: () -> Unit = {},
    onDeleteNote: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val docType = remember(attachment.type) {
        AttachmentType.entries.firstOrNull { it.name == attachment.type } ?: AttachmentType.WORD
    }
    val badgeColor = when (docType) {
        AttachmentType.WORD -> WordAccent
        AttachmentType.EXCEL -> ExcelAccent
        AttachmentType.POWERPOINT -> PptAccent
        else -> MaterialTheme.colorScheme.primary
    }
    val badgeText = when (docType) {
        AttachmentType.WORD -> stringResource(R.string.office_badge_word)
        AttachmentType.EXCEL -> stringResource(R.string.office_badge_excel)
        AttachmentType.POWERPOINT -> stringResource(R.string.office_badge_ppt)
        else -> stringResource(R.string.office_badge_txt)
    }

    var parsedDoc by remember(attachment.id) { mutableStateOf<ParsedDocument?>(null) }
    var isLoading by remember(attachment.id) { mutableStateOf(true) }
    var loadError by remember(attachment.id) { mutableStateOf(false) }

    var overflowOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var fullScreen by remember { mutableStateOf(false) }
    var activeSheetIndex by remember(attachment.id) { mutableIntStateOf(0) }
    var activeSlideIndex by remember(attachment.id) { mutableIntStateOf(0) }
    var selectedCellText by remember { mutableStateOf<String?>(null) }

    val cellCopiedMsg = stringResource(R.string.office_cell_copied)

    BackHandler(enabled = fullScreen || searchOpen) {
        when {
            fullScreen -> fullScreen = false
            searchOpen -> {
                searchOpen = false
                searchQuery = ""
            }
        }
    }

    LaunchedEffect(attachment.id) {
        isLoading = true
        loadError = false
        runCatching {
            OfficeDocumentParser.parse(File(attachment.localPath), attachment.displayName, docType)
        }.onSuccess {
            parsedDoc = it
            isLoading = false
        }.onFailure {
            loadError = true
            isLoading = false
        }
    }

    val isRtl = remember(parsedDoc) {
        val sample = parsedDoc?.plainText.orEmpty().take(500)
        DocumentFormatResolver.containsArabic(sample)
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
                            onClick = onBack,
                            modifier = Modifier.testTag("office_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = badgeColor.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = badgeColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = attachment.displayName,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { searchOpen = !searchOpen },
                            modifier = Modifier.testTag("office_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.menu_search),
                                tint = if (searchOpen) badgeColor else MaterialTheme.colorScheme.onBackground
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { overflowOpen = true },
                                modifier = Modifier.testTag("office_overflow_button")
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
                                    text = { Text(stringResource(R.string.menu_full_screen), color = Color.White) },
                                    onClick = {
                                        overflowOpen = false
                                        fullScreen = true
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
                                    text = { Text(stringResource(R.string.menu_convert_to_pdf), color = Color.White) },
                                    onClick = {
                                        overflowOpen = false
                                        onConvertDocument(TargetConvertFormat.PDF, parsedDoc)
                                    }
                                )
                                if (docType != AttachmentType.WORD) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_convert_to_word), color = Color.White) },
                                        onClick = {
                                            overflowOpen = false
                                            onConvertDocument(TargetConvertFormat.WORD, parsedDoc)
                                        }
                                    )
                                }
                                if (docType != AttachmentType.POWERPOINT) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_convert_to_ppt), color = Color.White) },
                                        onClick = {
                                            overflowOpen = false
                                            onConvertDocument(TargetConvertFormat.POWERPOINT, parsedDoc)
                                        }
                                    )
                                }
                                if (docType != AttachmentType.EXCEL) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_convert_to_excel), color = Color.White) },
                                        onClick = {
                                            overflowOpen = false
                                            onConvertDocument(TargetConvertFormat.EXCEL, parsedDoc)
                                        }
                                    )
                                }
                                HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                                OverflowBottomActionRow(
                                    isPinned = isPinned,
                                    onTogglePin = {
                                        overflowOpen = false
                                        onTogglePin()
                                    },
                                    onShare = {
                                        overflowOpen = false
                                        onShareText(parsedDoc?.plainText.orEmpty())
                                    },
                                    onExport = {
                                        overflowOpen = false
                                        onExportJson()
                                    },
                                    onDelete = {
                                        overflowOpen = false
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
                    AnimatedVisibility(visible = !selectedCellText.isNullOrBlank()) {
                        Surface(
                            color = SamsungMenuBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = selectedCellText.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        val txt = selectedCellText.orEmpty()
                                        val cm = context.getSystemService(ClipboardManager::class.java)
                                        cm?.setPrimaryClip(ClipData.newPlainText("Cell", txt))
                                        onShowMessage(cellCopiedMsg)
                                    }
                                ) {
                                    Text(stringResource(R.string.ai_btn_copy), color = badgeColor)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val statusLabel = when (val payload = parsedDoc?.payload) {
                            is DocumentPayload.Excel -> {
                                val sheet = payload.sheets.getOrNull(activeSheetIndex)
                                "${sheet?.name.orEmpty()} · ${sheet?.rows?.size ?: 0}r"
                            }
                            is DocumentPayload.PowerPoint -> stringResource(
                                R.string.office_slide_indicator,
                                activeSlideIndex + 1,
                                payload.slides.size.coerceAtLeast(1)
                            )
                            is DocumentPayload.Word -> "${payload.elements.size} blocks"
                            null -> ""
                        }

                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        IconButton(
                            onClick = {
                                val text = parsedDoc?.plainText.orEmpty()
                                if (text.isNotBlank()) onSummarizeText(text)
                            },
                            enabled = !parsedDoc?.plainText.isNullOrBlank(),
                            modifier = Modifier.testTag("office_ai_summarize_button")
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_sparkle),
                                contentDescription = stringResource(R.string.cd_ai_sparkle),
                                tint = MaterialTheme.colorScheme.onBackground,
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
        ) {
            when {
                isLoading -> Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = badgeColor)
                    Text(
                        text = stringResource(R.string.office_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                loadError || parsedDoc == null -> Text(
                    text = stringResource(R.string.office_error_open),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                )

                else -> {
                    val doc = parsedDoc!!
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Inline Search bar
                        AnimatedVisibility(visible = searchOpen && !fullScreen) {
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
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
                                        cursorBrush = SolidColor(badgeColor),
                                        decorationBox = { inner ->
                                            Box(modifier = Modifier.fillMaxWidth()) {
                                                if (searchQuery.isEmpty()) {
                                                    Text(
                                                        text = stringResource(R.string.office_search_hint),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = Color.White.copy(alpha = 0.5f)
                                                    )
                                                }
                                                inner()
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("office_search_input")
                                    )
                                    IconButton(
                                        onClick = {
                                            searchOpen = false
                                            searchQuery = ""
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

                        // Legacy binary format transparency banner (.doc / .xls / .ppt)
                        val legacyExt = doc.legacyExtensionWarning
                        if (!legacyExt.isNullOrBlank() && !fullScreen) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = PptAccent.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, PptAccent.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Warning,
                                        contentDescription = null,
                                        tint = PptAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.office_legacy_warning, legacyExt.uppercase()),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = {
                                            if (doc.plainText.isNotBlank()) onSummarizeText(doc.plainText)
                                        }
                                    ) {
                                        Text(
                                            text = stringResource(R.string.office_ai_cleanup),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = PptAccent
                                        )
                                    }
                                }
                            }
                        }

                        // Format-specific interactive body
                        when (val payload = doc.payload) {
                            is DocumentPayload.Word -> WordDocumentReader(
                                elements = payload.elements,
                                isRtl = isRtl,
                                searchQuery = searchQuery,
                                accentColor = badgeColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                            is DocumentPayload.Excel -> ExcelSpreadsheetViewer(
                                sheets = payload.sheets,
                                activeSheetIndex = activeSheetIndex,
                                onSelectSheet = { activeSheetIndex = it },
                                searchQuery = searchQuery,
                                accentColor = badgeColor,
                                onCellTap = { value -> selectedCellText = value },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                            is DocumentPayload.PowerPoint -> PowerPointSlideDeckViewer(
                                slides = payload.slides,
                                isRtl = isRtl,
                                searchQuery = searchQuery,
                                accentColor = badgeColor,
                                onSlideChanged = { activeSlideIndex = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        }
                    }
                }
            }

            // Full-screen exit pill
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
        }
    }
}

@Composable
private fun WordDocumentReader(
    elements: List<WordElement>,
    isRtl: Boolean,
    searchQuery: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val q = searchQuery.trim()
    CompositionLocalProvider(LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        SelectionContainer(modifier = modifier) {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(elements) { _, el ->
                    when (el) {
                        is WordElement.Paragraph -> {
                            val matches = q.isNotEmpty() && el.text.contains(q, ignoreCase = true)
                            val bgMod = if (matches) {
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(accentColor.copy(alpha = 0.22f))
                                    .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            } else {
                                Modifier.fillMaxWidth()
                            }
                            Row(modifier = bgMod, verticalAlignment = Alignment.Top) {
                                if (el.isBullet) {
                                    Text(
                                        text = "•",
                                        color = accentColor,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(end = 10.dp, top = 2.dp)
                                    )
                                }
                                Text(
                                    text = el.text,
                                    style = when (el.headingLevel) {
                                        1 -> MaterialTheme.typography.headlineSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            lineHeight = 32.sp
                                        )
                                        2 -> MaterialTheme.typography.titleLarge.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            lineHeight = 28.sp
                                        )
                                        3 -> MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        else -> MaterialTheme.typography.bodyLarge.copy(
                                            lineHeight = 26.sp,
                                            fontWeight = if (el.isBold) FontWeight.Bold else FontWeight.Normal,
                                            fontStyle = if (el.isItalic) FontStyle.Italic else FontStyle.Normal
                                        )
                                    },
                                    color = if (el.headingLevel == 1) Color.White
                                    else MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        is WordElement.Table -> {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF17171A),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    el.rows.forEachIndexed { rIdx, row ->
                                        Row(
                                            modifier = Modifier.background(
                                                if (rIdx == 0) accentColor.copy(alpha = 0.16f)
                                                else if (rIdx % 2 == 1) Color.White.copy(alpha = 0.03f)
                                                else Color.Transparent
                                            )
                                        ) {
                                            row.forEach { cell ->
                                                Text(
                                                    text = cell,
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        fontWeight = if (rIdx == 0) FontWeight.SemiBold else FontWeight.Normal
                                                    ),
                                                    color = MaterialTheme.colorScheme.onBackground,
                                                    modifier = Modifier
                                                        .width(128.dp)
                                                        .border(0.5.dp, Color.White.copy(alpha = 0.1f))
                                                        .padding(horizontal = 10.dp, vertical = 8.dp)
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
        }
    }
}

@Composable
private fun ExcelSpreadsheetViewer(
    sheets: List<ExcelSheetData>,
    activeSheetIndex: Int,
    onSelectSheet: (Int) -> Unit,
    searchQuery: String,
    accentColor: Color,
    onCellTap: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeSheet = sheets.getOrNull(activeSheetIndex) ?: return
    val maxCols = remember(activeSheet) {
        activeSheet.rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
    }
    val q = searchQuery.trim()
    val horizScroll = rememberScrollState()
    val vertScroll = rememberScrollState()

    Column(modifier = modifier) {
        if (sheets.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(sheets) { idx, sheet ->
                    FilterChip(
                        selected = idx == activeSheetIndex,
                        onClick = { onSelectSheet(idx) },
                        label = { Text(sheet.name, maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }

        if (activeSheet.rows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.office_sheet_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(horizScroll)
                    .verticalScroll(vertScroll)
                    .padding(bottom = 16.dp)
            ) {
                // Header row (A, B, C...)
                Row(modifier = Modifier.background(Color(0xFF1F1F24))) {
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(34.dp)
                            .border(0.5.dp, Color.White.copy(alpha = 0.14f))
                    )
                    for (c in 0 until maxCols) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .width(116.dp)
                                .height(34.dp)
                                .border(0.5.dp, Color.White.copy(alpha = 0.14f))
                        ) {
                            Text(
                                text = colLetter(c),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = accentColor
                            )
                        }
                    }
                }

                // Data rows
                activeSheet.rows.forEachIndexed { rIdx, row ->
                    val isHeaderRow = rIdx == 0
                    Row(
                        modifier = Modifier.background(
                            when {
                                isHeaderRow -> accentColor.copy(alpha = 0.13f)
                                rIdx % 2 == 0 -> Color(0xFF121215)
                                else -> Color(0xFF0A0A0C)
                            }
                        )
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .width(44.dp)
                                .heightIn(min = 38.dp)
                                .background(Color(0xFF1A1A1E))
                                .border(0.5.dp, Color.White.copy(alpha = 0.12f))
                        ) {
                            Text(
                                text = "${rIdx + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.6f)
                            )
                        }

                        for (c in 0 until maxCols) {
                            val cellVal = row.getOrNull(c).orEmpty()
                            val matched = q.isNotEmpty() && cellVal.contains(q, ignoreCase = true)
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .width(116.dp)
                                    .heightIn(min = 38.dp)
                                    .background(if (matched) accentColor.copy(alpha = 0.3f) else Color.Transparent)
                                    .border(0.5.dp, Color.White.copy(alpha = 0.1f))
                                    .clickable { if (cellVal.isNotBlank()) onCellTap(cellVal) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = cellVal,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = if (isHeaderRow) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = Color.White.copy(alpha = if (isHeaderRow) 0.96f else 0.85f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PowerPointSlideDeckViewer(
    slides: List<PowerPointSlideData>,
    isRtl: Boolean,
    searchQuery: String,
    accentColor: Color,
    onSlideChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(pageCount = { slides.size.coerceAtLeast(1) })
    val scope = rememberCoroutineScope()
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }
    val q = searchQuery.trim()

    LaunchedEffect(pagerState.currentPage) {
        zoomScale = 1f
        panOffset = Offset.Zero
        onSlideChanged(pagerState.currentPage)
    }

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .onSizeChanged { cardSize = it }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (zoomScale > 1.05f) {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            } else {
                                zoomScale = 1.9f
                            }
                        }
                    )
                }
                .pointerInput(cardSize) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val count = event.changes.count { it.pressed }
                            if (count >= 2) {
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val next = (zoomScale * zoom).coerceIn(1f, 3f)
                                val maxX = (cardSize.width * (next - 1f)) * 0.5f
                                val maxY = (cardSize.height * (next - 1f)) * 0.5f
                                zoomScale = next
                                panOffset = if (next <= 1.01f) Offset.Zero else Offset(
                                    (panOffset.x + pan.x).coerceIn(-maxX, maxX),
                                    (panOffset.y + pan.y).coerceIn(-maxY, maxY)
                                )
                                event.changes.forEach { it.consume() }
                            } else if (count == 1 && zoomScale > 1.05f) {
                                val pan = event.calculatePan()
                                if (pan.getDistance() > 2f) {
                                    val maxX = (cardSize.width * (zoomScale - 1f)) * 0.5f
                                    val maxY = (cardSize.height * (zoomScale - 1f)) * 0.5f
                                    panOffset = Offset(
                                        (panOffset.x + pan.x).coerceIn(-maxX, maxX),
                                        (panOffset.y + pan.y).coerceIn(-maxY, maxY)
                                    )
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = zoomScale <= 1.05f,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                pageSpacing = 12.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = panOffset.x
                        translationY = panOffset.y
                    }
            ) { page ->
                val slide = slides.getOrNull(page) ?: return@HorizontalPager
                val firstSlideBmp = remember(slide.index, slide.imageBytesList) {
                    slide.imageBytesList.firstOrNull()?.let { bytes ->
                        runCatching {
                            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                        }.getOrNull()
                    }
                }
                CompositionLocalProvider(LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color(0xFF1A1A20),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 240.dp)
                        ) {
                            SelectionContainer {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (firstSlideBmp != null) {
                                        Image(
                                            bitmap = firstSlideBmp.asImageBitmap(),
                                            contentDescription = slide.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 140.dp, max = 230.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = slide.title,
                                            style = MaterialTheme.typography.titleLarge.copy(
                                                fontWeight = FontWeight.Bold,
                                                lineHeight = 26.sp
                                            ),
                                            color = accentColor,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "${slide.index}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.45f)
                                        )
                                    }
                                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                                    slide.bodyLines.forEach { line ->
                                        val match = q.isNotEmpty() && line.contains(q, ignoreCase = true)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(
                                                    if (match) Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(accentColor.copy(alpha = 0.25f))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    else Modifier
                                                ),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Text("• ", color = accentColor, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = line,
                                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                                color = Color.White.copy(alpha = 0.9f),
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                    if (slide.tableRows.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState())
                                        ) {
                                            slide.tableRows.forEach { row ->
                                                Row {
                                                    row.forEach { cell ->
                                                        Text(
                                                            text = cell,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = Color.White.copy(alpha = 0.85f),
                                                            modifier = Modifier
                                                                .width(96.dp)
                                                                .border(0.5.dp, Color.White.copy(alpha = 0.14f))
                                                                .padding(6.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (slide.speakerNotes.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF141418),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = stringResource(R.string.office_speaker_notes),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = accentColor
                                    )
                                    Text(
                                        text = slide.speakerNotes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.72f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Slide thumbnail jump strip
        if (slides.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(slides) { idx, slide ->
                    val selected = idx == pagerState.currentPage
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) accentColor.copy(alpha = 0.22f) else Color(0xFF18181C),
                        border = BorderStroke(
                            if (selected) 1.5.dp else 1.dp,
                            if (selected) accentColor else Color.White.copy(alpha = 0.12f)
                        ),
                        modifier = Modifier
                            .width(74.dp)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                scope.launch { pagerState.animateScrollToPage(idx) }
                            }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) accentColor else Color.White
                            )
                            Text(
                                text = slide.title,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = Color.White.copy(alpha = 0.65f),
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun colLetter(index: Int): String {
    var n = index + 1
    val sb = StringBuilder()
    while (n > 0) {
        val rem = (n - 1) % 26
        sb.append(('A' + rem))
        n = (n - 1) / 26
    }
    return sb.reverse().toString()
}

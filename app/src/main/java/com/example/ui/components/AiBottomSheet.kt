package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.AiActionType
import com.example.ai.AiSheetResult
import com.example.ai.AiSheetState
import com.example.ai.AiSourceKind
import com.example.ai.CreativeStudioMode
import com.example.ai.OcrConfidence
import com.example.ai.SummaryLength
import com.example.ui.theme.BadgeAmber
import com.example.ui.theme.BadgeGreen
import com.example.ui.theme.BadgeRed
import com.example.ui.theme.GalaxyGlassEnd
import com.example.ui.theme.GalaxyGlassMid
import com.example.ui.theme.GalaxyGlassStart
import kotlinx.coroutines.launch

/**
 * Compact Samsung Galaxy AI–style overlay:
 * - In [AiSheetState.Menu], floats as a sleek frosted translucent popup card above the bottom toolbar
 *   with the exact 5 compact actions (Auto format, Summarise, Spelling and grammar, Translate, Creative studio).
 * - In Loading / Streaming / Success / Error states, renders a compact anchored card at the bottom.
 */
@Composable
fun AiBottomSheet(
    state: AiSheetState,
    onDismiss: () -> Unit,
    onRunTextAction: (AiActionType, SummaryLength, CreativeStudioMode) -> Unit,
    onCancel: () -> Unit,
    onCopy: (String) -> Unit,
    onReplace: (String) -> Unit,
    onAddToNote: (String) -> Unit,
    onTranslateResult: (String) -> Unit,
    onResummarise: (String, SummaryLength) -> Unit = { _, _ -> },
    onReOcrRegion: (AiSheetResult) -> Unit,
    onRetryLastCrop: (android.graphics.Bitmap, String?) -> Unit
) {
    var showCreativePicker by remember { mutableStateOf(false) }

    BackHandler(onBack = onDismiss)

    val glassBrush = remember {
        Brush.linearGradient(
            listOf(
                GalaxyGlassStart.copy(alpha = 0.88f),
                GalaxyGlassMid.copy(alpha = 0.86f),
                GalaxyGlassEnd.copy(alpha = 0.88f)
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .navigationBarsPadding()
    ) {
        if (state is AiSheetState.Menu) {
            // Compact Floating Frosted Menu anchored above bottom-end Sparkles icon
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 66.dp)
                    .widthIn(min = 236.dp, max = 272.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(glassBrush)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(vertical = 8.dp)
                    .testTag("galaxy_ai_floating_menu")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    CompactAiMenuRow(
                        label = stringResource(R.string.ai_action_auto_format),
                        iconRes = R.drawable.ic_format_text,
                        testTag = "ai_action_auto_format",
                        onClick = {
                            onRunTextAction(
                                AiActionType.AUTO_FORMAT,
                                SummaryLength.STANDARD,
                                CreativeStudioMode.FLASHCARDS
                            )
                        }
                    )
                    CompactAiMenuRow(
                        label = stringResource(R.string.ai_action_summarise),
                        iconRes = R.drawable.ic_notes,
                        testTag = "ai_action_summarise",
                        onClick = {
                            onRunTextAction(
                                AiActionType.SUMMARISE,
                                SummaryLength.STANDARD,
                                CreativeStudioMode.FLASHCARDS
                            )
                        }
                    )
                    CompactAiMenuRow(
                        label = stringResource(R.string.ai_action_spelling),
                        iconRes = R.drawable.ic_spelling,
                        testTag = "ai_action_spelling",
                        onClick = {
                            onRunTextAction(
                                AiActionType.SPELLING,
                                SummaryLength.STANDARD,
                                CreativeStudioMode.FLASHCARDS
                            )
                        }
                    )
                    CompactAiMenuRow(
                        label = stringResource(R.string.ai_action_translate),
                        iconRes = R.drawable.ic_translate,
                        testTag = "ai_action_translate",
                        onClick = {
                            onRunTextAction(
                                AiActionType.TRANSLATE,
                                SummaryLength.STANDARD,
                                CreativeStudioMode.FLASHCARDS
                            )
                        }
                    )
                    CompactAiMenuRow(
                        label = stringResource(R.string.ai_action_creative),
                        iconRes = R.drawable.ic_studio,
                        testTag = "ai_action_creative",
                        onClick = { showCreativePicker = !showCreativePicker }
                    )

                    if (showCreativePicker) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MiniGlassChip(
                                label = stringResource(R.string.ai_studio_flashcards),
                                onClick = {
                                    onRunTextAction(
                                        AiActionType.CREATIVE_STUDIO,
                                        SummaryLength.STANDARD,
                                        CreativeStudioMode.FLASHCARDS
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                            MiniGlassChip(
                                label = stringResource(R.string.ai_studio_quiz),
                                onClick = {
                                    onRunTextAction(
                                        AiActionType.CREATIVE_STUDIO,
                                        SummaryLength.STANDARD,
                                        CreativeStudioMode.QUIZ
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                            MiniGlassChip(
                                label = stringResource(R.string.ai_studio_takeaways),
                                onClick = {
                                    onRunTextAction(
                                        AiActionType.CREATIVE_STUDIO,
                                        SummaryLength.STANDARD,
                                        CreativeStudioMode.TAKEAWAYS
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        } else {
            // Compact Result / Streaming / Loading Card docked near bottom
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (state) {
                        is AiSheetState.Loading -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.2.dp,
                                    color = GalaxyGlassMid
                                )
                                Text(
                                    text = stringResource(R.string.ai_loading_elapsed, state.elapsedSeconds),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = onCancel,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("ai_cancel_button")
                                ) {
                                    Text(stringResource(R.string.btn_cancel))
                                }
                            }
                        }

                        is AiSheetState.Streaming -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = GalaxyGlassMid
                                )
                                Text(
                                    text = "${stringResource(R.string.ai_streaming_label)} (${state.elapsedSeconds}s)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = onCancel,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(stringResource(R.string.btn_cancel))
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 72.dp, max = 240.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .verticalScroll(rememberScrollState())
                                        .padding(14.dp)
                                ) {
                                    Text(
                                        text = state.partialText,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        is AiSheetState.Error -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                if (state.lastCropBitmap != null) {
                                    FilledTonalButton(
                                        onClick = { onRetryLastCrop(state.lastCropBitmap, state.lastHintText) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.ai_btn_re_ocr))
                                    }
                                }
                                TextButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(stringResource(R.string.btn_cancel))
                                }
                            }
                        }

                        is AiSheetState.Success -> {
                            val result = state.result
                            val pagerState = rememberPagerState(pageCount = { 2 })
                            val scope = rememberCoroutineScope()
                            val activeText = if (pagerState.currentPage == 0) result.summaryText else result.originalText

                            val isReplaceAllowed = result.originalText.isNotBlank() &&
                                result.confidence != OcrConfidence.LOW &&
                                activeText.isNotBlank()

                            // Compact badges row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_sparkle),
                                    contentDescription = null,
                                    tint = GalaxyGlassMid,
                                    modifier = Modifier.size(16.dp)
                                )
                                val sourceLabel = if (result.sourceKind == AiSourceKind.VISION_OCR) {
                                    stringResource(R.string.ai_source_vision_ocr)
                                } else {
                                    stringResource(R.string.ai_source_text_selection)
                                }
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = GalaxyGlassStart.copy(alpha = 0.22f)
                                ) {
                                    Text(
                                        text = sourceLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                                if (result.sourceKind == AiSourceKind.VISION_OCR) {
                                    val (confColor, confLabel) = when (result.confidence) {
                                        OcrConfidence.HIGH -> BadgeGreen to R.string.ai_confidence_high
                                        OcrConfidence.MEDIUM -> BadgeAmber to R.string.ai_confidence_medium
                                        OcrConfidence.LOW -> BadgeRed to R.string.ai_confidence_low
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = confColor.copy(alpha = 0.18f)
                                    ) {
                                        Text(
                                            text = stringResource(confLabel),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = confColor,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                Text(
                                    text = "${"%.1f".format(result.elapsedMs / 1000f)}s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            // Tab switcher
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.ai_tab_summary),
                                        fontWeight = if (pagerState.currentPage == 0) FontWeight.Bold else FontWeight.Normal,
                                        color = if (pagerState.currentPage == 0) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                TextButton(
                                    onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.ai_tab_original),
                                        fontWeight = if (pagerState.currentPage == 1) FontWeight.Bold else FontWeight.Normal,
                                        color = if (pagerState.currentPage == 1) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxWidth()
                            ) { page ->
                                val text = if (page == 0) result.summaryText else result.originalText
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 96.dp, max = 230.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .verticalScroll(rememberScrollState())
                                            .padding(14.dp)
                                    ) {
                                        SelectionContainer {
                                            Text(
                                                text = text,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    lineHeight = 22.sp
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }

                            // Quick Brief / Standard / Detailed smart summary switcher (operates directly on extracted text!)
                            if ((result.action == AiActionType.SUMMARISE || result.action == AiActionType.VISION_OCR) &&
                                result.originalText.isNotBlank() &&
                                pagerState.currentPage == 0
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FilterChip(
                                        selected = false,
                                        onClick = { onResummarise(result.originalText, SummaryLength.BRIEF) },
                                        label = { Text(stringResource(R.string.ai_summary_brief)) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("ai_brief_summary_chip")
                                    )
                                    FilterChip(
                                        selected = false,
                                        onClick = { onResummarise(result.originalText, SummaryLength.STANDARD) },
                                        label = { Text(stringResource(R.string.ai_summary_standard)) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("ai_standard_summary_chip")
                                    )
                                    FilterChip(
                                        selected = false,
                                        onClick = { onResummarise(result.originalText, SummaryLength.DETAILED) },
                                        label = { Text(stringResource(R.string.ai_summary_detailed)) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("ai_detailed_summary_chip")
                                    )
                                }
                            }

                            // Two-dot indicator
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                repeat(2) { idx ->
                                    val selected = pagerState.currentPage == idx
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 4.dp)
                                            .size(if (selected) 7.dp else 5.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (selected) MaterialTheme.colorScheme.onSurface
                                                else MaterialTheme.colorScheme.outline
                                            )
                                    )
                                }
                            }

                            if (!isReplaceAllowed && result.sourceKind == AiSourceKind.VISION_OCR &&
                                result.confidence == OcrConfidence.LOW
                            ) {
                                Text(
                                    text = stringResource(R.string.ai_low_confidence_guard),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BadgeRed
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { onCopy(activeText) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("ai_copy_button")
                                ) {
                                    Text(stringResource(R.string.ai_btn_copy), maxLines = 1)
                                }
                                FilledTonalButton(
                                    onClick = { onReplace(activeText) },
                                    enabled = isReplaceAllowed,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("ai_replace_button")
                                ) {
                                    Text(stringResource(R.string.ai_btn_replace), maxLines = 1)
                                }
                                Button(
                                    onClick = { onAddToNote(activeText) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("ai_add_to_note_button")
                                ) {
                                    Text(stringResource(R.string.ai_btn_add_to), maxLines = 1)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onTranslateResult(activeText) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_translate),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.ai_btn_translate))
                                }
                                if (result.lastCropBitmap != null) {
                                    OutlinedButton(
                                        onClick = { onReOcrRegion(result) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("ai_re_ocr_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.ai_btn_re_ocr))
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            Text(
                                text = stringResource(R.string.ai_footer_notice),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AiSheetState.Menu -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactAiMenuRow(
    label: String,
    iconRes: Int,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp
            ),
            color = Color.White,
            maxLines = 1
        )
    }
}

@Composable
private fun MiniGlassChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.18f),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1
            )
        }
    }
}

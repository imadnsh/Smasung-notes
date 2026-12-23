package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.InkPoint
import com.example.data.db.InkStroke
import com.example.data.db.InkTool
import kotlin.math.hypot

private val INK_PALETTE = listOf(
    0xFFF4F4F6L,
    0xFFFF5B5BL,
    0xFFF5A623L,
    0xFF38C172L,
    0xFF7C8CFFL,
    0xFF2EC4B6L
)

private enum class ActiveInkMode {
    FOUNTAIN,
    MARKER,
    ERASER
}

private enum class PaperTemplate {
    PLAIN,
    RULED,
    DOTS,
    GRID
}

@Composable
fun InkThumbnail(
    strokes: List<InkStroke>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        for (stroke in strokes) {
            if (stroke.points.isEmpty()) continue
            val path = Path()
            val first = stroke.points.first()
            path.moveTo(first.x * w, first.y * h)
            for (i in 1 until stroke.points.size) {
                val prev = stroke.points[i - 1]
                val curr = stroke.points[i]
                val midX = (prev.x + curr.x) * 0.5f * w
                val midY = (prev.y + curr.y) * 0.5f * h
                path.quadraticTo(prev.x * w, prev.y * h, midX, midY)
            }
            val last = stroke.points.last()
            path.lineTo(last.x * w, last.y * h)

            drawPath(
                path = path,
                color = Color(stroke.colorArgb.toInt()).copy(alpha = stroke.alpha),
                style = Stroke(
                    width = (stroke.strokeWidth * 0.45f).coerceAtLeast(1.8f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}

@Composable
fun InkCanvasWorkspace(
    strokes: List<InkStroke>,
    onStrokesChanged: (List<InkStroke>) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    var mode by remember { mutableStateOf(ActiveInkMode.FOUNTAIN) }
    var paper by remember { mutableStateOf(PaperTemplate.RULED) }
    var selectedColor by remember { mutableLongStateOf(INK_PALETTE[1]) }
    var strokeWidth by remember { mutableFloatStateOf(7f) }
    val activePoints = remember { mutableStateListOf<InkPoint>() }
    val undoneStrokes = remember { mutableStateListOf<InkStroke>() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Template & Stroke Count Top Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                PaperTemplate.PLAIN to R.string.ink_template_plain,
                PaperTemplate.RULED to R.string.ink_template_ruled,
                PaperTemplate.DOTS to R.string.ink_template_dots,
                PaperTemplate.GRID to R.string.ink_template_grid
            ).forEach { (tpl, labelRes) ->
                FilterChip(
                    selected = paper == tpl,
                    onClick = { paper = tpl },
                    label = { Text(stringResource(labelRes)) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = stringResource(R.string.meta_strokes, strokes.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        // Ink Drawing Surface
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = MaterialTheme.shapes.large
                )
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("ink_drawing_canvas")
                    .pointerInput(mode, selectedColor, strokeWidth, strokes) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val w = size.width.coerceAtLeast(1).toFloat()
                            val h = size.height.coerceAtLeast(1).toFloat()

                            fun eraseNear(pos: Offset) {
                                val nx = (pos.x / w).coerceIn(0f, 1f)
                                val ny = (pos.y / h).coerceIn(0f, 1f)
                                val threshold = 0.055f
                                val remaining = strokes.filterNot { stroke ->
                                    stroke.points.any { pt ->
                                        hypot(pt.x - nx, pt.y - ny) <= threshold
                                    }
                                }
                                if (remaining.size != strokes.size) {
                                    onStrokesChanged(remaining)
                                }
                            }

                            if (mode == ActiveInkMode.ERASER) {
                                eraseNear(down.position)
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull() ?: break
                                    if (!change.pressed) break
                                    change.consume()
                                    eraseNear(change.position)
                                }
                            } else {
                                activePoints.clear()
                                val pressure = down.pressure.coerceIn(0.4f, 1.8f)
                                activePoints.add(
                                    InkPoint(
                                        x = (down.position.x / w).coerceIn(0f, 1f),
                                        y = (down.position.y / h).coerceIn(0f, 1f),
                                        pressure = pressure
                                    )
                                )
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull() ?: break
                                    if (!change.pressed) break
                                    change.consume()
                                    val nx = (change.position.x / w).coerceIn(0f, 1f)
                                    val ny = (change.position.y / h).coerceIn(0f, 1f)
                                    val last = activePoints.lastOrNull()
                                    if (last == null || hypot(nx - last.x, ny - last.y) > 0.004f) {
                                        activePoints.add(
                                            InkPoint(
                                                x = nx,
                                                y = ny,
                                                pressure = change.pressure.coerceIn(0.4f, 1.8f)
                                            )
                                        )
                                    }
                                }
                                if (activePoints.isNotEmpty()) {
                                    undoneStrokes.clear()
                                    val newStroke = InkStroke(
                                        tool = if (mode == ActiveInkMode.MARKER) InkTool.MARKER else InkTool.FOUNTAIN,
                                        colorArgb = selectedColor,
                                        strokeWidth = if (mode == ActiveInkMode.MARKER) strokeWidth * 2.2f else strokeWidth,
                                        alpha = if (mode == ActiveInkMode.MARKER) 0.48f else 1f,
                                        points = activePoints.toList()
                                    )
                                    activePoints.clear()
                                    onStrokesChanged(strokes + newStroke)
                                }
                            }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                val guideColor = Color(0xFF5A5A6A).copy(alpha = 0.25f)

                when (paper) {
                    PaperTemplate.PLAIN -> Unit
                    PaperTemplate.RULED -> {
                        val step = h / 14f
                        for (i in 1..13) {
                            drawLine(guideColor, Offset(0f, i * step), Offset(w, i * step), 1f)
                        }
                    }
                    PaperTemplate.DOTS -> {
                        val step = 42f
                        var y = step
                        while (y < h) {
                            var x = step
                            while (x < w) {
                                drawCircle(guideColor.copy(alpha = 0.45f), 2.2f, Offset(x, y))
                                x += step
                            }
                            y += step
                        }
                    }
                    PaperTemplate.GRID -> {
                        val step = 44f
                        var y = step
                        while (y < h) {
                            drawLine(guideColor, Offset(0f, y), Offset(w, y), 1f)
                            y += step
                        }
                        var x = step
                        while (x < w) {
                            drawLine(guideColor, Offset(x, 0f), Offset(x, h), 1f)
                            x += step
                        }
                    }
                }

                for (stroke in strokes) {
                    drawInkStroke(stroke, w, h)
                }

                if (activePoints.isNotEmpty()) {
                    drawInkStroke(
                        InkStroke(
                            tool = if (mode == ActiveInkMode.MARKER) InkTool.MARKER else InkTool.FOUNTAIN,
                            colorArgb = selectedColor,
                            strokeWidth = if (mode == ActiveInkMode.MARKER) strokeWidth * 2.2f else strokeWidth,
                            alpha = if (mode == ActiveInkMode.MARKER) 0.48f else 1f,
                            points = activePoints
                        ),
                        w,
                        h
                    )
                }
            }
        }

        // Ink Tool Controls Panel
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 4.dp,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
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
                        selected = mode == ActiveInkMode.FOUNTAIN,
                        onClick = { mode = ActiveInkMode.FOUNTAIN },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_draw),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(stringResource(R.string.ink_fountain)) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                    FilterChip(
                        selected = mode == ActiveInkMode.MARKER,
                        onClick = { mode = ActiveInkMode.MARKER },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_highlight),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(stringResource(R.string.ink_marker)) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                    FilterChip(
                        selected = mode == ActiveInkMode.ERASER,
                        onClick = { mode = ActiveInkMode.ERASER },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_eraser),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(stringResource(R.string.ink_eraser_stroke)) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                    IconButton(
                        onClick = {
                            val last = strokes.lastOrNull() ?: return@IconButton
                            undoneStrokes.add(last)
                            onStrokesChanged(strokes.dropLast(1))
                        },
                        enabled = strokes.isNotEmpty()
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_undo),
                            contentDescription = "Undo stroke"
                        )
                    }
                    IconButton(
                        onClick = {
                            val redo = undoneStrokes.removeLastOrNull() ?: return@IconButton
                            onStrokesChanged(strokes + redo)
                        },
                        enabled = undoneStrokes.isNotEmpty()
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_redo),
                            contentDescription = "Redo stroke"
                        )
                    }
                }

                // Color Palette
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        INK_PALETTE.forEach { argb ->
                            val isSelected = selectedColor == argb && mode != ActiveInkMode.ERASER
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb.toInt()))
                                    .border(
                                        width = if (isSelected) 3.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        selectedColor = argb
                                        if (mode == ActiveInkMode.ERASER) {
                                            mode = ActiveInkMode.FOUNTAIN
                                        }
                                    }
                            )
                        }
                    }

                    TextButton(
                        onClick = {
                            undoneStrokes.clear()
                            onStrokesChanged(emptyList())
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.ink_clear_all),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                // Stroke Width + Done
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.ink_stroke_width),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = strokeWidth,
                        onValueChange = { strokeWidth = it },
                        valueRange = 3f..20f,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onDone,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("ink_done_button")
                    ) {
                        Text(
                            text = stringResource(R.string.ink_done),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawInkStroke(
    stroke: InkStroke,
    w: Float,
    h: Float
) {
    if (stroke.points.isEmpty()) return
    val avgPressure = stroke.points.map { it.pressure }.average().toFloat().coerceIn(0.6f, 1.5f)
    val path = Path()
    val first = stroke.points.first()
    path.moveTo(first.x * w, first.y * h)
    for (i in 1 until stroke.points.size) {
        val prev = stroke.points[i - 1]
        val curr = stroke.points[i]
        val midX = (prev.x + curr.x) * 0.5f * w
        val midY = (prev.y + curr.y) * 0.5f * h
        path.quadraticTo(prev.x * w, prev.y * h, midX, midY)
    }
    val last = stroke.points.last()
    path.lineTo(last.x * w, last.y * h)

    drawPath(
        path = path,
        color = Color(stroke.colorArgb.toInt()).copy(alpha = stroke.alpha),
        style = Stroke(
            width = stroke.strokeWidth * avgPressure,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
}

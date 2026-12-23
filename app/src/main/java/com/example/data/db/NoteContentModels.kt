package com.example.data.db

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class BlockType {
    PARAGRAPH,
    HEADING,
    BULLET,
    CHECKLIST,
    HIGHLIGHT,
    BOX
}

data class RichBlock(
    val id: String = UUID.randomUUID().toString(),
    val type: BlockType = BlockType.PARAGRAPH,
    val text: String = "",
    val checked: Boolean = false,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val alignment: String = "START" // START, CENTER, END
)

enum class InkTool {
    FOUNTAIN,
    MARKER
}

data class InkPoint(
    val x: Float, // normalized 0..1
    val y: Float, // normalized 0..1
    val pressure: Float = 1f
)

data class InkStroke(
    val id: String = UUID.randomUUID().toString(),
    val tool: InkTool = InkTool.FOUNTAIN,
    val colorArgb: Long = 0xFFF4F4F6L,
    val strokeWidth: Float = 6f,
    val alpha: Float = 1f,
    val points: List<InkPoint> = emptyList()
)

enum class AttachmentType {
    IMAGE,
    PDF,
    WORD,
    EXCEL,
    POWERPOINT,
    TEXT,
    AUDIO_PLACEHOLDER
}

object NoteSerializers {

    fun encodeBlocks(blocks: List<RichBlock>): String {
        val arr = JSONArray()
        for (block in blocks) {
            arr.put(
                JSONObject().apply {
                    put("id", block.id)
                    put("type", block.type.name)
                    put("text", block.text)
                    put("checked", block.checked)
                    put("bold", block.bold)
                    put("italic", block.italic)
                    put("underline", block.underline)
                    put("alignment", block.alignment)
                }
            )
        }
        return arr.toString()
    }

    fun decodeBlocks(json: String): List<RichBlock> {
        if (json.isBlank()) return listOf(RichBlock())
        return try {
            val arr = JSONArray(json)
            val list = ArrayList<RichBlock>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val typeRaw = obj.optString("type", BlockType.PARAGRAPH.name)
                list.add(
                    RichBlock(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        type = BlockType.entries.firstOrNull { it.name == typeRaw } ?: BlockType.PARAGRAPH,
                        text = obj.optString("text", ""),
                        checked = obj.optBoolean("checked", false),
                        bold = obj.optBoolean("bold", false),
                        italic = obj.optBoolean("italic", false),
                        underline = obj.optBoolean("underline", false),
                        alignment = obj.optString("alignment", "START")
                    )
                )
            }
            if (list.isEmpty()) listOf(RichBlock()) else list
        } catch (_: Exception) {
            listOf(RichBlock(text = json))
        }
    }

    fun blocksToPlainText(blocks: List<RichBlock>): String {
        return blocks.joinToString("\n") { block ->
            when (block.type) {
                BlockType.HEADING -> "# ${block.text}"
                BlockType.BULLET -> "• ${block.text}"
                BlockType.CHECKLIST -> if (block.checked) "[x] ${block.text}" else "[ ] ${block.text}"
                BlockType.BOX -> "> ${block.text}"
                BlockType.HIGHLIGHT,
                BlockType.PARAGRAPH -> block.text
            }
        }.trim()
    }

    fun encodeStrokes(strokes: List<InkStroke>): String {
        val arr = JSONArray()
        for (stroke in strokes) {
            val pts = JSONArray()
            for (pt in stroke.points) {
                pts.put(
                    JSONObject().apply {
                        put("x", pt.x.toDouble())
                        put("y", pt.y.toDouble())
                        put("p", pt.pressure.toDouble())
                    }
                )
            }
            arr.put(
                JSONObject().apply {
                    put("id", stroke.id)
                    put("tool", stroke.tool.name)
                    put("color", stroke.colorArgb)
                    put("width", stroke.strokeWidth.toDouble())
                    put("alpha", stroke.alpha.toDouble())
                    put("points", pts)
                }
            )
        }
        return arr.toString()
    }

    fun decodeStrokes(json: String): List<InkStroke> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            val list = ArrayList<InkStroke>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val toolRaw = obj.optString("tool", InkTool.FOUNTAIN.name)
                val ptsArr = obj.optJSONArray("points") ?: JSONArray()
                val pts = ArrayList<InkPoint>(ptsArr.length())
                for (j in 0 until ptsArr.length()) {
                    val pObj = ptsArr.getJSONObject(j)
                    pts.add(
                        InkPoint(
                            x = pObj.optDouble("x", 0.0).toFloat(),
                            y = pObj.optDouble("y", 0.0).toFloat(),
                            pressure = pObj.optDouble("p", 1.0).toFloat()
                        )
                    )
                }
                if (pts.isNotEmpty()) {
                    list.add(
                        InkStroke(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            tool = InkTool.entries.firstOrNull { it.name == toolRaw } ?: InkTool.FOUNTAIN,
                            colorArgb = obj.optLong("color", 0xFFF4F4F6L),
                            strokeWidth = obj.optDouble("width", 6.0).toFloat(),
                            alpha = obj.optDouble("alpha", 1.0).toFloat(),
                            points = pts
                        )
                    )
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }
}

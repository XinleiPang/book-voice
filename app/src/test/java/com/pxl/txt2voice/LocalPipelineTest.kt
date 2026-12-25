package com.pxl.txt2voice

import com.pxl.txt2voice.data.Paragraph
import com.pxl.txt2voice.tts.LocalModels
import com.pxl.txt2voice.tts.SegmentPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPipelineTest {

    @Test
    fun `bundled model is self consistent`() {
        val model = LocalModels.default
        assertEquals(1, LocalModels.all.size)
        assertTrue(model.voices.isNotEmpty())
        assertTrue(model.voices.all { it.sid in 0..model.maxSpeakerId })
        assertTrue(model.required.isNotEmpty())
        assertTrue(model.lexicons.isNotEmpty())
        assertTrue(model.rules.isNotEmpty())
        assertEquals(model.id, LocalModels.find("没这个 id").id)
        assertEquals(model.maxSpeakerId, LocalModels.clampSid(model, 9999))
        assertEquals(0, LocalModels.clampSid(model, -3))
        assertTrue(model.sizeMB > 0 && model.threads in 1..8)
    }

    private fun paragraphs(vararg texts: String) = texts.mapIndexed { i, t -> Paragraph(t, i * 100) }

    @Test
    fun `local segments stay short and cover every paragraph`() {
        val long = (1..40).joinToString("") { "这是第 $it 句连续叙述，长度足够触发切分。" }
        val parts = SegmentPlanner.plan(
            paragraphs = paragraphs(long, "短段落。", long),
            from = 0,
            target = SegmentPlanner.LOCAL_TARGET,
            hardMax = SegmentPlanner.LOCAL_HARD_MAX,
            minRoom = SegmentPlanner.LOCAL_MIN_ROOM,
        )
        assertTrue(parts.isNotEmpty())
        assertTrue("片段超出上限: ${parts.maxOf { it.text.length }}", parts.all { it.text.length <= SegmentPlanner.LOCAL_HARD_MAX })
        val covered = parts.flatMap { seg -> seg.pieces.map { it.paraIndex } }.toSet()
        assertEquals(setOf(0, 1, 2), covered)
        // pieces 的区间必须落在片段文本内，且按顺序覆盖整段
        parts.forEach { seg ->
            var previous = -1
            seg.pieces.forEach { piece ->
                assertTrue(piece.start > previous)
                assertTrue(piece.end <= seg.text.length)
                assertTrue(piece.start < piece.end)
                assertTrue(seg.text.substring(piece.start, piece.end).isNotBlank())
                previous = piece.end
            }
        }
    }

    @Test
    fun `locate maps playback ratio back to a paragraph`() {
        val parts = paragraphs((1..30).joinToString("") { "句子。" }, (1..30).joinToString("") { "另一段。" })
        val seg = SegmentPlanner.plan(parts, 0, target = 40, hardMax = 60, minRoom = 10).first()
        assertEquals(0, seg.locate(0f).first)
        assertEquals(seg.pieces.last().paraIndex, seg.locate(1f).first)
        assertTrue(seg.locate(0.3f).first <= seg.locate(0.9f).first)
        seg.locate(-1f).second.let { assertTrue(it in 0f..1f) }
    }
}

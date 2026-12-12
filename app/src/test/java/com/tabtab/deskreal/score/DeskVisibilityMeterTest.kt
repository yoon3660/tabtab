package com.tabtab.deskreal.score

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** 코드로 그린 책상 그림으로 기본 성질을 확인한다. 실제 사진 비교 결과는 PR 설명 참고. */
class DeskVisibilityMeterTest {

    private val w = 300
    private val h = 400

    private class Rect(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val color: Int)

    /** 위쪽은 회색 벽, 아래 대부분은 나무색 책상(결 무늬), 그 위에 물건(사각형) */
    private fun desk(
        objects: List<Rect> = emptyList(),
        brightness: Double = 1.0,
        warm: Int = 0,
        seed: Int = 1
    ): IntArray {
        val random = Random(seed)
        return IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            var r: Int
            var g: Int
            var b: Int
            if (y < h / 5) {
                r = 200; g = 200; b = 205
            } else {
                val grain = ((y * 7 + x / 40) % 9) - 4 + random.nextInt(-2, 3)
                r = 205 + grain; g = 165 + grain; b = 115 + grain
            }
            objects.firstOrNull { x in it.x0 until it.x1 && y in it.y0 until it.y1 }?.let { o ->
                // 테두리는 어둡게 (윤곽선)
                val edge = x == o.x0 || x == o.x1 - 1 || y == o.y0 || y == o.y1 - 1
                val c = if (edge) 0x303030 else o.color
                r = (c shr 16) and 0xFF; g = (c shr 8) and 0xFF; b = c and 0xFF
            }
            r = ((r * brightness) + warm).toInt().coerceIn(0, 255)
            g = (g * brightness).toInt().coerceIn(0, 255)
            b = ((b * brightness) - warm).toInt().coerceIn(0, 255)
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    private fun score(reference: IntArray, mission: IntArray): Int {
        val result = DeskVisibilityMeter.compare(reference, w, h, mission, w, h)
        assertNotNull(result)
        return result!!.score
    }

    private val notebook = Rect(60, 140, 150, 260, 0xF5F5F5)
    private val case = Rect(170, 200, 260, 240, 0xE8641E)
    private val box = Rect(80, 290, 140, 350, 0x2A4FC8)

    @Test
    fun 같은_사진은_만점() {
        val empty = desk()
        assertEquals(100, score(empty, empty))
    }

    @Test
    fun 조명이_어둡거나_따뜻해도_빈_책상은_만점에_가깝다() {
        val empty = desk()
        assertTrue(score(empty, desk(brightness = 0.6, seed = 2)) >= 95)
        assertTrue(score(empty, desk(warm = 20, seed = 3)) >= 95)
    }

    @Test
    fun 물건이_많을수록_점수가_낮다() {
        val empty = desk()
        val one = score(empty, desk(listOf(notebook)))
        val two = score(empty, desk(listOf(notebook, case)))
        val three = score(empty, desk(listOf(notebook, case, box)))
        assertTrue("물건 1개 $one", one < 100)
        assertTrue("1개 $one > 2개 $two", one > two)
        assertTrue("2개 $two > 3개 $three", two > three)
    }

    @Test
    fun 기준보다_깨끗하면_감점하지_않는다() {
        val withNotebook = desk(listOf(notebook))
        assertEquals(100, score(withNotebook, desk()))
    }

    @Test
    fun 기준_사진에_늘_있던_물건은_감점하지_않는다() {
        val withNotebook = desk(listOf(notebook))
        assertTrue(score(withNotebook, desk(listOf(notebook), seed = 4)) >= 95)
    }

    @Test
    fun 측면을_덮은_물건도_가려진_면적으로_계산한다() {
        val empty = desk()
        val coveredEdge = desk(listOf(Rect(0, h / 5, w / 3, h, 0x124FC8)))
        val result = DeskVisibilityMeter.compare(empty, w, h, coveredEdge, w, h)!!

        assertTrue("가려진 책상 면: " + result.coveredPercent, result.coveredPercent > 20)
        assertTrue("가린 책상 점수: " + result.score, result.score < 80)
    }

    @Test
    fun 기준과_비슷한_책상_면이_전혀_없으면_점수를_내지_않는다() {
        val solidBlue = IntArray(w * h) { 0xFF124FC8.toInt() }
        assertNull(DeskVisibilityMeter.compare(desk(), w, h, solidBlue, w, h))
    }

    @Test
    fun 검은_화면을_기준_사진으로_사용하면_점수를_내지_않는다() {
        val black = IntArray(w * h) { 0xFF000000.toInt() }
        assertNull(DeskVisibilityMeter.compare(black, w, h, black, w, h))
    }

    @Test
    fun 기준_사진에서_책상을_못_찾으면_null() {
        // 색이 제각각인 잡음 사진: 이어진 같은 색 면이 없음
        val random = Random(7)
        val noise = IntArray(w * h) { (0xFF shl 24) or random.nextInt(0xFFFFFF) }
        assertNull(DeskVisibilityMeter.compare(noise, w, h, desk(), w, h))
    }
}

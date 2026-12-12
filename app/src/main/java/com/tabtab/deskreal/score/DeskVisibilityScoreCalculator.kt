package com.tabtab.deskreal.score

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * 책상 면이 얼마나 보이는지로 점수를 내는 비교용 계산기 (계산은 [DeskVisibilityMeter]).
 * 아직 실제 인증 점수에는 쓰지 않고, 점수 테스트 화면에서 기존 방식과 나란히 비교한다.
 */
class DeskVisibilityScoreCalculator : ScoreCalculator {

    /** 기준 사진에서 책상을 못 찾으면 예외 (CertificationScoreService는 이 경우 점수 없음으로 처리) */
    override suspend fun calculate(reference: Bitmap, mission: Bitmap): Int =
        measure(reference, mission)?.score ?: throw IllegalStateException("Couldn't find the desk in the reference photo")

    /** 점수와 근거. 기준 사진에서 책상을 못 찾으면 null */
    suspend fun measure(reference: Bitmap, mission: Bitmap): DeskVisibilityMeter.Result? =
        withContext(Dispatchers.Default) {
            val a = toPixels(reference)
            val b = toPixels(mission)
            DeskVisibilityMeter.compare(a.pixels, a.width, a.height, b.pixels, b.width, b.height)
        }

    private class Pixels(val pixels: IntArray, val width: Int, val height: Int)

    private fun toPixels(bitmap: Bitmap): Pixels {
        // 하드웨어 비트맵은 픽셀을 직접 읽을 수 없어서 복사본을 만든다
        val readable = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        // 계산은 가로 WORK_WIDTH에서 하므로 너무 큰 사진은 먼저 줄인다
        val limit = DeskVisibilityMeter.WORK_WIDTH * 2
        val small = if (readable.width > limit) {
            Bitmap.createScaledBitmap(
                readable,
                limit,
                max(1, readable.height * limit / readable.width),
                true
            )
        } else {
            readable
        }
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        return Pixels(pixels, small.width, small.height)
    }
}

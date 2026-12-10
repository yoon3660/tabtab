package com.tabtab.deskreal.score

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * 기준 사진(정리된 상태)과 미션 인증 사진을 비교해서 정리 점수(0~100)를 계산한다.
 * 화면이나 저장 코드는 이 인터페이스만 쓰므로, 나중에 다른 방식(AI 등)으로 바꿔 끼울 수 있다.
 */
interface ScoreCalculator {
    suspend fun calculate(reference: Bitmap, mission: Bitmap): Int
}

/** 점수와, 그 점수가 나온 근거(달라진 면적). 테스트 화면에서 구간을 맞출 때 쓴다. */
data class ScoreDetail(
    val score: Int,
    /** 기준 사진과 비교해 달라진 면적 (0~100%) */
    val changedPercent: Double
)

/**
 * 기기 안에서 기준 사진과 오늘 사진을 비교해 점수를 낸다.
 *
 * 기준 사진에 비해 "달라진 면적"이 넓을수록 점수가 낮아진다 (계산은 [DeskChangeMeter]).
 * - 밝기·조명 색 차이, 촬영 위치·각도·거리의 작은 차이는 맞춰서 무시한다.
 * - 물건이 놓이거나 없어진 자리는 달라진 면적으로 잡힌다.
 *
 * 한계: 정리 상태를 이해하는 게 아니라 기준 사진과 달라진 곳을 본다.
 * 기준 사진과 전혀 다른 구도로 찍으면 정리를 잘해도 점수가 낮게 나온다.
 */
class SimpleScoreCalculator : ScoreCalculator {

    override suspend fun calculate(reference: Bitmap, mission: Bitmap): Int =
        measure(reference, mission).score

    /** 점수와 달라진 면적을 함께 돌려준다. */
    suspend fun measure(reference: Bitmap, mission: Bitmap): ScoreDetail =
        withContext(Dispatchers.Default) {
            val a = toPixels(reference)
            val b = toPixels(mission)
            val changedRatio = DeskChangeMeter.changedRatio(
                a.pixels, a.width, a.height,
                b.pixels, b.width, b.height
            )
            ScoreDetail(
                score = DeskChangeMeter.scoreFor(changedRatio),
                changedPercent = changedRatio * 100
            )
        }

    private class Pixels(val pixels: IntArray, val width: Int, val height: Int)

    private fun toPixels(bitmap: Bitmap): Pixels {
        // 하드웨어 비트맵은 픽셀을 직접 읽을 수 없어서 복사본을 만든다
        val readable = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }

        // 계산에는 큰 해상도가 필요 없으므로 긴 변을 MAX_SIDE 이하로 줄여서 읽는다
        val longSide = max(readable.width, readable.height)
        val small = if (longSide > MAX_SIDE) {
            Bitmap.createScaledBitmap(
                readable,
                max(1, readable.width * MAX_SIDE / longSide),
                max(1, readable.height * MAX_SIDE / longSide),
                true
            )
        } else {
            readable
        }

        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        return Pixels(pixels, small.width, small.height)
    }

    private companion object {
        const val MAX_SIDE = 640
    }
}

/**
 * 사진 주소(Uri)에서 비트맵을 읽는다. 긴 변이 약 maxSize가 되도록 줄여서 읽으므로 메모리를 적게 쓴다.
 * 사진의 회전 정보도 자동으로 반영된다.
 */
suspend fun loadBitmap(context: Context, uri: Uri, maxSize: Int = 512): Bitmap =
    withContext(Dispatchers.IO) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longSide = max(info.size.width, info.size.height)
            decoder.setTargetSampleSize(max(1, longSide / maxSize))
        }
    }
package com.tabtab.deskreal.score

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 기준 사진(정리된 상태)과 미션 인증 사진을 비교해서 정리 점수(0~100)를 계산한다.
 * 화면이나 저장 코드는 이 인터페이스만 쓰므로, 나중에 다른 방식(AI 등)으로 바꿔 끼울 수 있다.
 */
interface ScoreCalculator {
    suspend fun calculate(reference: Bitmap, mission: Bitmap): Int
}

/**
 * 기기 안에서 두 사진의 "비슷한 정도"를 점수로 바꾸는 단순한 방식.
 *
 * - 구조 비교(70%): 두 사진을 작은 흑백 이미지로 줄여서 밝기 패턴이 얼마나 일치하는지 본다.
 *   평균 밝기 차이는 보정하므로 조명이 조금 달라도 영향이 적다.
 * - 색 비교(30%): 전체 색 분포가 얼마나 겹치는지 본다.
 *
 * 한계: "정리됐는지"를 이해하는 게 아니라 기준 사진과 닮았는지를 본다.
 * 그래서 촬영 각도나 거리가 기준 사진과 다르면 정리를 잘해도 점수가 낮게 나온다.
 */
class SimpleScoreCalculator : ScoreCalculator {

    override suspend fun calculate(reference: Bitmap, mission: Bitmap): Int =
        withContext(Dispatchers.Default) {
            val a = toPixels(reference)
            val b = toPixels(mission)

            val structure = structureSimilarity(a, b)
            val color = colorSimilarity(a, b)

            val similarity = STRUCTURE_WEIGHT * structure + COLOR_WEIGHT * color
            (similarity * 100).roundToInt().coerceIn(0, 100)
        }

    /** 사진을 SIZE x SIZE로 줄여서 픽셀 배열로 꺼낸다. */
    private fun toPixels(bitmap: Bitmap): IntArray {
        // 하드웨어 비트맵은 픽셀을 직접 읽을 수 없어서 복사본을 만든다
        val readable = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        val small = Bitmap.createScaledBitmap(readable, SIZE, SIZE, true)
        val pixels = IntArray(SIZE * SIZE)
        small.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        return pixels
    }

    /** 밝기 패턴의 상관계수. 0(전혀 다름) ~ 1(같음). */
    private fun structureSimilarity(a: IntArray, b: IntArray): Double {
        val la = DoubleArray(a.size) { luminance(a[it]) }
        val lb = DoubleArray(b.size) { luminance(b[it]) }
        val meanA = la.average()
        val meanB = lb.average()

        var cov = 0.0
        var varA = 0.0
        var varB = 0.0
        for (i in la.indices) {
            val da = la[i] - meanA
            val db = lb[i] - meanB
            cov += da * db
            varA += da * da
            varB += db * db
        }

        // 한쪽이 단색에 가까우면 상관계수를 구할 수 없다
        if (varA < 1e-6 || varB < 1e-6) {
            return if (varA < 1e-6 && varB < 1e-6) 1.0 else 0.0
        }
        return (cov / sqrt(varA * varB)).coerceIn(0.0, 1.0)
    }

    /** 색 분포(히스토그램)가 겹치는 비율. 0 ~ 1. */
    private fun colorSimilarity(a: IntArray, b: IntArray): Double {
        val ha = histogram(a)
        val hb = histogram(b)
        var overlap = 0
        for (i in ha.indices) overlap += min(ha[i], hb[i])
        return overlap.toDouble() / a.size
    }

    private fun histogram(pixels: IntArray): IntArray {
        val bins = IntArray(BINS * BINS * BINS)
        for (p in pixels) {
            val r = ((p shr 16) and 0xFF) * BINS / 256
            val g = ((p shr 8) and 0xFF) * BINS / 256
            val bl = (p and 0xFF) * BINS / 256
            bins[(r * BINS + g) * BINS + bl]++
        }
        return bins
    }

    private fun luminance(pixel: Int): Double {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return 0.299 * r + 0.587 * g + 0.114 * b
    }

    private companion object {
        const val SIZE = 32
        const val BINS = 4
        const val STRUCTURE_WEIGHT = 0.7
        const val COLOR_WEIGHT = 0.3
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
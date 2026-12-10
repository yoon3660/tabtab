package com.tabtab.deskreal.score

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 기준 사진과 오늘 사진을 비교해서 "달라진 면적의 비율"(0.0 ~ 1.0)을 잰다.
 * 안드로이드에 의존하지 않는 순수 계산이라 따로 테스트할 수 있다.
 *
 * 방법
 * 1. 두 사진을 격자로 나눠 칸마다 평균색을 구하고, 색 채널별 평균·표준편차를 맞춘다.
 *    → 밝기나 조명 색이 달라도 같은 사진으로 본다.
 * 2. 오늘 사진을 조금씩 확대·회전·이동해 보면서 기준 사진과 가장 잘 겹치는 위치를 찾는다.
 *    → 촬영 위치나 각도가 조금 달라도 같은 사진으로 본다.
 * 3. 가장 잘 겹친 상태에서 칸마다 색 차이를 0(같음)~1(다름)로 바꿔 평균을 낸다.
 *    → 물건이 놓이거나 치워진 면적만큼 값이 커진다.
 */
object DeskChangeMeter {

    /** 기준 사진 격자의 한 변 칸 수. 오늘 사진은 2배 촘촘한 격자에서 읽는다. */
    private const val GRID = 24

    /** 겹치는 범위가 달라지는 가장자리 칸은 비교에서 뺀다. */
    private const val BORDER = 2

    /** 칸의 색 차이(표준편차 단위)가 이 값 이하면 같은 것으로 본다. */
    private const val DIFF_SAME = 0.35

    /** 칸의 색 차이가 이 값 이상이면 완전히 달라진 것으로 본다. */
    private const val DIFF_CHANGED = 1.1

    /** 변형한 뒤 비교할 수 있는 칸이 이 비율보다 적으면 그 변형은 버린다. */
    private const val MIN_COVERAGE = 0.6

    // 처음에 훑어보는 변형들: 확대 배율, 회전(도), 이동(칸)
    private val COARSE_SCALES = doubleArrayOf(0.90, 0.95, 1.0, 1.05, 1.10)
    private val COARSE_ROTATIONS = doubleArrayOf(-4.0, 0.0, 4.0)
    private val COARSE_SHIFTS = doubleArrayOf(-2.0, -1.0, 0.0, 1.0, 2.0)

    /**
     * 달라진 면적(%) → 점수 환산표. 사이 값은 직선으로 잇는다.
     * 실제 촬영 사진으로 테스트한 뒤 이 표만 고치면 점수 구간을 바꿀 수 있다.
     */
    private val SCORE_CURVE = arrayOf(
        3.0 to 100.0,   // 3% 이하: 촬영 흔들림 수준이라 만점
        10.0 to 88.0,
        20.0 to 70.0,
        35.0 to 50.0,
        55.0 to 25.0,
        80.0 to 0.0     // 80% 이상: 다른 장면
    )

    /** 달라진 면적의 비율(0.0~1.0)을 정리 점수(0~100)로 바꾼다. */
    fun scoreFor(changedRatio: Double): Int {
        val percent = changedRatio.coerceIn(0.0, 1.0) * 100
        if (percent <= SCORE_CURVE.first().first) return SCORE_CURVE.first().second.roundToInt()
        for (k in 1 until SCORE_CURVE.size) {
            val (x1, y1) = SCORE_CURVE[k]
            if (percent <= x1) {
                val (x0, y0) = SCORE_CURVE[k - 1]
                return (y0 + (y1 - y0) * (percent - x0) / (x1 - x0)).roundToInt()
            }
        }
        return SCORE_CURVE.last().second.roundToInt()
    }

    // 변형을 허용하는 범위
    private const val MIN_SCALE = 0.85
    private const val MAX_SCALE = 1.15
    private const val MAX_ROTATION = 6.0
    private const val MAX_SHIFT = 3.0

    /**
     * @param reference 기준 사진의 픽셀 (ARGB, 왼쪽 위부터 한 줄씩)
     * @param mission 오늘 사진의 픽셀
     * @return 달라진 면적의 비율. 0.0이면 같은 장면, 1.0이면 전혀 다른 장면
     */
    fun changedRatio(
        reference: IntArray, referenceWidth: Int, referenceHeight: Int,
        mission: IntArray, missionWidth: Int, missionHeight: Int
    ): Double {
        val a = normalize(areaGrid(reference, referenceWidth, referenceHeight, GRID))
        val b = normalize(areaGrid(mission, missionWidth, missionHeight, GRID * 2))

        var best = Double.MAX_VALUE
        val bestParams = doubleArrayOf(1.0, 0.0, 0.0, 0.0) // 배율, 회전, 가로 이동, 세로 이동

        // 1단계: 듬성듬성 훑어서 가장 잘 맞는 변형을 찾는다
        for (scale in COARSE_SCALES) for (rotation in COARSE_ROTATIONS)
            for (dx in COARSE_SHIFTS) for (dy in COARSE_SHIFTS) {
                val value = changeAt(a, b, scale, rotation, dx, dy)
                if (value >= 0.0 && value < best) {
                    best = value
                    bestParams[0] = scale; bestParams[1] = rotation
                    bestParams[2] = dx; bestParams[3] = dy
                }
            }
        if (best == Double.MAX_VALUE) return 1.0

        // 2단계: 그 주변을 점점 촘촘하게 다시 찾는다
        val steps = doubleArrayOf(0.025, 2.0, 0.5, 0.5)
        val candidate = DoubleArray(4)
        repeat(3) {
            var improved = true
            while (improved) {
                improved = false
                for (k in 0 until 4) {
                    for (sign in intArrayOf(-1, 1)) {
                        bestParams.copyInto(candidate)
                        candidate[k] += sign * steps[k]
                        if (candidate[0] < MIN_SCALE || candidate[0] > MAX_SCALE ||
                            abs(candidate[1]) > MAX_ROTATION ||
                            abs(candidate[2]) > MAX_SHIFT || abs(candidate[3]) > MAX_SHIFT
                        ) continue

                        val value = changeAt(a, b, candidate[0], candidate[1], candidate[2], candidate[3])
                        if (value >= 0.0 && value < best - 1e-9) {
                            best = value
                            candidate.copyInto(bestParams)
                            improved = true
                        }
                    }
                }
            }
            for (k in 0 until 4) steps[k] /= 2
        }
        return best.coerceIn(0.0, 1.0)
    }

    /**
     * 오늘 사진을 주어진 만큼 변형했을 때 달라진 면적의 비율. 비교할 칸이 너무 적으면 -1.
     * a는 GRID x GRID, b는 (GRID*2) x (GRID*2) 격자이고 칸마다 값 3개(R, G, B)가 들어 있다.
     */
    private fun changeAt(
        a: DoubleArray, b: DoubleArray,
        scale: Double, rotationDegrees: Double, dx: Double, dy: Double
    ): Double {
        val size = GRID * 2
        val center = (GRID - 1) / 2.0
        val theta = Math.toRadians(rotationDegrees)
        val cs = cos(theta) * scale
        val sn = sin(theta) * scale

        var sum = 0.0
        var count = 0
        for (i in BORDER until GRID - BORDER) {
            for (j in BORDER until GRID - BORDER) {
                val x = center + cs * (j - center) - sn * (i - center) + dx
                val y = center + sn * (j - center) + cs * (i - center) + dy
                val xs = x * 2 + 0.5
                val ys = y * 2 + 0.5
                if (xs < 0 || xs > size - 1 || ys < 0 || ys > size - 1) continue

                val x0 = floor(xs).toInt().coerceIn(0, size - 2)
                val y0 = floor(ys).toInt().coerceIn(0, size - 2)
                val fx = xs - x0
                val fy = ys - y0
                val p00 = (y0 * size + x0) * 3
                val p01 = p00 + 3
                val p10 = p00 + size * 3
                val p11 = p10 + 3
                val pa = (i * GRID + j) * 3

                var diff = 0.0
                for (c in 0 until 3) {
                    val value = b[p00 + c] * (1 - fx) * (1 - fy) + b[p01 + c] * fx * (1 - fy) +
                            b[p10 + c] * (1 - fx) * fy + b[p11 + c] * fx * fy
                    diff = max(diff, abs(a[pa + c] - value))
                }
                sum += ((diff - DIFF_SAME) / (DIFF_CHANGED - DIFF_SAME)).coerceIn(0.0, 1.0)
                count++
            }
        }

        val inner = (GRID - 2 * BORDER) * (GRID - 2 * BORDER)
        if (count < inner * MIN_COVERAGE) return -1.0
        return sum / count
    }

    /** 사진을 size x size 칸으로 나눠 칸마다 평균색(R, G, B)을 구한다. */
    private fun areaGrid(pixels: IntArray, width: Int, height: Int, size: Int): DoubleArray {
        require(width > 0 && height > 0 && pixels.size >= width * height)
        val out = DoubleArray(size * size * 3)
        for (i in 0 until size) {
            val y0 = (i.toLong() * height / size).toInt()
            val y1 = max(((i + 1).toLong() * height / size).toInt(), y0 + 1).coerceAtMost(height)
            val ys = if (y0 >= y1) height - 1 else y0
            for (j in 0 until size) {
                val x0 = (j.toLong() * width / size).toInt()
                val x1 = max(((j + 1).toLong() * width / size).toInt(), x0 + 1).coerceAtMost(width)
                val xs = if (x0 >= x1) width - 1 else x0

                var r = 0L
                var g = 0L
                var b = 0L
                for (y in ys until max(y1, ys + 1)) {
                    val row = y * width
                    for (x in xs until max(x1, xs + 1)) {
                        val p = pixels[row + x]
                        r += (p shr 16) and 0xFF
                        g += (p shr 8) and 0xFF
                        b += p and 0xFF
                    }
                }
                val n = ((max(y1, ys + 1) - ys) * (max(x1, xs + 1) - xs)).toDouble()
                val o = (i * size + j) * 3
                out[o] = r / n
                out[o + 1] = g / n
                out[o + 2] = b / n
            }
        }
        return out
    }

    /** 색 채널마다 평균 0, 표준편차 1이 되게 맞춘다. 밝기·대비·조명 색 차이를 지운다. */
    private fun normalize(grid: DoubleArray): DoubleArray {
        val n = grid.size / 3
        val out = DoubleArray(grid.size)
        for (c in 0 until 3) {
            var mean = 0.0
            for (k in 0 until n) mean += grid[k * 3 + c]
            mean /= n
            var variance = 0.0
            for (k in 0 until n) {
                val d = grid[k * 3 + c] - mean
                variance += d * d
            }
            val std = sqrt(variance / n) + 1e-6
            for (k in 0 until n) out[k * 3 + c] = (grid[k * 3 + c] - mean) / std
        }
        return out
    }
}
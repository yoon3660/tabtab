package com.tabtab.deskreal.score

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 책상 면이 얼마나 보이는지로 정리 점수를 낸다 (비교용 새 방식).
 * 안드로이드에 의존하지 않는 순수 계산이라 따로 테스트할 수 있다.
 *
 * 방법
 * 1. 기준 사진(정리된 책상)에서 책상 색을 찾는다. 아래쪽 가운데에서 많이 나온 색 중 가장 넓은 영역을 만드는 색.
 * 2. 각 사진에서 책상 색 픽셀을 찾고, 그 덩어리의 볼록 껍질을 책상 영역으로 본다. 위에 놓인 물건은 구멍이 된다.
 *    - 색상(Lab의 a, b) 위주로 비교하고 밝기는 넓게 허용 → 조명 밝기 차이에 강함
 *    - 오늘 사진의 책상 색을 다시 추정 → 화이트밸런스, 조명 색 차이에 강함
 *    - 빛 반사(밝고 색이 바랬지만 색상 방향은 같음)도 책상으로 봄
 * 3. 책상 영역 중 책상 색이 보이는 비율(노출률)과, 책상 영역 안 윤곽선 비율을 잰다.
 * 4. 기준보다 새로 가려진 면적과 늘어난 윤곽선만큼 감점. 기준보다 깨끗하면 감점 없음.
 *
 * 위치 맞추기를 하지 않으므로 촬영 구도가 달라도 책상만 보이면 된다.
 */
object DeskVisibilityMeter {

    /** 계산 해상도 (가로 픽셀) */
    const val WORK_WIDTH = 384

    /** 책상 색으로 보는 색상 거리 (Lab a, b) */
    private const val AB_TOL = 9.0

    /** 책상 색 밝기 허용 범위 (어두운 쪽, 밝은 쪽) */
    private const val L_BELOW = 35.0
    private const val L_ABOVE = 30.0

    /** 빛 반사로 보는 색상 방향 차이 (도) */
    private const val GLARE_HUE_DEGREES = 15.0

    /** 늘어난 윤곽선 1%p당 감점 */
    private const val EDGE_PENALTY = 2.0

    /**
     * 새로 가려진 책상 면(%) → 점수 환산표. 사이 값은 직선으로 잇는다.
     * 사진 7장으로만 정한 임시 값이라 실제 사진으로 다시 맞춰야 한다.
     */
    private val SCORE_CURVE = arrayOf(
        0.0 to 100.0,
        5.0 to 95.0,
        15.0 to 80.0,
        30.0 to 55.0,
        50.0 to 25.0,
        70.0 to 0.0
    )

    /** 사진 한 장을 잰 값 */
    data class Measurement(
        /** 책상 영역 중 책상 색이 보이는 비율 (0~1) */
        val visible: Double,
        /** 책상 영역 중 윤곽선 비율 (0~1) */
        val edges: Double,
        /** 사진에서 책상 영역이 차지하는 비율 (0~1) */
        val deskArea: Double
    )

    /** 비교 결과. 테스트 화면에서 근거를 보여 줄 때 쓴다. */
    data class Result(
        val score: Int,
        /** 기준보다 새로 가려진 책상 면 (%) */
        val coveredPercent: Double,
        /** 기준보다 늘어난 윤곽선 (%p) */
        val addedEdgePercent: Double,
        val reference: Measurement,
        val mission: Measurement
    )

    /**
     * @param reference 기준 사진 픽셀 (ARGB, 왼쪽 위부터 한 줄씩)
     * @param mission 오늘 사진 픽셀
     * @return 기준 사진에서 책상을 못 찾으면 null
     */
    fun compare(
        reference: IntArray, referenceWidth: Int, referenceHeight: Int,
        mission: IntArray, missionWidth: Int, missionHeight: Int
    ): Result? {
        val ref = prepare(reference, referenceWidth, referenceHeight)
        val deskColor = autoDeskColor(ref) ?: return null
        val refMeasure = measure(ref, deskColor)
        if (refMeasure.deskArea <= 0.0 || refMeasure.visible <= 0.0) return null
        val missionMeasure = measure(prepare(mission, missionWidth, missionHeight), deskColor)

        val covered = max(0.0, refMeasure.visible - missionMeasure.visible) / refMeasure.visible * 100
        val addedEdges = max(0.0, missionMeasure.edges - refMeasure.edges) * 100
        val score = (curve(covered) - EDGE_PENALTY * addedEdges).coerceIn(0.0, 100.0).roundToInt()
        return Result(score, covered, addedEdges, refMeasure, missionMeasure)
    }

    private fun curve(percent: Double): Double {
        if (percent <= SCORE_CURVE.first().first) return SCORE_CURVE.first().second
        for (k in 1 until SCORE_CURVE.size) {
            val (x1, y1) = SCORE_CURVE[k]
            if (percent <= x1) {
                val (x0, y0) = SCORE_CURVE[k - 1]
                return y0 + (y1 - y0) * (percent - x0) / (x1 - x0)
            }
        }
        return SCORE_CURVE.last().second
    }

    // ---------- 사진 준비 ----------

    /** 계산용 사진: Lab 색과 회색조 밝기 */
    private class Image(
        val width: Int,
        val height: Int,
        val l: FloatArray,
        val a: FloatArray,
        val b: FloatArray,
        val gray: FloatArray
    ) {
        val size get() = width * height
    }

    private class DeskColor(val l: Double, val a: Double, val b: Double)

    /** 가로 WORK_WIDTH로 줄이고(면적 평균), 살짝 흐리게 한 뒤 Lab으로 바꾼다. */
    private fun prepare(pixels: IntArray, width: Int, height: Int): Image {
        require(width > 0 && height > 0 && pixels.size >= width * height)
        val w = min(WORK_WIDTH, width)
        val h = max(1, (height.toLong() * w / width).toInt())

        val r = FloatArray(w * h)
        val g = FloatArray(w * h)
        val bl = FloatArray(w * h)
        for (y in 0 until h) {
            val y0 = (y.toLong() * height / h).toInt()
            val y1 = max(((y + 1).toLong() * height / h).toInt(), y0 + 1).coerceAtMost(height)
            for (x in 0 until w) {
                val x0 = (x.toLong() * width / w).toInt()
                val x1 = max(((x + 1).toLong() * width / w).toInt(), x0 + 1).coerceAtMost(width)
                var sr = 0L
                var sg = 0L
                var sb = 0L
                for (yy in y0 until y1) {
                    val row = yy * width
                    for (xx in x0 until x1) {
                        val p = pixels[row + xx]
                        sr += (p shr 16) and 0xFF
                        sg += (p shr 8) and 0xFF
                        sb += p and 0xFF
                    }
                }
                val n = ((y1 - y0) * (x1 - x0)).toFloat()
                val o = y * w + x
                r[o] = sr / n
                g[o] = sg / n
                bl[o] = sb / n
            }
        }
        blur3(r, w, h)
        blur3(g, w, h)
        blur3(bl, w, h)

        val l = FloatArray(w * h)
        val a = FloatArray(w * h)
        val b = FloatArray(w * h)
        val gray = FloatArray(w * h)
        for (i in 0 until w * h) {
            val lab = toLab(r[i], g[i], bl[i])
            l[i] = lab[0]
            a[i] = lab[1]
            b[i] = lab[2]
            gray[i] = 0.299f * r[i] + 0.587f * g[i] + 0.114f * bl[i]
        }
        return Image(w, h, l, a, b, gray)
    }

    /** 3x3 가우시안 흐림 ([1 2 1] 가로·세로). 가장자리는 가장 가까운 값으로 채운다. */
    private fun blur3(c: FloatArray, w: Int, h: Int) {
        val tmp = FloatArray(c.size)
        for (y in 0 until h) for (x in 0 until w) {
            val o = y * w
            tmp[o + x] = (c[o + max(0, x - 1)] + 2 * c[o + x] + c[o + min(w - 1, x + 1)]) / 4
        }
        for (y in 0 until h) for (x in 0 until w) {
            c[y * w + x] = (tmp[max(0, y - 1) * w + x] + 2 * tmp[y * w + x] + tmp[min(h - 1, y + 1) * w + x]) / 4
        }
    }

    private val SRGB_TO_LINEAR = DoubleArray(256) { v ->
        val c = v / 255.0
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun linear(v: Float): Double {
        val i = v.toInt().coerceIn(0, 254)
        val t = v - i
        return SRGB_TO_LINEAR[i] * (1 - t) + SRGB_TO_LINEAR[i + 1] * t
    }

    /** sRGB(0~255) → Lab (L 0~100, a·b 대략 -128~127), D65 */
    private fun toLab(r: Float, g: Float, b: Float): FloatArray {
        val rl = linear(r)
        val gl = linear(g)
        val bl = linear(b)
        val x = (0.4124 * rl + 0.3576 * gl + 0.1805 * bl) / 0.95047
        val y = 0.2126 * rl + 0.7152 * gl + 0.0722 * bl
        val z = (0.0193 * rl + 0.1192 * gl + 0.9505 * bl) / 1.08883
        val fx = labF(x)
        val fy = labF(y)
        val fz = labF(z)
        return floatArrayOf(
            (116 * fy - 16).toFloat(),
            (500 * (fx - fy)).toFloat(),
            (200 * (fy - fz)).toFloat()
        )
    }

    private fun labF(t: Double): Double = if (t > 0.008856) cbrt(t) else 7.787 * t + 16.0 / 116

    // ---------- 책상 찾기 ----------

    /** 책상 색인지. 색상(a, b)이 가깝고 밝기는 넓게 허용. 빛 반사도 포함. */
    private fun deskLike(img: Image, c: DeskColor, abTol: Double, lBelow: Double, lAbove: Double): BooleanArray {
        val deskChroma = hypot(c.a, c.b)
        val deskHue = atan2(c.b, c.a)
        val glareHue = GLARE_HUE_DEGREES * PI / 180
        return BooleanArray(img.size) { i ->
            val l = img.l[i].toDouble()
            val a = img.a[i].toDouble()
            val b = img.b[i].toDouble()
            val base = hypot(a - c.a, b - c.b) < abTol && l > c.l - lBelow && l < c.l + lAbove
            if (base) return@BooleanArray true
            // 빛 반사: 밝고 색이 바래지만 색상 방향은 책상과 같음
            if (l < c.l || hypot(a, b) <= 0.3 * deskChroma) return@BooleanArray false
            var d = atan2(b, a) - deskHue
            while (d > PI) d -= 2 * PI
            while (d < -PI) d += 2 * PI
            abs(d) < glareHue
        }
    }

    /**
     * 기준 사진에서 책상 색 찾기. 아래쪽 가운데에서 많이 나온 색 후보 몇 개 중
     * 가장 넓은 책상 영역을 만드는 색을 고른다 (노트 같은 물건 색 제외).
     */
    private fun autoDeskColor(img: Image): DeskColor? {
        val y0 = (img.height * 0.4).toInt()
        val y1 = (img.height * 0.9).toInt()
        val x0 = (img.width * 0.15).toInt()
        val x1 = (img.width * 0.85).toInt()
        if (y1 <= y0 || x1 <= x0) return null
        val idx = IntArray((y1 - y0) * (x1 - x0))
        var n = 0
        for (y in y0 until y1) for (x in x0 until x1) idx[n++] = y * img.width + x

        fun binL(i: Int) = floor(img.l[i] / 8.0).toInt()
        fun binA(i: Int) = floor((img.a[i] + 128) / 4.0).toInt()
        fun binB(i: Int) = floor((img.b[i] + 128) / 4.0).toInt()

        val counts = HashMap<Int, Int>()
        for (i in idx) {
            val key = binL(i) * 10000 + binA(i) * 100 + binB(i)
            counts[key] = (counts[key] ?: 0) + 1
        }

        var best: DeskColor? = null
        var bestArea = -1
        for (top in counts.entries.sortedByDescending { it.value }.take(4).map { it.key }) {
            val tl = top / 10000
            val ta = (top / 100) % 100
            val tb = top % 100
            val near = idx.filter {
                abs(binL(it) - tl) <= 1 && abs(binA(it) - ta) <= 1 && abs(binB(it) - tb) <= 1
            }.toIntArray()
            val color = medianColor(img, near)
            val area = countTrue(deskRegion(deskLike(img, color, AB_TOL, L_BELOW, L_ABOVE), img.width, img.height))
            if (area > bestArea) {
                best = color
                bestArea = area
            }
        }
        return best
    }

    /** 사진 한 장 재기. 책상 색은 기준 색을 출발점으로 이 사진에서 다시 추정한다. */
    private fun measure(img: Image, refColor: DeskColor): Measurement {
        val w = img.width
        val h = img.height
        val centerIdx = IntArray((2 * h / 3 - h / 3) * (3 * w / 4 - w / 4))
        var n = 0
        for (y in h / 3 until 2 * h / 3) for (x in w / 4 until 3 * w / 4) centerIdx[n++] = y * w + x

        val wide = deskLike(img, refColor, AB_TOL * 2.2, 40.0, 40.0)
        val wideIdx = indicesOf(wide)
        val color = if (wideIdx.size > 0.05 * img.size) {
            medianColor(img, wideIdx)
        } else {
            // 조명이 크게 달라 비슷한 색이 거의 없으면 사진 가운데 색을 오늘 책상색으로 본다
            medianColor(img, centerIdx)
        }

        val chroma = FloatArray(img.size) { hypot(img.a[it].toDouble(), img.b[it].toDouble()).toFloat() }
        val grayPhoto = median(chroma) < 3 && hypot(refColor.a, refColor.b) > 6
        val like = if (grayPhoto) {
            // 색이 없는 사진(흑백 필터 등): 가운데 밝기를 책상 밝기로 보고 밝기로만 찾는다
            val centerL = median(FloatArray(centerIdx.size) { img.l[centerIdx[it]] })
            BooleanArray(img.size) { img.l[it] > centerL - 12 }
        } else {
            deskLike(img, color, AB_TOL, L_BELOW, L_ABOVE)
        }

        val region = deskRegion(like, w, h)
        val regionIdx = indicesOf(region)
        if (regionIdx.isEmpty()) return Measurement(0.0, 0.0, 0.0)

        val visible = regionIdx.count { like[it] }.toDouble() / regionIdx.size
        val v = median(FloatArray(regionIdx.size) { img.gray[regionIdx[it]] })
        val edges = canny(img.gray, w, h, 0.33 * v, 0.665 * v)
        val edgeDensity = regionIdx.count { edges[it] }.toDouble() / regionIdx.size
        return Measurement(visible, edgeDensity, regionIdx.size.toDouble() / img.size)
    }

    /** 책상 영역 = 책상 색 덩어리(가장 큰 것)의 볼록 껍질에서 가장자리 띠를 뺀 곳 */
    private fun deskRegion(mask: BooleanArray, w: Int, h: Int): BooleanArray {
        val opened = dilate(erode(mask, w, h, 1), w, h, 1)
        val component = largestComponent(opened, w, h) ?: return BooleanArray(w * h)
        val hull = convexHull(component, w, h)
        val filled = fillConvex(hull, w, h)
        // 책상 테두리(모서리 띠, 반사)는 빼고 안쪽만 본다
        return erode(filled, w, h, 4)
    }

    /** 정사각형(2r+1) 침식. 사진 바깥은 영향 없음. */
    private fun erode(m: BooleanArray, w: Int, h: Int, r: Int): BooleanArray =
        morph(m, w, h, r, keepIfAll = true)

    private fun dilate(m: BooleanArray, w: Int, h: Int, r: Int): BooleanArray =
        morph(m, w, h, r, keepIfAll = false)

    private fun morph(m: BooleanArray, w: Int, h: Int, r: Int, keepIfAll: Boolean): BooleanArray {
        val tmp = BooleanArray(m.size)
        for (y in 0 until h) for (x in 0 until w) {
            var v = keepIfAll
            for (dx in -r..r) {
                val xx = x + dx
                if (xx < 0 || xx >= w) continue
                if (keepIfAll) { if (!m[y * w + xx]) { v = false; break } }
                else if (m[y * w + xx]) { v = true; break }
            }
            tmp[y * w + x] = v
        }
        val out = BooleanArray(m.size)
        for (y in 0 until h) for (x in 0 until w) {
            var v = keepIfAll
            for (dy in -r..r) {
                val yy = y + dy
                if (yy < 0 || yy >= h) continue
                if (keepIfAll) { if (!tmp[yy * w + x]) { v = false; break } }
                else if (tmp[yy * w + x]) { v = true; break }
            }
            out[y * w + x] = v
        }
        return out
    }

    /** 8방향으로 이어진 가장 큰 덩어리. 없으면 null */
    private fun largestComponent(m: BooleanArray, w: Int, h: Int): BooleanArray? {
        val label = IntArray(m.size)
        val queue = IntArray(m.size)
        var bestLabel = 0
        var bestSize = 0
        var next = 0
        for (start in m.indices) {
            if (!m[start] || label[start] != 0) continue
            next++
            var head = 0
            var tail = 0
            queue[tail++] = start
            label[start] = next
            while (head < tail) {
                val p = queue[head++]
                val px = p % w
                val py = p / w
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = px + dx
                    val ny = py + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val q = ny * w + nx
                    if (m[q] && label[q] == 0) {
                        label[q] = next
                        queue[tail++] = q
                    }
                }
            }
            if (tail > bestSize) {
                bestSize = tail
                bestLabel = next
            }
        }
        if (bestLabel == 0) return null
        return BooleanArray(m.size) { label[it] == bestLabel }
    }

    /** 덩어리의 볼록 껍질 꼭짓점 (줄마다 양 끝 점만 써서 계산) */
    private fun convexHull(m: BooleanArray, w: Int, h: Int): List<Pair<Int, Int>> {
        val points = ArrayList<Pair<Int, Int>>()
        for (y in 0 until h) {
            var left = -1
            var right = -1
            for (x in 0 until w) if (m[y * w + x]) { if (left < 0) left = x; right = x }
            if (left >= 0) {
                points.add(left to y)
                if (right != left) points.add(right to y)
            }
        }
        if (points.size < 3) return points
        val sorted = points.sortedWith(compareBy({ it.first }, { it.second }))
        fun cross(o: Pair<Int, Int>, a: Pair<Int, Int>, b: Pair<Int, Int>): Long =
            (a.first - o.first).toLong() * (b.second - o.second) - (a.second - o.second).toLong() * (b.first - o.first)
        val lower = ArrayList<Pair<Int, Int>>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower.last(), p) <= 0) lower.removeAt(lower.size - 1)
            lower.add(p)
        }
        val upper = ArrayList<Pair<Int, Int>>()
        for (p in sorted.asReversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper.last(), p) <= 0) upper.removeAt(upper.size - 1)
            upper.add(p)
        }
        return lower.dropLast(1) + upper.dropLast(1)
    }

    /** 볼록 다각형 안쪽 채우기 (줄마다 왼쪽·오른쪽 끝 계산) */
    private fun fillConvex(hull: List<Pair<Int, Int>>, w: Int, h: Int): BooleanArray {
        val out = BooleanArray(w * h)
        if (hull.isEmpty()) return out
        for (y in 0 until h) {
            var minX = Double.MAX_VALUE
            var maxX = -Double.MAX_VALUE
            for (k in hull.indices) {
                val (x1, y1) = hull[k]
                val (x2, y2) = hull[(k + 1) % hull.size]
                if (y < min(y1, y2) || y > max(y1, y2)) continue
                if (y1 == y2) {
                    minX = min(minX, min(x1, x2).toDouble()); maxX = max(maxX, max(x1, x2).toDouble())
                } else {
                    val x = x1 + (y - y1).toDouble() * (x2 - x1) / (y2 - y1)
                    minX = min(minX, x); maxX = max(maxX, x)
                }
            }
            if (minX > maxX) continue
            val from = kotlin.math.ceil(minX).toInt().coerceAtLeast(0)
            val to = floor(maxX).toInt().coerceAtMost(w - 1)
            for (x in from..to) out[y * w + x] = true
        }
        return out
    }

    // ---------- 윤곽선 ----------

    /** Canny 윤곽선 (Sobel 3x3, |gx|+|gy|, 비최대 억제, 이력 임계값) */
    private fun canny(gray: FloatArray, w: Int, h: Int, low: Double, high: Double): BooleanArray {
        val gx = FloatArray(w * h)
        val gy = FloatArray(w * h)
        val mag = FloatArray(w * h)
        fun g(x: Int, y: Int) = gray[y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1)]
        for (y in 0 until h) for (x in 0 until w) {
            val sx = (g(x + 1, y - 1) + 2 * g(x + 1, y) + g(x + 1, y + 1)) - (g(x - 1, y - 1) + 2 * g(x - 1, y) + g(x - 1, y + 1))
            val sy = (g(x - 1, y + 1) + 2 * g(x, y + 1) + g(x + 1, y + 1)) - (g(x - 1, y - 1) + 2 * g(x, y - 1) + g(x + 1, y - 1))
            val o = y * w + x
            gx[o] = sx; gy[o] = sy; mag[o] = abs(sx) + abs(sy)
        }
        // 비최대 억제: 기울기 방향으로 양옆보다 큰 곳만 남김
        val tan22 = 0.4142f
        val strong = BooleanArray(w * h)
        val weak = BooleanArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val o = y * w + x
            val m = mag[o]
            if (m <= low) continue
            val ax = abs(gx[o])
            val ay = abs(gy[o])
            val (n1, n2) = when {
                ay <= ax * tan22 -> mag[o - 1] to mag[o + 1]
                ay >= ax / tan22 -> mag[o - w] to mag[o + w]
                (gx[o] > 0) == (gy[o] > 0) -> mag[o - w - 1] to mag[o + w + 1]
                else -> mag[o - w + 1] to mag[o + w - 1]
            }
            if (m > n1 && m >= n2) {
                if (m > high) strong[o] = true else weak[o] = true
            }
        }
        // 이력 임계값: 강한 윤곽선에 이어진 약한 윤곽선만 남김
        val out = strong.copyOf()
        val stack = IntArray(w * h)
        var top = 0
        for (i in out.indices) if (out[i]) stack[top++] = i
        while (top > 0) {
            val p = stack[--top]
            val px = p % w
            val py = p / w
            for (dy in -1..1) for (dx in -1..1) {
                val nx = px + dx
                val ny = py + dy
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                val q = ny * w + nx
                if (weak[q] && !out[q]) {
                    out[q] = true
                    stack[top++] = q
                }
            }
        }
        return out
    }

    private fun medianColor(img: Image, idx: IntArray) = DeskColor(
        median(FloatArray(idx.size) { img.l[idx[it]] }),
        median(FloatArray(idx.size) { img.a[idx[it]] }),
        median(FloatArray(idx.size) { img.b[idx[it]] })
    )

    private fun indicesOf(mask: BooleanArray): IntArray {
        val out = IntArray(countTrue(mask))
        var n = 0
        for (i in mask.indices) if (mask[i]) out[n++] = i
        return out
    }

    private fun countTrue(mask: BooleanArray): Int {
        var n = 0
        for (v in mask) if (v) n++
        return n
    }

    /** 중앙값. values는 정렬되어 바뀐다 */
    private fun median(values: FloatArray): Double {
        if (values.isEmpty()) return 0.0
        values.sort()
        val n = values.size
        return if (n % 2 == 1) values[n / 2].toDouble() else (values[n / 2 - 1] + values[n / 2]) / 2.0
    }
}

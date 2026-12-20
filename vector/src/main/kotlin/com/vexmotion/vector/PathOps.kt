package com.vexmotion.vector

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Titik sampel pada path: segmen [seg], parameter [t] di 0..1, dan posisinya. */
data class PathSample(val seg: Int, val t: Float, val x: Float, val y: Float)

/** Hasil pencarian titik terdekat pada path. */
data class SegmentHit(val seg: Int, val t: Float, val distance: Float)

/** Operasi murni atas [VectorPath]: dasar pen tool. Tidak ada state, semua mengembalikan path baru. */
object PathOps {
    private const val EPS = 1e-3f
    /** Konstanta pendekatan lingkaran dengan kubik Bezier. */
    const val KAPPA = 0.5522848f

    // ---------------- membangun ----------------
    fun addCorner(path: VectorPath, x: Float, y: Float): VectorPath =
        if (path.closed || path.nodes.size >= VectorPath.MAX_NODES) path
        else path.copy(nodes = path.nodes + PathNode(x, y))

    /**
     * Menambah titik di ([x],[y]) dengan pegangan keluar yang ditarik ke ([hx],[hy]) dan pegangan masuk di sisi berlawanan
     * (seperti menyeret dengan pen tool). Bila tarikan terlalu pendek, jadi titik sudut.
     */
    fun addPulled(path: VectorPath, x: Float, y: Float, hx: Float, hy: Float): VectorPath {
        if (path.closed || path.nodes.size >= VectorPath.MAX_NODES) return path
        val dx = hx - x
        val dy = hy - y
        val node = if (hypot(dx, dy) < EPS) PathNode(x, y)
        else PathNode(x, y, inDx = -dx, inDy = -dy, outDx = dx, outDy = dy, smooth = true)
        return path.copy(nodes = path.nodes + node)
    }

    /** Menutup path (minimal 3 titik). */
    fun close(path: VectorPath): VectorPath = if (path.nodes.size >= 3) path.copy(closed = true) else path

    // ---------------- mengubah ----------------
    fun moveNode(path: VectorPath, i: Int, x: Float, y: Float): VectorPath = replace(path, i) { it.copy(x = x, y = y) }

    /**
     * Memindahkan pegangan titik [i] ke posisi absolut ([hx],[hy]). Pada titik halus, pegangan sebaliknya dijaga segaris
     * (panjangnya dipertahankan; bila nol, dibuat sama panjang).
     */
    fun moveHandle(path: VectorPath, i: Int, out: Boolean, hx: Float, hy: Float): VectorPath = replace(path, i) { n ->
        val dx = hx - n.x
        val dy = hy - n.y
        if (out) {
            var r = n.copy(outDx = dx, outDy = dy)
            if (n.smooth) {
                val len = hypot(dx, dy)
                if (len < EPS) r = r.copy(inDx = 0f, inDy = 0f) // pegangan dikempiskan: kedua sisi nol
                else {
                    val oppLen = hypot(n.inDx, n.inDy).let { if (it < EPS) len else it }
                    r = r.copy(inDx = -dx / len * oppLen, inDy = -dy / len * oppLen)
                }
            }
            r
        } else {
            var r = n.copy(inDx = dx, inDy = dy)
            if (n.smooth) {
                val len = hypot(dx, dy)
                if (len < EPS) r = r.copy(outDx = 0f, outDy = 0f)
                else {
                    val oppLen = hypot(n.outDx, n.outDy).let { if (it < EPS) len else it }
                    r = r.copy(outDx = -dx / len * oppLen, outDy = -dy / len * oppLen)
                }
            }
            r
        }
    }

    /**
     * Halus: titik mendapat pegangan segaris (bila belum punya, diturunkan dari titik tetangga: sepertiga jarak ke tetangga,
     * searah garis tetangga sebelum ke sesudahnya). Sudut: pegangan dihapus.
     */
    fun setSmooth(path: VectorPath, i: Int, smooth: Boolean): VectorPath = replace(path, i) { n ->
        if (!smooth) return@replace n.copy(inDx = 0f, inDy = 0f, outDx = 0f, outDy = 0f, smooth = false)
        if (n.hasIn || n.hasOut) {
            // sudah punya pegangan: luruskan pegangan yang ada
            return@replace when {
                n.hasOut && !n.hasIn -> n.copy(inDx = -n.outDx, inDy = -n.outDy, smooth = true)
                n.hasIn && !n.hasOut -> n.copy(outDx = -n.inDx, outDy = -n.inDy, smooth = true)
                else -> {
                    val lo = hypot(n.outDx, n.outDy)
                    val li = hypot(n.inDx, n.inDy)
                    // arah rata-rata: keluar dan kebalikan masuk
                    var ax = n.outDx / lo - n.inDx / li
                    var ay = n.outDy / lo - n.inDy / li
                    val al = hypot(ax, ay)
                    if (al < EPS) { ax = n.outDx / lo; ay = n.outDy / lo } else { ax /= al; ay /= al }
                    n.copy(outDx = ax * lo, outDy = ay * lo, inDx = -ax * li, inDy = -ay * li, smooth = true)
                }
            }
        }
        val prev = neighbor(path, i, -1)
        val next = neighbor(path, i, +1)
        val tx: Float
        val ty: Float
        val len: Float
        when {
            prev != null && next != null -> {
                tx = next.x - prev.x; ty = next.y - prev.y
                len = (hypot(n.x - prev.x, n.y - prev.y) + hypot(next.x - n.x, next.y - n.y)) / 6f
            }
            next != null -> { tx = next.x - n.x; ty = next.y - n.y; len = hypot(tx, ty) / 3f }
            prev != null -> { tx = n.x - prev.x; ty = n.y - prev.y; len = hypot(tx, ty) / 3f }
            else -> return@replace n
        }
        val tl = hypot(tx, ty)
        if (tl < EPS) return@replace n
        val ux = tx / tl * len
        val uy = ty / tl * len
        n.copy(inDx = -ux, inDy = -uy, outDx = ux, outDy = uy, smooth = true)
    }

    fun deleteNode(path: VectorPath, i: Int): VectorPath {
        if (i !in path.nodes.indices) return path
        val rest = path.nodes.filterIndexed { idx, _ -> idx != i }
        return VectorPath(rest, closed = path.closed && rest.size >= 3)
    }

    /**
     * Menyisipkan titik di segmen [seg] pada parameter [t] dengan membelah kurva (de Casteljau), sehingga bentuk path
     * tidak berubah. Mengembalikan path baru; titik baru berindeks seg+1.
     */
    fun insertOnSegment(path: VectorPath, seg: Int, t: Float): VectorPath {
        if (seg !in 0 until path.segmentCount || path.nodes.size >= VectorPath.MAX_NODES) return path
        val tt = t.coerceIn(0.001f, 0.999f)
        val c = path.segment(seg)
        // lapisan de Casteljau
        val ax = lerp(c.x0, c.x1, tt); val ay = lerp(c.y0, c.y1, tt)
        val bx = lerp(c.x1, c.x2, tt); val by = lerp(c.y1, c.y2, tt)
        val cx = lerp(c.x2, c.x3, tt); val cy = lerp(c.y2, c.y3, tt)
        val dx = lerp(ax, bx, tt); val dy = lerp(ay, by, tt)
        val ex = lerp(bx, cx, tt); val ey = lerp(by, cy, tt)
        val px = lerp(dx, ex, tt); val py = lerp(dy, ey, tt)
        val nodes = path.nodes.toMutableList()
        val iA = seg
        val iB = (seg + 1) % nodes.size
        val a = nodes[iA]
        val b = nodes[iB]
        val mid = PathNode(px, py, inDx = dx - px, inDy = dy - py, outDx = ex - px, outDy = ey - py,
            smooth = hypot(dx - px, dy - py) >= EPS || hypot(ex - px, ey - py) >= EPS)
        nodes[iA] = a.copy(outDx = ax - a.x, outDy = ay - a.y)
        nodes[iB] = b.copy(inDx = cx - b.x, inDy = cy - b.y)
        // titik baru ditaruh tepat setelah node seg. Untuk segmen penutup (iB == 0) ditambahkan di akhir.
        nodes.add(seg + 1, mid)
        return path.copy(nodes = nodes)
    }

    fun translate(path: VectorPath, dx: Float, dy: Float): VectorPath =
        path.copy(nodes = path.nodes.map { it.copy(x = it.x + dx, y = it.y + dy) })

    // ---------------- mengukur ----------------
    /** Kotak pembatas eksak [minX, minY, maxX, maxY] dari seluruh kurva (bukan titik kontrol). Null bila kosong. */
    fun bounds(path: VectorPath): FloatArray? {
        if (path.nodes.isEmpty()) return null
        var minX = Float.POSITIVE_INFINITY; var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
        fun add(x: Float, y: Float) { minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y) }
        for (n in path.nodes) add(n.x, n.y)
        for (s in 0 until path.segmentCount) {
            val c = path.segment(s)
            for (t in extrema(c.x0, c.x1, c.x2, c.x3)) { val p = eval(c, t); add(p.first, p.second) }
            for (t in extrema(c.y0, c.y1, c.y2, c.y3)) { val p = eval(c, t); add(p.first, p.second) }
        }
        return floatArrayOf(minX, minY, maxX, maxY)
    }

    /** Titik sampel merata per segmen ([stepsPerSegment] langkah), termasuk ujung terakhir. */
    fun samples(path: VectorPath, stepsPerSegment: Int = 16): List<PathSample> {
        val out = ArrayList<PathSample>()
        val steps = stepsPerSegment.coerceAtLeast(1)
        for (s in 0 until path.segmentCount) {
            val c = path.segment(s)
            for (k in 0..steps) {
                val t = k.toFloat() / steps
                val p = eval(c, t)
                out += PathSample(s, t, p.first, p.second)
            }
        }
        if (path.nodes.size == 1) out += PathSample(0, 0f, path.nodes[0].x, path.nodes[0].y)
        return out
    }

    /** Titik terdekat pada path terhadap ([x],[y]) (ruang lokal). Null bila path tak punya segmen. */
    fun nearest(path: VectorPath, x: Float, y: Float): SegmentHit? {
        var best: SegmentHit? = null
        for (s in 0 until path.segmentCount) {
            val c = path.segment(s)
            var bt = 0f
            var bd = Float.MAX_VALUE
            val coarse = 24
            for (k in 0..coarse) {
                val t = k.toFloat() / coarse
                val p = eval(c, t)
                val d = hypot(p.first - x, p.second - y)
                if (d < bd) { bd = d; bt = t }
            }
            // perhalus di sekitar kandidat terbaik
            var lo = (bt - 1f / coarse).coerceAtLeast(0f)
            var hi = (bt + 1f / coarse).coerceAtMost(1f)
            repeat(12) {
                val m1 = lo + (hi - lo) / 3f
                val m2 = hi - (hi - lo) / 3f
                val p1 = eval(c, m1); val p2 = eval(c, m2)
                if (hypot(p1.first - x, p1.second - y) < hypot(p2.first - x, p2.second - y)) hi = m2 else lo = m1
            }
            val tm = (lo + hi) / 2f
            val pm = eval(c, tm)
            val dm = hypot(pm.first - x, pm.second - y)
            if (dm < bd) { bd = dm; bt = tm }
            if (best == null || bd < best.distance) best = SegmentHit(s, bt, bd)
        }
        return best
    }

    /** Indeks titik terdekat dalam radius [radius] dari ([x],[y]), atau -1. Bila beberapa, yang paling dekat. */
    fun hitNode(path: VectorPath, x: Float, y: Float, radius: Float): Int {
        var best = -1
        var bd = radius
        path.nodes.forEachIndexed { i, n ->
            val d = hypot(n.x - x, n.y - y)
            if (d <= bd) { bd = d; best = i }
        }
        return best
    }

    fun eval(c: Cubic, t: Float): Pair<Float, Float> {
        val u = 1f - t
        val a = u * u * u; val b = 3f * u * u * t; val cc = 3f * u * t * t; val d = t * t * t
        return (a * c.x0 + b * c.x1 + cc * c.x2 + d * c.x3) to (a * c.y0 + b * c.y1 + cc * c.y2 + d * c.y3)
    }

    // ---------------- internal ----------------
    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    private fun neighbor(path: VectorPath, i: Int, dir: Int): PathNode? {
        val n = path.nodes.size
        val j = i + dir
        return when {
            j in 0 until n -> path.nodes[j]
            path.closed && n >= 3 -> path.nodes[(j + n) % n]
            else -> null
        }
    }

    private inline fun replace(path: VectorPath, i: Int, f: (PathNode) -> PathNode): VectorPath {
        if (i !in path.nodes.indices) return path
        return path.copy(nodes = path.nodes.toMutableList().also { it[i] = f(it[i]) })
    }

    /** Nilai t di (0,1) tempat turunan kubik 1D bernilai nol (ekstrem lokal). */
    private fun extrema(p0: Float, p1: Float, p2: Float, p3: Float): List<Float> {
        // B'(t) = 3[(p1-p0)(1-t)^2 + 2(p2-p1)(1-t)t + (p3-p2)t^2]  ->  a t^2 + b t + c
        val a = -p0 + 3 * p1 - 3 * p2 + p3
        val b = 2 * (p0 - 2 * p1 + p2)
        val c = p1 - p0
        val out = ArrayList<Float>(2)
        if (abs(a) < 1e-9f) {
            if (abs(b) > 1e-9f) (-c / b).takeIf { it > 0f && it < 1f }?.let { out += it }
        } else {
            val disc = b * b - 4 * a * c
            if (disc >= 0f) {
                val sq = sqrt(disc)
                for (t in listOf((-b + sq) / (2 * a), (-b - sq) / (2 * a))) if (t > 0f && t < 1f) out += t
            }
        }
        return out
    }
}

package com.abrar.motolog.ui.live

/**
 * Live route polyline that is simplified incrementally.
 *
 * Douglas-Peucker over the whole ride on every publish is O(n log n) on a list that grows by one point
 * a second. Instead the simplified prefix is frozen and only the raw tail (at most [tailLimit] points)
 * is re-simplified. When the tail reaches the limit it is simplified once, everything except its last
 * point is appended to the frozen prefix, and the last point starts the next tail, so the line stays
 * continuous. Not thread-safe: owned by one coroutine.
 */
class IncrementalRouteSimplifier(
    private val epsilonDegrees: Double = DEFAULT_EPSILON_DEGREES,
    private val tailLimit: Int = DEFAULT_TAIL_LIMIT
) {
    private val frozen = ArrayList<Pair<Double, Double>>()
    private val tail = ArrayList<Pair<Double, Double>>()
    private var lastAdded: Pair<Double, Double>? = null

    var rawCount: Int = 0
        private set

    fun clear() {
        frozen.clear()
        tail.clear()
        lastAdded = null
        rawCount = 0
    }

    fun add(point: Pair<Double, Double>) {
        if (point == lastAdded) return
        lastAdded = point
        rawCount++
        tail.add(point)
        if (tail.size >= tailLimit) {
            val simplified = simplifyRoute(tail, epsilonDegrees)
            frozen.addAll(simplified.subList(0, simplified.size - 1))
            val last = tail.last()
            tail.clear()
            tail.add(last)
        }
    }

    fun addAll(points: Iterable<Pair<Double, Double>>) {
        points.forEach { add(it) }
    }

    val isEmpty: Boolean get() = rawCount == 0

    /** Frozen prefix plus the simplified tail. */
    fun snapshot(): List<Pair<Double, Double>> {
        if (tail.isEmpty()) return frozen.toList()
        val simplifiedTail = if (tail.size > 2) simplifyRoute(tail, epsilonDegrees) else tail
        val out = ArrayList<Pair<Double, Double>>(frozen.size + simplifiedTail.size)
        out.addAll(frozen)
        out.addAll(simplifiedTail)
        return out
    }

    companion object {
        const val DEFAULT_EPSILON_DEGREES = 0.00005
        const val DEFAULT_TAIL_LIMIT = 300
    }
}

/**
 * Keeps at most [maxPoints] points from a stream of unknown length, spread across the whole stream
 * (stride doubles whenever the buffer fills), and always keeps the first and the most recent point.
 * Used when reloading a long ride from Room so the shape covers the whole ride and the last point is
 * the real end (for the end-place name), instead of truncating after the first N points.
 */
class StreamingDownsampler<T>(private val maxPoints: Int = 10_000) {
    init {
        require(maxPoints >= 4)
    }

    private val kept = ArrayList<T>()
    private var stride = 1
    private var index = 0L
    private var last: T? = null
    private var lastKeptIndex = -1L

    fun add(item: T) {
        if (index % stride == 0L) {
            kept.add(item)
            lastKeptIndex = index
            if (kept.size >= maxPoints) {
                // Keep every other point, preserving the first.
                val thinned = ArrayList<T>(kept.size / 2 + 1)
                for (i in kept.indices step 2) thinned.add(kept[i])
                kept.clear()
                kept.addAll(thinned)
                stride *= 2
                lastKeptIndex = (kept.size - 1).toLong() * stride
            }
        }
        last = item
        index++
    }

    /** Downsampled points; the final element is always the last item added. */
    fun result(): List<T> {
        val tailItem = last ?: return emptyList()
        if (kept.isEmpty() || lastKeptIndex != index - 1) {
            return kept + tailItem
        }
        return kept.toList()
    }
}

/**
 * Iterative Douglas-Peucker for live route display thinning. Operates in degree space, which is
 * sufficient for display-only accuracy.
 */
internal fun simplifyRoute(
    points: List<Pair<Double, Double>>,
    epsilon: Double
): List<Pair<Double, Double>> {
    if (points.size <= 2) return points.toList()
    val keep = BooleanArray(points.size)
    keep[0] = true
    keep[points.lastIndex] = true

    val stack = ArrayDeque<Pair<Int, Int>>()
    stack.addLast(0 to points.lastIndex)

    while (stack.isNotEmpty()) {
        val (startIdx, endIdx) = stack.removeLast()
        if (endIdx - startIdx < 2) continue

        var maxDist = 0.0
        var maxIdx = startIdx
        val s = points[startIdx]
        val e = points[endIdx]
        val dx = e.first - s.first
        val dy = e.second - s.second
        val lineLenSq = dx * dx + dy * dy

        for (i in (startIdx + 1) until endIdx) {
            val p = points[i]
            val dist = if (lineLenSq == 0.0) {
                val px = p.first - s.first
                val py = p.second - s.second
                kotlin.math.sqrt(px * px + py * py)
            } else {
                val t = ((p.first - s.first) * dx + (p.second - s.second) * dy) / lineLenSq
                val tc = t.coerceIn(0.0, 1.0)
                val px = p.first - (s.first + tc * dx)
                val py = p.second - (s.second + tc * dy)
                kotlin.math.sqrt(px * px + py * py)
            }
            if (dist > maxDist) {
                maxDist = dist
                maxIdx = i
            }
        }

        if (maxDist > epsilon) {
            keep[maxIdx] = true
            stack.addLast(startIdx to maxIdx)
            stack.addLast(maxIdx to endIdx)
        }
    }

    return points.filterIndexed { index, _ -> keep[index] }
}

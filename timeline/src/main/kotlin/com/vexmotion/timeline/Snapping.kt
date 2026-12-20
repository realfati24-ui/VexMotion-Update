package com.vexmotion.timeline

import com.vexmotion.project.LayerDoc
import kotlin.math.abs

/** Snapping magnetik ke tepi layer lain, playhead, dan awal timeline. */
object Snapping {
    fun candidates(layers: List<LayerDoc>, excludeId: String?, playheadUs: Long): List<Long> =
        listOf(0L, playheadUs) + layers.filter { it.id != excludeId }.flatMap { listOf(it.startUs, it.endUs) }

    /** Kandidat terdekat bila jaraknya <= [thresholdUs], selain itu nilai asli. */
    fun snap(value: Long, candidates: Collection<Long>, thresholdUs: Long): Long {
        val best = candidates.minByOrNull { abs(it - value) } ?: return value
        return if (abs(best - value) <= thresholdUs) best else value
    }

    /** Untuk menggeser layer: lekatkan awal ATAU akhir layer ke kandidat terdekat dalam [thresholdUs]. */
    fun snapMove(startUs: Long, durationUs: Long, candidates: Collection<Long>, thresholdUs: Long): Long {
        var best = startUs
        var bestDist = Long.MAX_VALUE
        val endUs = startUs + durationUs
        for (c in candidates) {
            val dStart = abs(c - startUs)
            if (dStart <= thresholdUs && dStart < bestDist) { best = c; bestDist = dStart }
            val dEnd = abs(c - endUs)
            if (dEnd <= thresholdUs && dEnd < bestDist) { best = c - durationUs; bestDist = dEnd }
        }
        return best
    }
}

package app.toque.core.recipes

import app.toque.core.machine.Snapshot

/** Feu vert pour changer de page uniquement. Une nouvelle pesée commence toujours à zéro. */
class WeighAdvance {
    private var armed = false
    private var since: Long? = null
    private var last: Long? = null
    private var lid: Boolean? = null

    fun reset() {
        armed = false
        since = null
        last = null
        lid = null
    }

    fun accept(s: Snapshot, target: Int, now: Long): Boolean {
        if (last?.let { now - it !in 0L..1000L } == true || lid != null && lid != s.lidOpen) reset()
        last = now
        lid = s.lidOpen
        if (!s.ready || !s.weightValid || s.busy || s.jobActive || s.heaterOn || s.bowlRemoved ||
            s.waitingStop || target !in 10..RecipeAdjustments.MAX_GRAMS || s.weightG < -3) {
            reset()
            return false
        }
        if (s.scaleStable && s.weightG in -2..2) armed = true
        if (!armed || !s.scaleStable || s.weightG !in target..(target + target / 20)) {
            since = null
            return false
        }
        val start = since ?: now.also { since = it }
        if (now - start < 1500L) return false
        reset()
        return true
    }
}

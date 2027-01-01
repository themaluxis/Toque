package app.toque.core.machine

import app.toque.core.protocol.Mcc
import app.toque.core.protocol.Telemetry

/**
 * Indicateurs de chauffe anormale, en OBSERVATION : ils ne lèvent aucune alerte et n'arrêtent rien. Les
 * protections actives restent celles de [MachineController]. Idée et seuils : davidcrte
 * (MrCuisineVibeConnect, commit 39cbb3f) ; seuils jamais mesurés sur une vraie base.
 *
 * shortcut: journal seulement, à relier à raiseFault une fois les seuils validés sur le robot.
 */
class HeatWatch {
    enum class Sign { STRAY_HEAT, OVERSHOOT, CEILING }

    private var lastAt = Long.MIN_VALUE / 4
    private var level = -1
    private var rest = true
    private var straySince: Long? = null
    private var ceilingSince: Long? = null
    private var overSince: Long? = null
    private var overFromC = 0
    private val seen = HashSet<Sign>()

    /** Mesures perdues ou consigne changée : rien de ce qui précède ne compte. */
    fun reset() {
        straySince = null
        ceilingSince = null
        overSince = null
        seen.clear()
    }

    /** [wire] : la consigne en cours. Renvoie les signes apparus avec cette mesure (une fois par épisode). */
    fun onSample(t: Telemetry, wire: Setting, now: Long): List<Sign> {
        if (now - lastAt > GAP_MS) reset()
        lastAt = now
        if (wire.temperatureLevel != level || wire.isRest != rest) {
            level = wire.temperatureLevel
            rest = wire.isRest
            // Le plafond ne dépend pas de la consigne : lui seul continue.
            straySince = null
            overSince = null
            seen -= Sign.STRAY_HEAT
            seen -= Sign.OVERSHOOT
        }
        val c = t.actualTemperature

        // Témoin de chauffe sans demande. L'inertie (bol encore chaud, témoin éteint) ne compte pas ; l'arrêt est déjà surveillé.
        straySince = if (t.heaterOn && level == 0 && !rest) straySince ?: now else null
        ceilingSince = if (c >= CEILING_C) ceilingSince ?: now else null

        // Dépassement : seulement si la température monte encore (un bol qui refroidit après une étape plus chaude est normal).
        var rising = false
        if (!t.heaterOn || level <= 0 || c <= Mcc.celsiusForLevel(level) + MARGIN_C) overSince = null
        else {
            val since = overSince
            if (since == null || now - since >= WINDOW_MS) {
                rising = since != null && c >= overFromC + RISE_C
                overSince = now
                overFromC = c
            }
        }
        if (straySince == null) seen -= Sign.STRAY_HEAT
        if (ceilingSince == null) seen -= Sign.CEILING
        if (overSince == null) seen -= Sign.OVERSHOOT

        val out = ArrayList<Sign>(1)
        fun sign(s: Sign, on: Boolean) { if (on && seen.add(s)) out += s }
        sign(Sign.STRAY_HEAT, straySince.let { it != null && now - it >= STRAY_MS })
        sign(Sign.CEILING, ceilingSince.let { it != null && now - it >= CEILING_MS })
        sign(Sign.OVERSHOOT, rising)
        return out
    }

    companion object {
        const val STRAY_MS = 8_000L
        const val CEILING_C = 150
        const val CEILING_MS = 2_000L
        const val MARGIN_C = 15
        const val WINDOW_MS = 10_000L
        const val RISE_C = 2
        private const val GAP_MS = 1_500L
    }
}

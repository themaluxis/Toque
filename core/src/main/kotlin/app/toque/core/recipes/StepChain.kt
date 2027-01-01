package app.toque.core.recipes

import app.toque.core.machine.Phase

/**
 * Étapes d'une recette que la machine lance à la suite de la précédente, sans nouvel appui. Jamais une étape
 * qui chauffe davantage, qui accélère au-delà de [FREE_SPEED], ou dont le réglage reste à vérifier.
 * Cas et règle repris de davidcrte (MrCuisineVibeConnect, lot 2).
 */
object StepChain {
    /** Accélérer jusqu'à cette vitesse n'exige pas d'appui. */
    const val FREE_SPEED = 3

    /**
     * L'étape [i] de [recipe] continue la précédente : un réglage machine seul (pas de texte à suivre, pas de
     * pesée), avec le même accessoire. [machine] : réglage qui partira pour une étape (l'adopté, sinon celui de
     * la recette) ; [reviewed] : étapes dont le réglage a été vérifié sur le robot.
     */
    fun continues(recipe: Recipe, i: Int, machine: (Int) -> StepMachine?, reviewed: Set<Int>): Boolean {
        if (recipe.aiAssisted) return false
        val s = recipe.steps.getOrNull(i) ?: return false
        val written = s.machine ?: return false
        if (s.weigh != null || s.text.isNotBlank() && s.text != written.summary) return false
        if (s.needsReview && i !in reviewed) return false
        val next = machine(i) ?: return false
        val prev = machine(i - 1) ?: return false
        return next.accessory == prev.accessory && next.valid && prev.valid && !escalates(prev, next)
    }

    /** Vrai aussi pour un Turbo, qui n'a pas de phases : il reste toujours à l'appui. */
    private fun escalates(prev: StepMachine, next: StepMachine): Boolean {
        // Phases réelles des programmes (Pétrir : vitesse 4 ; Vapeur : 120 °C ; Rissoler : 130 °C), pas les champs
        // de l'étape. Du côté de la précédente, la valeur la plus basse : elle peut finir sur n'importe quelle phase.
        val a = active(prev) ?: return true
        val b = active(next) ?: return true
        fun celsius(p: Phase) = if (p.setting.heated) p.setting.temperatureC else 0
        val speed = b.maxOf { it.setting.speed }
        return b.maxOf(::celsius) > a.minOf(::celsius) || speed > FREE_SPEED && speed > a.minOf { it.setting.speed }
    }

    private fun active(m: StepMachine): List<Phase>? = m.toJob("")?.phases?.filter { !it.setting.isRest }
}

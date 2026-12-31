package app.toque.core.recipes

// Découpage adapté de Tidusneo/camybrith-cooking, voir docs/camy-LICENSE.txt
object PastedText {
    data class Result(val title: String, val servings: Int, val ingredients: List<String>, val steps: List<String>)

    // Un élément de réglage. Les durées n'avalent pas le point de fin de phrase.
    private const val DURATION = "(?:\\d+(?:[.,]\\d+)?\\s*(?:-|à)\\s*)?\\d+(?:[.,]\\d+)?\\s*(?:h|heures?|min(?:utes?)?|mn|sec(?:ondes?)?|s)\\b(?:\\s*\\d+\\s*(?:min|sec|s)\\b)?"
    private const val TOKEN = "$DURATION|\\d+\\s*°\\s*C?|\\d+\\s*degrés|varoma|sens\\s+inverse|inverse|⟲||p[ée]trin|mixage|turbo|" +
        "\\d+(?:\\s*-\\s*\\d+)?\\s*fois|vit(?:esse|\\.)?\\s*(?:\\d+(?:[.,]\\d+)?(?:\\s*-\\s*\\d+(?:[.,]\\d+)?)?|mijotage|cuill[eè]re|)"
    // Entre deux éléments : « / », une virgule, ou « à » et « pendant » (« 10 minutes à 100 degrés vitesse 2 »).
    private const val SEP = "(?:\\s*[/,]\\s*|\\s+(?:(?:à|pendant)\\s+)?)"
    private val SETTING = Regex("(?:$TOKEN)(?:$SEP(?:$TOKEN))+", RegexOption.IGNORE_CASE)


    /** Début d'une ligne d'ingrédient : une quantité puis une unité ou un mot. */
    private val QTY = Regex("^(?:\\d+(?:[.,]\\d+)?|[½¼¾⅓⅔])(?:\\s*[½¼¾⅓⅔])?(?:\\s*-\\s*\\d+)?\\s*\\p{L}", RegexOption.IGNORE_CASE)
    private val SERVINGS = Regex("(\\d+)\\s*(?:personnes?|portions?|parts?|pers\\.?)", RegexOption.IGNORE_CASE)
    private val SERVINGS_LINE = Regex("^(?:pour\\s+)?\\d+\\s*(?:personnes?|portions?|parts?|pers\\.?)\\s*\\.?$", RegexOption.IGNORE_CASE)
    private val INGREDIENTS = Regex("^ingr[ée]dients?\\s*:?\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val METHOD = Regex("^(?:pr[ée]paration|[ée]tapes?|instructions?|recette)\\s*:?\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val NUMBERED = Regex("^(?:étape\\s*)?\\d+\\s*[.)\\-:]\\s+", RegexOption.IGNORE_CASE)

    fun parse(text: String): Result {
        val lines = text.replace("\r", "").split('\n')
            .map { it.replace(Regex("^[\\s•*·\\-–—]+"), "").trim() }
            .filter { it.isNotEmpty() }
        var title = ""
        val servings = SERVINGS.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val ingredients = ArrayList<String>()
        val rawSteps = ArrayList<String>()
        var mode = Mode.AUTO
        for ((i, l) in lines.withIndex()) {
            val ing = INGREDIENTS.find(l)
            if (ing != null) {
                mode = Mode.INGREDIENTS
                val rest = ing.groupValues[1]
                if (rest.isNotEmpty()) ingredients += rest.split(Regex(",\\s*(?=\\d|[½¼¾])")).map { it.trim() }.filter { it.isNotEmpty() }
                continue
            }
            val method = METHOD.find(l)
            if (method != null && method.groupValues[1].length < 60) {
                mode = Mode.STEPS
                if (method.groupValues[1].isNotEmpty()) rawSteps += method.groupValues[1]
                continue
            }
            if (SERVINGS_LINE.matches(l)) continue
            val hasSetting = SETTING.containsMatchIn(l)
            if (i == 0 && !QTY.containsMatchIn(l) && !hasSetting) {
                title = l.replace(Regex("\\s*[,(].*$"), "").trim()
                continue
            }
            val numbered = NUMBERED.containsMatchIn(l)
            if (mode == Mode.INGREDIENTS && !numbered && l.length < 90 && !hasSetting) { ingredients += l; continue }
            if (mode == Mode.AUTO && QTY.containsMatchIn(l) && l.length < 90 && !hasSetting) { ingredients += l; continue }
            if (mode == Mode.INGREDIENTS) mode = Mode.STEPS
            rawSteps += if (mode == Mode.STEPS) l.replace(NUMBERED, "") else l
        }
        return Result(title, servings, ingredients, rawSteps)
    }

    private enum class Mode { AUTO, INGREDIENTS, STEPS }
}

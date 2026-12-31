package app.toque.core.recipes

import app.toque.core.robot.RecipeCompat
import app.toque.core.robot.RobotProfiles
import java.util.UUID

/** Aucune approximation de vitesse, température ou accessoire. Une ligne ambiguë reste manuelle. */
object ConnectImport {
    private val setting = Regex("""(?i)^(?:(?:mélanger|mixer|cuire|chauffer|remuer|rissoler|pulvériser|pétrir|pétrin|malaxer||⌁)\s*(?:pendant\s+)?/?\s*)?(?:(\d{1,3})\s*(?:min(?:utes?)?|mn)\b\s*)?(?:(\d{1,4})\s*(?:sec(?:ondes?)?|s)\b\s*)?(?:[/ ,à]*(\d{2,3})\s*(?:°\s*c?|degrés))?(?:[/ ,]*(sens inverse|inverse|⟲|))?(?:[/ ,]*(?:vit(?:esse)?\.?)\s*(\d{1,2}|cuill[eè]re|pétrin))?\.?$""")
    private val weigh = Regex("""(?i)^(?:ajouter|peser|mettre|verser)\s+(\d{1,4})\s*(?:g|grammes?)\s+(.+)$""")
    private val knead = Regex("""(?i)^(pétrir|pétrin|malaxer||⌁)""")

    /** « 25 min/Varoma/vitesse 1 » : la vitesse écrite ne compte pas, le programme Vapeur garde la lame immobile. */
    private val steam = Regex("""(?i)^(?:cuire|chauffer)?\s*(\d{1,3})\s*(?:min(?:utes?)?|mn)\s*/\s*varoma\s*(?:/\s*vit(?:esse)?\.?\s*(?:\d{1,2}|cuill[eè]re)\s*)?\.?$""")
    /** Le panier Varoma posé sur le bol, ou retiré. « /Varoma/ » dans un réglage n'est qu'une température. */
    private val varomaOn = Regex("""(?i)\b(?:ajoute[rz]|mett(?:re|ez)|place[rz]|pose[rz]|dispose[rz]|installe[rz])\b[^/]*\bvaroma\b""")
    private val varomaOff = Regex("""(?i)\b(?:retire[rz]|enleve[rz]|enlève|sans)\b[^/]*\bvaroma\b""")
    /** Pesé ailleurs que dans le bol : la balance du robot n'y peut rien. */
    private val elsewhere = Regex("""(?i)\b(?:récipient|saladier|casserole|poêle|assiettes?|plat|varoma|plan de travail)\b""")

    private val liquid = Regex("""(?i)^(?:d['’]\s*|de\s+|du\s+)?(?:eau|bouillon|vin|bière)\b""")
    private val emptied = Regex("""(?i)\b(?:transvase[rz]|vide[rz])\b""")
    /** Ce que Toque demande dans le bol pour le programme Vapeur. */
    private const val STEAM_WATER_G = 500

    /**
     * Les étapes dans l'ordre : « Varoma » n'est une cuisson vapeur que si le panier est sur le bol, avec
     * [STEAM_WATER_G] de liquide pesés dedans. Sinon l'étape reste manuelle : le programme Vapeur, lame
     * immobile à 120 °C, brûlerait un contenu à rissoler ou une sauce courte.
     */
    fun convertAll(lines: List<String>): List<Step> {
        var mounted = false
        var water = 0
        return lines.map { line ->
            if (emptied.containsMatchIn(line)) water = 0
            if (varomaOff.containsMatchIn(line)) mounted = false
            else if (varomaOn.containsMatchIn(line)) mounted = true
            convert(line, mounted && water >= STEAM_WATER_G).also { step ->
                step.weigh?.let { if (liquid.containsMatchIn(it.label)) water += it.grams }
            }
        }
    }

    fun convert(line: String, varoma: Boolean = false): Step {
        val text = line.trim()
        val manual = Step(text)
        weigh.matchEntire(text)?.let {
            val grams = it.groupValues[1].toInt()
            val name = it.groupValues[2]
            if (grams in 1..RecipeAdjustments.MAX_GRAMS && name.none(Char::isDigit) && !elsewhere.containsMatchIn(name))
                return Step(text, weigh = Weigh(name, grams))
            return manual
        }
        val vapour = steam.matchEntire(text)
        if (vapour != null) {
            val minutes = vapour.groupValues[1].toInt()
            return if (varoma && minutes > 0) checked(text, StepMachine(StepProgram.STEAM, minutes * 60)) else manual
        }
        val (minutes, seconds, temp, inverse, speed) = setting.matchEntire(text)?.destructured ?: return manual
        val duration = (minutes.toIntOrNull() ?: 0) * 60 + (seconds.toIntOrNull() ?: 0)
        if (duration == 0) return manual
        val dough = speed.equals("pétrin", ignoreCase = true)
        val m = if (dough || knead.containsMatchIn(text)) {
            if (speed.isNotEmpty() && !dough || temp.isNotEmpty() || inverse.isNotEmpty()) return manual
            StepMachine(StepProgram.KNEAD, duration)
        } else {
            if (speed.isEmpty() || temp.isNotEmpty() && temp.toInt() == 0) return manual
            // Vitesse cuillère du Thermomix : vitesse 1 en sens inverse sur le Connect (choix du propriétaire).
            val spoon = speed.toIntOrNull() == null
            StepMachine(seconds = duration, speed = speed.toIntOrNull() ?: 1, tempC = temp.toIntOrNull() ?: 0,
                reverse = spoon || inverse.isNotEmpty())
        }
        return checked(text, m)
    }

    /** Un réglage que le Connect refuse reste en texte. Les autres se vérifient toujours avant le départ. */
    private fun checked(text: String, m: StepMachine): Step {
        val robot = RobotProfiles.MC_CONNECT
        if (RecipeCompat.stepReason(m, robot) != null || m.violations(robot).isNotEmpty()) return Step(text)
        return Step(text, m, needsReview = true, reviewAlone = true)
    }

    fun paste(text: String): Cookomix.Imported {
        require(text.length <= 64000)
        val p = PastedText.parse(text)
        return Cookomix.Imported(p.title, p.servings, 0, p.ingredients, p.steps, null, "")
    }

    fun draft(data: Cookomix.Imported): Recipe {
        require(data.steps.size in 1..200 && data.ingredients.size <= 300)
        val id = data.source.ifEmpty { data.title.trim().lowercase() + data.steps.joinToString("\n") }
        val items = data.ingredients.mapNotNull(UserRecipes::ingredient)
        return Recipe(id = "perso-web-" + UUID.nameUUIDFromBytes(id.toByteArray()), title = data.title,
            source = RecipeSource.USER, notes = data.source, servings = data.servings.takeIf { it in 1..20 } ?: 4,
            totalMinutes = data.totalMinutes.takeIf { it in 0..600 } ?: 0,
            ingredients = if (items.isEmpty()) emptyList() else listOf(IngredientGroup(items = items)),
            steps = convertAll(data.steps))
    }
}

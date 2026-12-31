package app.toque.core.recipes

import app.toque.core.robot.RecipeCompat
import app.toque.core.robot.RobotProfiles
import java.util.UUID

/** Aucune approximation de vitesse, température ou accessoire. Une ligne ambiguë reste manuelle. */
object ConnectImport {
    private val setting = Regex("""(?i)^(?:(?:mélanger|mixer|cuire|chauffer|remuer|pétrir|pétrin|malaxer||⌁)\s*(?:pendant\s+)?/?\s*)?(?:(\d{1,3})\s*(?:min(?:utes?)?|mn)\b\s*)?(?:(\d{1,4})\s*(?:sec(?:ondes?)?|s)\b\s*)?(?:[/ ,à]*(\d{2,3})\s*(?:°\s*c?|degrés))?(?:[/ ,]*(sens inverse|inverse|⟲|))?(?:[/ ,]*(?:vit(?:esse)?\.?)\s*(\d{1,2}))?\.?$""")
    private val weigh = Regex("""(?i)^(?:ajouter|peser|mettre|verser)\s+(\d{1,4})\s*(?:g|grammes?)\s+(.+)$""")
    private val knead = Regex("""(?i)^(pétrir|pétrin|malaxer||⌁)""")

    fun convert(line: String): Step {
        val text = line.trim()
        val manual = Step(text)
        weigh.matchEntire(text)?.let {
            val grams = it.groupValues[1].toInt()
            val name = it.groupValues[2]
            if (grams in 1..RecipeAdjustments.MAX_GRAMS && name.none(Char::isDigit))
                return Step(text, weigh = Weigh(name, grams))
            return manual
        }
        val (minutes, seconds, temp, inverse, speed) = setting.matchEntire(text)?.destructured ?: return manual
        val duration = (minutes.toIntOrNull() ?: 0) * 60 + (seconds.toIntOrNull() ?: 0)
        if (duration == 0) return manual
        val m = if (knead.containsMatchIn(text)) {
            if (speed.isNotEmpty() || temp.isNotEmpty() || inverse.isNotEmpty()) return manual
            StepMachine(StepProgram.KNEAD, duration)
        } else {
            if (speed.isEmpty() || temp.isNotEmpty() && temp.toInt() == 0) return manual
            StepMachine(seconds = duration, speed = speed.toInt(), tempC = temp.toIntOrNull() ?: 0, reverse = inverse.isNotEmpty())
        }
        val robot = RobotProfiles.MC_CONNECT
        if (RecipeCompat.stepReason(m, robot) != null || m.violations(robot).isNotEmpty()) return manual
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
            steps = data.steps.map(::convert))
    }
}

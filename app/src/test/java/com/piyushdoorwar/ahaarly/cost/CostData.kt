package com.piyushdoorwar.ahaarly.cost

import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import com.piyushdoorwar.ahaarly.core.model.MyFood
import java.awt.Color
import java.awt.Font
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

/** CM-03: everything here is invented. No personal log or real user's data. */
object CostData {
    val heavyProfile = AboutMe(
        birthYear = 1990, sex = "female", goal = "lose", calorieTarget = 1800, proteinTarget = 90,
        notes = "Invented profile: vegetarian on weekdays, eats rice at night, walks every morning, " +
            "prefers home cooked food and little oil, drinks two cups of tea with milk and no sugar.",
        foodPreferences = FoodPreferences(diet = "vegetarian", avoidedFoods = listOf("invented bitter melon fry")),
    )

    private val kinds = listOf("oat porridge", "lentil dal", "millet roti", "curd rice", "paneer curry",
        "vegetable upma", "sprout salad", "banana shake", "idli plate", "peanut chutney")
    private val brands = listOf("Fizzlo", "Orchardly", "Grainby", "Dairo")

    fun savedFoods(count: Int): List<MyFood> = (0 until count).map { i ->
        MyFood(name = "Invented ${kinds[i % kinds.size]} ${i + 1}", brand = brands[i % brands.size],
            aliases = listOf("my ${kinds[i % kinds.size]} ${i + 1}"), portion = 100.0, unit = "g",
            nutrients = mapOf("kcal" to 150.0 + i, "protein_g" to 6.0, "carbs_g" to 20.0, "fat_g" to 5.0))
    }

    /** Invented settled exchanges: what I said and what was answered. */
    fun exchanges(count: Int): List<Pair<String, String>> = (1..count).map { i ->
        "For an earlier meal I had ${1 + i % 3} servings of ${kinds[i % kinds.size]} with a small bowl of curd." to
            "Noted. ${1 + i % 3} servings of ${kinds[i % kinds.size]} and curd, about ${250 + 20 * i} kcal in all."
    }

    /** A label the on-device rules do not accept (two columns), so Claude reads its text (S6). */
    const val UNCLEAR_LABEL = "Grainby Oat Clusters\nNutrition information\nPer 100 g   Per serving 40 g\n" +
        "Energy (kcal) 420 168\nProtein (g) 9 3.6\nCarbohydrate (g) 66 26.4\nTotal fat (g) 13 5.2\nNet weight 300 g"

    /** A label the rules read by themselves (CM-07: no AI request). */
    const val CLEAR_LABEL = "Per 100 g\nEnergy 400 kcal\nProtein 10 g\nCarbohydrate 60 g\nTotal fat 13 g"

    /** The size the app sends (CL-09): long edge at most 1568, JPEG quality 85. */
    fun photo(target: File, supplied: File?, label: Boolean): File {
        val image = if (supplied != null) {
            val source = requireNotNull(ImageIO.read(supplied)) { "a supplied photo could not be read" }
            val (width, height) = PhotoPolicy.dimensions(source.width, source.height)
            canvas(width, height).also { it.createGraphics().apply { drawImage(source, 0, 0, width, height, null); dispose() } }
        } else {
            val (width, height) = PhotoPolicy.dimensions(4000, 3000)
            canvas(width, height).also { if (label) drawLabel(it) else drawMeal(it) }
        }
        val writer = ImageIO.getImageWritersByFormatName("jpg").next()
        ImageIO.createImageOutputStream(target).use { out ->
            writer.output = out
            val params = writer.defaultWriteParam
            params.compressionMode = ImageWriteParam.MODE_EXPLICIT
            params.compressionQuality = 0.85f
            writer.write(null, IIOImage(image, null, null), params)
        }
        writer.dispose()
        return target
    }

    private fun canvas(width: Int, height: Int) = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)

    private fun drawMeal(image: BufferedImage) = image.createGraphics().run {
        color = Color(120, 90, 60); fillRect(0, 0, image.width, image.height)
        color = Color(235, 235, 228); fillOval(250, 100, 1000, 980)
        color = Color(222, 180, 110); fillOval(400, 250, 430, 430)
        color = Color(205, 140, 30); fillOval(820, 420, 320, 320)
        color = Color(248, 246, 238); fillOval(540, 700, 360, 270)
        color = Color(70, 140, 60); repeat(40) { fillOval(860 + it * 37 % 240, 470 + it * 53 % 220, 18, 14) }
        dispose()
    }

    private fun drawLabel(image: BufferedImage) = image.createGraphics().run {
        color = Color.WHITE; fillRect(0, 0, image.width, image.height)
        color = Color.BLACK
        font = Font(Font.SANS_SERIF, Font.PLAIN, 56)
        UNCLEAR_LABEL.lines().forEachIndexed { i, line -> drawString(line, 120, 160 + i * 110) }
        dispose()
    }
}

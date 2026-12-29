package com.piyushdoorwar.ahaarly.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Spec 37 UC-33: the shared rules a scan of the sources can hold. */
class UiConventionsTest {
    private val root = "src/main/java/com/piyushdoorwar/ahaarly/ui".let { relative ->
        listOf(File(relative), File("app", relative)).first { it.isDirectory }
    }
    private val sources = root.walkTopDown().filter { it.extension == "kt" }.associate { it.name to it.readText() }
    private fun filesWith(text: String) = sources.filterValues { text in it }.keys.sorted()

    @Test fun `UC-31 every amount is typed in the one number field`() {
        assertEquals(listOf("NumberField.kt"), filesWith("KeyboardType.Decimal"))
        // Digits that are not amounts: a barcode and a birth year.
        assertEquals(listOf("BarcodeLookup.kt", "BarcodeNudge.kt", "ProfileScreen.kt"), filesWith("KeyboardType.Number"))
        val amounts = Regex("(?:Outlined|Limited)TextField\\((quantity|amount|portion|equivalent|bottle|glass|calories|protein|fluids|steps),")
        // A meal plan item's portion is words such as "2 small bowls".
        assertEquals(listOf("PlanItemEditor.kt"), sources.filterValues { amounts.containsMatchIn(it) }.keys.sorted())
    }

    /** The call's own text, from its name to the matching bracket. */
    private fun calls(source: String, name: String): List<String> = Regex("(?<![A-Za-z])" + name + "\\(").findAll(source).map { match ->
        var depth = 0
        val end = (match.range.last until source.length).first { i ->
            when (source[i]) { '(' -> depth++; ')' -> depth-- }
            depth == 0
        }
        source.substring(match.range.first, end + 1)
    }.toList()

    @Test fun `UC-25 a dialog holds at most one text field, and item actions are never a floating menu`() {
        val field = Regex("(OutlinedTextField|LimitedTextField|NumberField|PickedDateField|PickedTimeField|SelectField)\\(")
        sources.forEach { (file, source) ->
            calls(source, "AskDialog").forEach { assertTrue("$file: ${it.take(80)}", field.findAll(it).count() <= 1) }
        }
        // Dropdowns of a form field: the meal in the entry editor, and the shared select.
        assertEquals(listOf("ProposalUi.kt", "SelectField.kt"), filesWith("DropdownMenu("))
        val sheets = mapOf("DrinkLogScreen.kt" to "Add drink", "DrinkProposalEditor.kt" to "Amount drunk", "PackagedPortion.kt" to "Log packaged food",
            "LocalLabelEditorDialog.kt" to "Read from label", "PlanItemEditor.kt" to "Portion", "ChosenFoodFlow.kt" to "Amount eaten",
            "FoodPreferencesFields.kt" to "Search countries")
        sheets.forEach { (file, text) -> assertTrue(file, calls(sources.getValue(file), "FormSheet").any { text in it }) }
        listOf("MyFoodEditor.kt", "ProposalUi.kt").forEach { assertTrue(it, "FullHeightSheet(" in sources.getValue(it)) }
    }

    @Test fun `UC-30 every question uses the shared dialog, with a safe answer beside the act`() {
        val main = File(root.parentFile, "MainActivity.kt").readText()
        assertEquals(listOf("AskDialog.kt"), filesWith("AlertDialog("))
        assertTrue("AlertDialog(" !in main)
        (sources + ("MainActivity.kt" to main)).filterKeys { it != "AskDialog.kt" }.forEach { (file, source) ->
            calls(source, "AskDialog").forEach { dialog ->
                assertTrue("$file has no act: ${dialog.take(80)}", "confirmButton" in dialog)
                // Only a notice with nothing to choose has a single button.
                if ("dismissButton" !in dialog) assertTrue("$file: ${dialog.take(80)}", "Got it" in dialog || "\"OK\"" in dialog || "\"Close\"" in dialog)
            }
        }
    }

    @Test fun `UC-29 Retry is the button, and a failure never says failed, invalid or Something went wrong`() {
        val app = root.parentFile.walkTopDown().filter { it.extension == "kt" && ("/ui/" in it.path || "/core/billing/" in it.path || "/core/update/" in it.path || it.name == "MainActivity.kt") }
        val buttons = Regex("Text\\(\"(Try again|Yes|No|Submit)\"\\)|(TRY_AGAIN = |-> )\"Try again\"")
        val sentences = Regex("\"[^\"\\n]*(Something went wrong|\\bfailed\\.|[Cc]ould not |\\bis invalid\\b)[^\"\\n]*\"")
        val found = app.flatMap { file -> file.readLines().filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }
            .mapNotNull { line -> (buttons.find(line) ?: sentences.find(line))?.let { "${file.name}: ${it.value}" } } }.toList()
        assertEquals(emptyList<String>(), found)
    }

    @Test fun `UC-32 list rows end with the three-dot button, and a long press opens the same sheet`() {
        mapOf("FoodLogScreen.kt" to "private fun LogEntryRow(", "MyFoodsScreen.kt" to "private fun SavedFoodRow(", "ChatMenu.kt" to "fun ChatMenu(").forEach { (file, start) ->
            val row = sources.getValue(file).substringAfter(start)
            val press = row.indexOf("onLongClick = {")
            val more = row.indexOf("AppIcons.more")
            val sheet = row.indexOf("ActionSheet(")
            assertTrue(file, press in 0 until more && more < sheet)
            assertTrue(file, "Options for $" in row)
        }
    }

    @Test fun `QR-07 every free text field has a limit, except searches and digits`() {
        val plain = sources.filterKeys { it != "LimitedTextField.kt" && it != "NumberField.kt" }
            .flatMap { (file, source) -> calls(source, "OutlinedTextField").map { file to it } }
        val unlimited = plain.filterNot { (_, call) -> "limited(" in call || listOf("onValueChange = {}", "Search", "Barcode number", "barcode", "Birth year", "voucher", "Voucher", "gap.label").any { it in call } }
        assertEquals(emptyList<String>(), unlimited.map { (file, call) -> "$file: ${call.take(80)}" })
    }
}

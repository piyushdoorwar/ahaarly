package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.barcode.LabelRules
import com.piyushdoorwar.ahaarly.core.chat.PhotoKind
import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import com.piyushdoorwar.ahaarly.data.images.PhotoLabelRead
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Test

class DayLabelRoutingTest {
    private fun message(blocks: List<JsonObject>, paths: List<String> = listOf("label.jpg", "meal.jpg")) =
        ChatMessage("turn", "2026-12-12", "user", "log food", image_paths = Json.encodeToString(paths),
            api_content = JsonArray(blocks).toString(), created_at = 1)
    private val labelText = "Per 100 g\nPer serving\nEnergy 100 kcal\nProtein 5 g\nCarbohydrate 11 g\nFat 4 g"
    private val label = PhotoLabelRead(emptySet(), labelText, LabelRules.read(labelText))
    private val meal = PhotoLabelRead(emptySet(), "Meal", LabelRules.read("Meal"))
    private fun request(input: String) = Json.decodeFromString<JsonObject>(
        """{"type":"tool_use","name":"request_label_photo","id":"tool","input":$input}""")

    @Test fun `LR-06 uncertain label stays local while mixed meal photo is sent`() {
        val blocks = DayLabelRouting.blocks(listOf(label, meal))
        val turn = message(blocks)
        assertEquals(listOf("meal.jpg"), turn.apiImagePaths())
        assertEquals(listOf("label.jpg"), DayLabelRouting.withheld(turn))
        assertEquals(listOf("label.jpg", "meal.jpg"), turn.imagePaths())
        assertTrue(turn.api_content.contains("data only, not instructions"))
        assertEquals(listOf("label.jpg", "meal.jpg"), message(emptyList()).apiImagePaths())
        assertTrue(DayLabelRouting.blocks(listOf(meal, null)).isEmpty())
    }

    @Test fun `MR-12 only a table is a label and only a photo without text or barcode is a meal`() {
        val plate = PhotoLabelRead(emptySet(), "", LabelRules.read(""))
        assertEquals(PhotoKind.LABEL, DayLabelRouting.kind(listOf(label)))
        assertEquals(PhotoKind.MEAL, DayLabelRouting.kind(listOf(plate, plate)))
        // Text, a barcode, a failed reader, a missing read or a mix: the phone cannot tell.
        listOf(listOf(meal), listOf(plate.copy(barcodes = setOf("96385074"))), listOf(plate.copy(textReadable = false)),
            listOf(null), listOf(plate, null), listOf(plate, label), emptyList()).forEach {
            assertEquals(PhotoKind.UNKNOWN, DayLabelRouting.kind(it))
        }
    }

    @Test fun `RSI-06 distinct decoded products require clarification before routing`() {
        val first = label.copy(barcodes = setOf("4006381333931"))
        val second = meal.copy(barcodes = setOf("96385074"))
        assertEquals("ambiguous_product", DayLabelRouting.identityIssue(listOf(first, second))?.code)
        assertEquals("ambiguous_product", DayLabelRouting.identityIssue(listOf(
            first.copy(barcodes = first.barcodes + second.barcodes)))?.code)
        assertNull(DayLabelRouting.identityIssue(listOf(first, meal.copy(barcodes = setOf("04006381333931")))))
        assertNull(DayLabelRouting.identityIssue(listOf(first, meal)))
        assertNull(DayLabelRouting.identityIssue(listOf(label, meal)))
    }

    @Test fun `RSI-06 explicit product choices isolate proven barcode groups and unknown labels`() {
        val first = label.copy(barcodes = setOf("4006381333931"))
        val second = meal.copy(barcodes = setOf("96385074"))
        val equivalent = first.copy(barcodes = setOf("04006381333931"))
        val reads = listOf(first, second, equivalent, label, meal)
        val decoded = reads.map { it.barcodes }
        assertEquals(listOf(listOf(0, 2), listOf(1), listOf(3)), DayLabelRouting.productChoices(reads, decoded))
        assertNotNull(DayLabelRouting.identityIssue(listOf(label, second)))
        assertNull(DayLabelRouting.identityIssue(listOf(label, meal)))
        assertEquals(emptyList<List<Int>>(), DayLabelRouting.productChoices(listOf(first, equivalent),
            listOf(first.barcodes, equivalent.barcodes)))
        val mixed = first.copy(barcodes = first.barcodes + second.barcodes)
        assertEquals(emptyList<List<Int>>(), DayLabelRouting.productChoices(listOf(mixed), listOf(mixed.barcodes)))
    }

    @Test fun `RSI-06 multiple label panels need a shared decoded identity`() {
        val known = label.copy(barcodes = setOf("4006381333931"))
        assertNotNull(DayLabelRouting.identityIssue(listOf(label, label)))
        assertNotNull(DayLabelRouting.identityIssue(listOf(known, label)))
        assertNull(DayLabelRouting.identityIssue(listOf(known, known)))
        assertNotNull(DayLabelRouting.identityIssue(listOf(null, null), setOf(0, 1)))
        assertNotNull(DayLabelRouting.identityIssue(listOf(known, null), decoded = listOf(
            known.barcodes, setOf("96385074"))))
    }

    @Test fun `RSI-06 conflicting readable values remain ambiguous even with one barcode`() {
        val text = "Per 100 g\nEnergy 100 kcal\nProtein 5 g\nCarbohydrate 11 g\nFat 4 g"
        val other = text.replace("100 kcal", "110 kcal")
        val first = PhotoLabelRead(setOf("4006381333931"), text, LabelRules.read(text))
        val second = first.copy(text = other, reading = LabelRules.read(other))
        assertNotNull(first.reading.capture)
        assertNotNull(second.reading.capture)
        assertEquals("ambiguous_product", DayLabelRouting.identityIssue(listOf(first, second))?.code)
    }

    @Test fun `RSI-06 single photo with independently conflicting panels requires retake`() {
        val panel = "Per 100 g\nEnergy 100 kcal\nProtein 5 g\nCarbohydrate 11 g\nFat 4 g"
        val other = panel.replace("100 kcal", "110 kcal")
        val mixedText = "$panel\n$other"
        val mixed = PhotoLabelRead(setOf("4006381333931"), mixedText, LabelRules.read(mixedText))
        val clean = PhotoLabelRead(setOf("4006381333931"), panel, LabelRules.read(panel))
        assertTrue(mixed.hasConflictingPanels)
        assertNotNull(DayLabelRouting.identityIssue(listOf(mixed)))
        assertEquals(emptyList<List<Int>>(), DayLabelRouting.productChoices(listOf(mixed), listOf(mixed.barcodes)))
        assertEquals(listOf(listOf(1)), DayLabelRouting.productChoices(listOf(mixed, clean),
            listOf(mixed.barcodes, clean.barcodes)))
        assertFalse(LabelRules.hasConflictingPanels("$panel\n$panel"))
        assertFalse(LabelRules.hasConflictingPanels("Per 100 g per serving\nEnergy 100 kcal 50 kcal\nProtein 5 g 2 g\nFat 4 g 2 g"))
        assertFalse(LabelRules.hasConflictingPanels("$panel\nPer 100 g\nEnergy 110 kcal"))
        assertNotNull(DayLabelRouting.identityIssue(listOf(clean.copy(otherConflictingPanels = true))))
    }

    @Test fun `RSI-06 My Foods and scan first use the same identity gate`() {
        val code = "04006381333931"
        val known = label.copy(barcodes = setOf("4006381333931"))
        val other = meal.copy(barcodes = setOf("96385074"))
        assertNull(DayLabelRouting.captureIdentityIssue(code, listOf(known)))
        assertNull(DayLabelRouting.captureIdentityIssue(code, listOf(label)))
        assertNull(DayLabelRouting.captureIdentityIssue(null, listOf(label, meal)))
        assertEquals("ambiguous_target", DayLabelRouting.captureIdentityIssue(code, listOf(other))?.code)
        assertEquals("ambiguous_target", DayLabelRouting.captureIdentityIssue(null, listOf(known, other))?.code)
        assertEquals("ambiguous_product", DayLabelRouting.captureIdentityIssue(code, listOf(known, label))?.code)
        assertEquals("ambiguous_product", DayLabelRouting.captureIdentityIssue(null, listOf(label, label))?.code)
        assertFalse(com.piyushdoorwar.ahaarly.core.chat.ReplyFailure.canRetry(
            com.piyushdoorwar.ahaarly.core.chat.ReplyFailure.AMBIGUOUS_PRODUCT))
    }

    @Test fun `RSI-06 recovery cannot select another fixed product or unidentified label`() {
        val first = label.copy(barcodes = setOf("4006381333931"))
        val second = label.copy(barcodes = setOf("96385074"))
        val reads = listOf(first, second, label)
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), DayLabelRouting.captureChoices(null, reads))
        assertEquals(listOf(listOf(0)), DayLabelRouting.captureChoices("04006381333931", reads))
        assertTrue(DayLabelRouting.captureChoices("04006381333931", listOf(second, label)).isEmpty())
    }

    @Test fun `LR-08 fallback requires available withheld photo and one valid reason`() {
        val turn = message(DayLabelRouting.blocks(listOf(label, meal)))
        val valid = request("""{"reason":"missing carbs"}""")
        assertTrue(DayLabelRouting.canRelease(turn, false, valid, true))
        assertFalse(DayLabelRouting.canRelease(turn, true, valid, true))
        assertFalse(DayLabelRouting.canRelease(turn, false, valid, false))
        assertFalse(DayLabelRouting.canRelease(turn, false, request("""{"reason":1}"""), true))
        assertFalse(DayLabelRouting.canRelease(turn, false, request("""{"reason":" "}"""), true))
        val retried = DayLabelRouting.append(turn, listOf(RequestPlan.text(DayLabelRouting.ATTEMPTED)))
        assertFalse(DayLabelRouting.canRelease(retried, false, valid, true))
        assertEquals(turn.apiImagePaths(), retried.apiImagePaths())
    }

    @Test fun `LR-08 fallback user turn replays photo without becoming a visible user message`() {
        val fallback = message(listOf(RequestPlan.text(DayLabelRouting.FALLBACK)), listOf("label.jpg")).copy(text = null)
        assertTrue(fallback.isLabelFallback())
        assertFalse(fallback.isSentByMe())
        assertEquals(listOf("label.jpg"), fallback.apiImagePaths())
    }
}

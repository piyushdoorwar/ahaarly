package com.piyushdoorwar.ahaarly.core.lookup

import java.io.File
import java.time.LocalDate
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HealthPermissionTest {
    @Test fun `RL-15 manifest declares exactly eight health permissions`() {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/AndroidManifest.xml"))
        val nodes = document.getElementsByTagName("uses-permission")
        val actual = (0 until nodes.length).map {
            nodes.item(it).attributes.getNamedItem("android:name").nodeValue
        }.filter { it.startsWith("android.permission.health.") }.toSet()
        assertEquals(setOf("WRITE_NUTRITION", "READ_NUTRITION", "READ_HYDRATION", "WRITE_HYDRATION",
            "READ_WEIGHT", "READ_HEIGHT", "READ_STEPS", "READ_ACTIVE_CALORIES_BURNED")
            .map { "android.permission.health.$it" }.toSet(), actual)
    }

    @Test fun `HX-01 HX-02 old settings are ignored and tool schema matches supported kinds`() {
        val expected = setOf("weight", "height", "steps", "active_calories")
        assertEquals(expected, HealthKind.entries.map { it.key }.toSet())
        assertNull(HealthKind.of("body_fat"))
        assertNull(HealthKind.of("exercise"))
        val schema = Json.parseToJsonElement(File("src/main/assets/get_health_data.json").readText()).jsonObject
        val kinds = schema.getValue("input_schema").jsonObject.getValue("properties").jsonObject
            .getValue("kinds").jsonObject.getValue("items").jsonObject.getValue("enum").jsonArray
        assertEquals(expected, kinds.map { it.jsonPrimitive.content }.toSet())
    }

    @Test fun `HX-07 legacy history grant cannot extend the read window`() {
        val today = LocalDate.of(2026, 12, 10)
        assertNull(Lookups.legacyHistoryLimit(emptySet(), today))
        assertEquals(today.minusDays(30), Lookups.legacyHistoryLimit(
            setOf("android.permission.health.READ_HEALTH_DATA_HISTORY"), today))
    }
}

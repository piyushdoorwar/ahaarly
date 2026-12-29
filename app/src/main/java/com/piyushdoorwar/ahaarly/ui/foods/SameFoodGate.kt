package com.piyushdoorwar.ahaarly.ui.foods

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.SameFood
import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing

/** MF-20: stands between a new food's Save and the save, and asks when the same food is already there. */
internal class SameFoodGate {
    internal class Question(val food: MyFood, val saved: FoodReference, val keepBoth: () -> Unit)
    var question by mutableStateOf<Question?>(null)
    /** The food being updated instead, in the Changes to saved food review. */
    var updating by mutableStateOf<Question?>(null)

    /** Runs [save] at once unless [food] is new and already saved. */
    fun check(food: MyFood, id: String?, foods: List<FoodReference>, save: () -> Unit) {
        val same = if (id == null) SameFood.find(food, foods) else null
        if (same == null) save() else question = Question(food, same, save)
    }
}

@Composable
internal fun SameFoodQuestions(gate: SameFoodGate, busy: Boolean, saveError: String?, onUpdate: (MyFood, FoodReference) -> Unit) {
    gate.question?.let { asked ->
        AskDialog(onDismissRequest = { gate.question = null }, title = { Text("You already have ${asked.saved.food.name.orEmpty()}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                    Text(SameFood.line("Saved", asked.saved.food))
                    Text(SameFood.line("New", asked.food))
                }
            },
            confirmButton = { TextButton(onClick = { gate.question = null; gate.updating = asked }) { Text("Update saved food") } },
            dismissButton = {
                FlowRow {
                    TextButton(onClick = { gate.question = null }) { Text("Cancel") }
                    TextButton(onClick = { gate.question = null; asked.keepBoth() }) { Text("Keep both") }
                }
            })
    }
    gate.updating?.let { asked ->
        MyFoodEditor(SameFood.update(asked.saved.food, asked.food), title = "Update saved food", saved = asked.saved.food, busy = busy, saveError = saveError,
            onDismiss = { gate.updating = null }, onSave = { onUpdate(it, asked.saved) })
    }
}

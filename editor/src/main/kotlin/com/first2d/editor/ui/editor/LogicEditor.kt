package com.first2d.editor.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.first2d.core.editor.SceneEdit
import com.first2d.core.model.Component
import com.first2d.core.model.GameObject
import com.first2d.core.model.logic
import com.first2d.editor.design.F2Dialog
import com.first2d.editor.design.F2Icon
import com.first2d.editor.design.HintText
import com.first2d.editor.design.Icon
import com.first2d.editor.design.IconButtonF2
import com.first2d.editor.design.MenuRow
import com.first2d.editor.design.NumberField
import com.first2d.editor.design.PrimaryButton
import com.first2d.editor.design.SecondaryButton
import com.first2d.editor.design.Space
import com.first2d.editor.design.f2d
import com.first2d.editor.state.EditorState

/**
 * Visual logic editor.
 *
 * A rule is "when X happens, do Y to object Z". Triggers and actions are fixed
 * enums rather than free-form scripts so a level cannot be broken by a typo,
 * and so the exported runtime can evaluate rules without an interpreter.
 */
@Composable
fun LogicEditor(state: EditorState, obj: GameObject) {
    val logic = obj.logic() ?: return
    var pickerRuleIndex by remember { mutableStateOf<Int?>(null) }
    var targetPickerRuleIndex by remember { mutableStateOf<Int?>(null) }

    fun update(ruleIndex: Int, block: (Component.LogicRule) -> Component.LogicRule) {
        val rules = logic.rules.toMutableList()
        rules[ruleIndex] = block(rules[ruleIndex])
        state.edit(SceneEdit.AddComponent(obj.id, logic.copy(rules = rules)), recordHistory = false)
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = 4.dp)) {
        if (logic.rules.isEmpty()) {
            HintText("No rules yet. Add one to open gates, hide pickups, or enable a boss when every coin is collected.")
        }
        for ((index, rule) in logic.rules.withIndex()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(f2d.surfaceSunken)
                    .border(1.dp, f2d.panelBorder, RoundedCornerShape(8.dp))
                    .padding(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(F2Icon.Node, size = 13.dp, tint = f2d.accent)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "When ${Component.LogicRule.triggerLabel(rule.trigger)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = f2d.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    IconButtonF2(F2Icon.Trash, size = 22.dp, iconSize = 12.dp, danger = true, onClick = {
                        val rules = logic.rules.filterIndexed { i, _ -> i != index }
                        state.edit(SceneEdit.AddComponent(obj.id, logic.copy(rules = rules)))
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    Icon(F2Icon.ArrowRight, size = 13.dp, tint = f2d.textTertiary)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        Component.LogicRule.actionLabel(rule.action),
                        style = MaterialTheme.typography.labelMedium,
                        color = f2d.textSecondary,
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                val next = Component.LogicRule.ACTIONS[(Component.LogicRule.ACTIONS.indexOf(rule.action) + 1) % Component.LogicRule.ACTIONS.size]
                                update(index) { it.copy(action = next) }
                            },
                    )
                    Text("tap to change", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    Icon(F2Icon.Box, size = 13.dp, tint = f2d.textTertiary)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        state.scene?.objectById(rule.targetObjectId ?: "")?.name ?: "No target selected",
                        style = MaterialTheme.typography.labelMedium,
                        color = f2d.accent,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { targetPickerRuleIndex = index },
                    )
                }
                if (rule.trigger == Component.LogicRule.TRIGGER_COINS) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Text("Threshold", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                        Spacer(Modifier.width(6.dp))
                        NumberField(
                            value = rule.threshold.toFloat(),
                            onValueChange = { v -> update(index) { it.copy(threshold = v.toInt().coerceIn(1, 999)) } },
                            modifier = Modifier.width(64.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("coins", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    }
                }
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SecondaryButton("Change trigger", {
                        pickerRuleIndex = index
                    }, modifier = Modifier.weight(1f), icon = F2Icon.Bolt)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        PrimaryButton(
            "Add rule",
            {
                val rules = logic.rules + Component.LogicRule(
                    trigger = Component.LogicRule.TRIGGER_COINS,
                    action = Component.LogicRule.ACTION_DISABLE,
                    targetObjectId = obj.id,
                )
                state.edit(SceneEdit.AddComponent(obj.id, logic.copy(rules = rules)))
            },
            modifier = Modifier.fillMaxWidth(),
            icon = F2Icon.Add,
        )
    }

    pickerRuleIndex?.let { index ->
        val rule = logic.rules.getOrNull(index) ?: return@let
        F2Dialog(title = "When should this fire?", onDismiss = { pickerRuleIndex = null }, icon = F2Icon.Bolt) {
            Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                for (trigger in Component.LogicRule.TRIGGERS) {
                    MenuRow(
                        Component.LogicRule.triggerLabel(trigger),
                        F2Icon.Bolt,
                        {
                            update(index) { it.copy(trigger = trigger) }
                            pickerRuleIndex = null
                        },
                        selected = rule.trigger == trigger,
                    )
                }
            }
        }
    }

    targetPickerRuleIndex?.let { index ->
        F2Dialog(title = "Act on which object?", onDismiss = { targetPickerRuleIndex = null }, icon = F2Icon.Box) {
            val objects = state.scene?.objects.orEmpty()
            Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                for (candidate in objects) {
                    if (candidate.id == obj.id) continue
                    MenuRow(
                        candidate.name,
                        F2Icon.Box,
                        {
                            update(index) { it.copy(targetObjectId = candidate.id) }
                            targetPickerRuleIndex = null
                        },
                        subtitle = "Layer ${candidate.layer} · ${candidate.components.size} components",
                    )
                }
                if (objects.size <= 1) {
                    HintText("Add more objects to have something to control.")
                }
            }
        }
    }
}

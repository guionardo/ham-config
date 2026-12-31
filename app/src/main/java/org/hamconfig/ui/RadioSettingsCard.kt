package org.hamconfig.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.hamconfig.R
import org.hamconfig.config.ConfigSettingIds
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioSettingField
import kotlin.math.roundToInt

@Composable
internal fun RadioSettingsCard(
    configuration: RadioConfiguration,
    enabled: Boolean,
    onUpdate: (String, Int) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.section_settings), style = MaterialTheme.typography.titleMedium)
            Text(configuration.model.displayName, style = MaterialTheme.typography.bodyMedium)
            if (configuration.settings.isEmpty()) {
                Text(stringResource(R.string.settings_empty))
            }
            configuration.settings.forEach { field ->
                val update = { value: Int -> onUpdate(field.id, value) }
                when (field.id) {
                    ConfigSettingIds.SQUELCH -> SquelchControl(field, enabled, update)
                    ConfigSettingIds.BACKLIGHT_TIMEOUT -> {
                        val choices = (field.minValue..field.maxValue).map {
                            it to backlightLabel(it)
                        }
                        DropdownField(
                            label = stringResource(R.string.setting_backlight),
                            selectedLabel = backlightLabel(field.value),
                            options = choices,
                            enabled = enabled,
                            isError = field.value !in field.minValue..field.maxValue,
                            onSelect = update,
                        )
                    }
                    ConfigSettingIds.BEEP -> {
                        val checked = field.value == 1
                        Row(
                            modifier = Modifier.fillMaxWidth().toggleable(
                                value = checked,
                                enabled = enabled,
                                role = Role.Switch,
                                onValueChange = { update(if (it) 1 else 0) },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(R.string.setting_beep), modifier = Modifier.weight(1f))
                            Switch(checked = checked, enabled = enabled, onCheckedChange = null)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun backlightLabel(seconds: Int): String =
    if (seconds == 0) stringResource(R.string.setting_off)
    else stringResource(R.string.setting_seconds, seconds)

@Composable
private fun SquelchControl(field: RadioSettingField, enabled: Boolean, onUpdate: (Int) -> Unit) {
    var level by remember(field, enabled) { mutableIntStateOf(field.value) }
    val range = field.minValue..field.maxValue
    Column {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.setting_squelch), modifier = Modifier.weight(1f))
            Text(if (level == 0) stringResource(R.string.setting_off) else level.toString())
        }
        Slider(
            value = level.coerceIn(range).toFloat(),
            onValueChange = { level = it.roundToInt() },
            onValueChangeFinished = {
                if (level != field.value) onUpdate(level)
                level = field.value
            },
            enabled = enabled,
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = range.last - range.first - 1,
        )
        if (level !in range) {
            Text(
                stringResource(R.string.setting_range, range.first, range.last),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

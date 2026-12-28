package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.GenderOption
import com.example.ui.theme.LocalLoreColors

@Composable
fun GenderSelectorRow(
    selectedGender: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalLoreColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GenderOption.entries.forEach { option ->
            val selected = selectedGender.equals(option.key, ignoreCase = true)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (selected) extra.accent.copy(alpha = 0.2f) else extra.card,
                border = BorderStroke(
                    width = if (selected) 1.4.dp else 1.dp,
                    color = if (selected) extra.accent else extra.cardBorder,
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .testTag("gender_${option.key.lowercase()}")
                    .clickable {
                        onSelect(if (selected) "" else option.key)
                    },
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = option.symbol,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (selected) extra.accent else extra.textSecondary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else extra.textSecondary,
                    )
                }
            }
        }
    }
}

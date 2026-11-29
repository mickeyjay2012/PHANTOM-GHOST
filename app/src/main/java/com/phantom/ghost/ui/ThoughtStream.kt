package com.phantom.ghost.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp

@Composable
fun ThoughtStream(lines: List<String>, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.horizontalGradient(
                    listOf(
                        PhantomColors.PhantomCharcoal.copy(alpha = .72f),
                        PhantomColors.PhantomBlack,
                        PhantomColors.PhantomPurple.copy(alpha = .07f)
                    )
                ),
                PhantomShapes.Card
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(lines.takeLast(100)) { index, line ->
            val tag = when {
                line.startsWith("ACTION", ignoreCase = true) -> "ACTION"
                line.startsWith("THOUGHT", ignoreCase = true) -> "THOUGHT"
                else -> "OBSERVATION"
            }
            val body = line.substringAfter(":", line).trim()
            Row(
                modifier = Modifier.fillMaxWidth().glassCard().padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(tag, modifier = Modifier.padding(end = 12.dp), style = PhantomType.label, color = PhantomColors.GhostCyan)
                Text(body, style = PhantomType.data, color = PhantomColors.GhostWhite)
            }
        }
    }
}

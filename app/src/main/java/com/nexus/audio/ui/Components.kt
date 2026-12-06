package com.nexus.audio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable fun PageHeader(eyebrow: String, title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(eyebrow, color = Violet, style = MaterialTheme.typography.labelMedium)
        Text(title, style = MaterialTheme.typography.headlineLarge)
        Text(description, color = Muted, style = MaterialTheme.typography.bodyMedium)
    }
}
@Composable fun SectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge)
}
@Composable fun NexusPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = modifier.fillMaxWidth(), color = Panel, shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}
@Composable fun Artwork(modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(Raised, androidx.compose.ui.graphics.Color(0xFF211433)))), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(18.dp)) {
            val bars = listOf(.20f,.45f,.7f,.36f,.9f,.65f,.28f,.55f,.22f)
            val step = size.width / (bars.size + 1)
            bars.forEachIndexed { i, level ->
                val x = (i + 1) * step
                val half = size.height * level * .35f
                drawLine(Violet, Offset(x, size.height / 2 - half), Offset(x, size.height / 2 + half), strokeWidth = step * .35f, cap = StrokeCap.Round)
            }
        }
    }
}
@Composable fun EmptyPanel(title: String, description: String, action: String? = null, onAction: () -> Unit = {}) {
    NexusPanel {
        Artwork(Modifier.size(68.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(description, color = Muted)
        if (action != null) FilledTonalButton(onClick = onAction) { Text(action) }
    }
}
@Composable fun SettingRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, color = Muted, style = MaterialTheme.typography.bodyMedium)
        }
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.semantics { contentDescription = title })
    }
}

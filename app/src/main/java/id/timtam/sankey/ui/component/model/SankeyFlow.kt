package id.timtam.sankey.ui.component.model

import androidx.compose.ui.graphics.Color

data class SankeyFlow(
    val source: String,
    val target: String,
    val value: Double,
    val color: Color = Color.Gray
)

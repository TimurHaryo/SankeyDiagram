package id.timtam.sankey.ui.component.model

import androidx.compose.ui.graphics.Color

data class SankeyNode(
    val id: String,
    val name: String,
    val color: Color,
    val value: Double = 0.0
)

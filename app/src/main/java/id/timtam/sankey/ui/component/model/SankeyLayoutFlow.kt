package id.timtam.sankey.ui.component.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path

data class SankeyLayoutFlow(
    val flow: SankeyFlow,
    val path: Path,
    val color: Color
)

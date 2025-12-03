package id.timtam.sankey.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.timtam.sankey.ui.component.model.SankeyData
import id.timtam.sankey.ui.component.model.SankeyFlow
import id.timtam.sankey.ui.component.model.SankeyLayoutFlow
import id.timtam.sankey.ui.component.model.SankeyLayoutNode
import id.timtam.sankey.ui.component.model.SankeyNode

@Composable
fun SankeyDiagram(
    data: SankeyData,
    modifier: Modifier = Modifier,
    nodeWidth: Float = 20f,
    horizontalSpacing: Float = 200f,
    verticalSpacing: Float = 20f
) {
    val nodeLayouts = remember(data) {
        calculateNodeLayouts(
            data = data,
            nodeWidth = nodeWidth,
            horizontalSpacing = horizontalSpacing,
            verticalSpacing = verticalSpacing,
        )
    }
    val flowLayouts = remember(data, nodeLayouts) {
        calculateFlowLayouts(
            data = data,
            nodeLayouts = nodeLayouts,
        )
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Draw flows first (so they appear behind nodes)
        flowLayouts.forEach { flowLayout ->
            drawPath(
                path = flowLayout.path,
                color = flowLayout.color,
                style = Fill
            )
        }

        // Draw nodes
        nodeLayouts.forEach { nodeLayout ->
            drawRect(
                color = nodeLayout.node.color,
                topLeft = Offset(nodeLayout.x, nodeLayout.y),
                size = Size(nodeLayout.width, nodeLayout.height),
                style = Fill
            )
        }
    }
}

private fun calculateNodeLayouts(
    data: SankeyData,
    nodeWidth: Float,
    horizontalSpacing: Float,
    verticalSpacing: Float
): List<SankeyLayoutNode> {
    val nodeLayouts = mutableListOf<SankeyLayoutNode>()

    // Calculate dynamic levels using topological sorting
    val nodesByLevel = calculateNodeLevels(data)

    // Calculate node values (sum of incoming or outgoing flows)
    val nodeValues = mutableMapOf<String, Double>()
    data.nodes.forEach { node ->
        val incomingSum = data.flows.filter { it.target == node.id }.sumOf { it.value }
        val outgoingSum = data.flows.filter { it.source == node.id }.sumOf { it.value }
        nodeValues[node.id] = maxOf(incomingSum, outgoingSum)
    }

    // Position nodes
    nodesByLevel.forEach { (level, nodes) ->
        val x = level * horizontalSpacing
        var currentY = 0f

        nodes.forEach { node ->
            val value = nodeValues[node.id] ?: 0.0
            val height = maxOf(value.toFloat() / 10f, 1f) // Scale height based on value

            nodeLayouts.add(
                SankeyLayoutNode(
                    node = node,
                    x = x,
                    y = currentY,
                    width = nodeWidth,
                    height = height
                )
            )

            currentY += height + verticalSpacing
        }
    }

    return nodeLayouts
}

private fun calculateNodeLevels(data: SankeyData): Map<Int, List<SankeyNode>> {
    val nodesByLevel = mutableMapOf<Int, MutableList<SankeyNode>>()
    val nodeLevels = mutableMapOf<String, Int>()

    // Build adjacency list for the graph
    val adjacencyList = mutableMapOf<String, MutableList<String>>()
    val inDegree = mutableMapOf<String, Int>()

    // Initialize all nodes
    data.nodes.forEach { node ->
        adjacencyList[node.id] = mutableListOf()
        inDegree[node.id] = 0
    }

    // Build the graph and calculate in-degrees
    data.flows.forEach { flow ->
        adjacencyList[flow.source]?.add(flow.target)
        inDegree[flow.target] = inDegree[flow.target]!! + 1
    }

    // Find all nodes with in-degree 0 (root nodes)
    val queue = mutableListOf<String>()
    data.nodes.forEach { node ->
        if (inDegree[node.id] == 0) {
            queue.add(node.id)
            nodeLevels[node.id] = 0
        }
    }

    // Process nodes level by level using BFS-like approach
    while (queue.isNotEmpty()) {
        val currentNodeId = queue.removeAt(0)
        val currentLevel = nodeLevels[currentNodeId]!!

        // Process all neighbors
        adjacencyList[currentNodeId]?.forEach { neighborId ->
            // Update in-degree
            inDegree[neighborId] = inDegree[neighborId]!! - 1

            // Update the level of the neighbor
            val newLevel = currentLevel + 1
            nodeLevels[neighborId] = maxOf(nodeLevels[neighborId] ?: 0, newLevel)

            // If all dependencies are processed, add to queue
            if (inDegree[neighborId] == 0) {
                queue.add(neighborId)
            }
        }
    }

    // Handle any remaining nodes (in case of cycles or disconnected components)
    data.nodes.forEach { node ->
        if (node.id !in nodeLevels) {
            // Assign to level 0 if not processed
            nodeLevels[node.id] = 0
        }
    }

    // Group nodes by their calculated levels
    data.nodes.forEach { node ->
        val level = nodeLevels[node.id]!!
        nodesByLevel.getOrPut(level) { mutableListOf() }.add(node)
    }

    return nodesByLevel
}

private fun calculateFlowLayouts(
    data: SankeyData,
    nodeLayouts: List<SankeyLayoutNode>
): List<SankeyLayoutFlow> {
    val flowLayouts = mutableListOf<SankeyLayoutFlow>()
    val nodeLayoutMap = nodeLayouts.associateBy { it.node.id }

    // Track vertical positions for outgoing and incoming flows for each node
    val sourceVerticalOffsets = mutableMapOf<String, Float>()
    val targetVerticalOffsets = mutableMapOf<String, Float>()

    // Initialize vertical offsets for each node
    nodeLayouts.forEach { layout ->
        sourceVerticalOffsets[layout.node.id] = layout.y
        targetVerticalOffsets[layout.node.id] = layout.y
    }

    data.flows
        .sortedByDescending { it.value }
        .forEach { flow ->
            val sourceLayout = nodeLayoutMap[flow.source]
            val targetLayout = nodeLayoutMap[flow.target]

            if (sourceLayout != null && targetLayout != null) {
                val flowHeight = maxOf(flow.value.toFloat() / 10f, 5f)

                // Get current vertical positions
                val sourceY = sourceVerticalOffsets[flow.source]!!
                val targetY = targetVerticalOffsets[flow.target]!!

                val path = createFlowPath(
                    sourceLayout = sourceLayout,
                    targetLayout = targetLayout,
                    sourceY = sourceY,
                    targetY = targetY,
                    flowHeight = flowHeight
                )

                flowLayouts.add(
                    SankeyLayoutFlow(
                        flow = flow,
                        path = path,
                        color = flow.color.copy(alpha = 0.7f)
                    )
                )

                // Update vertical offsets for next flows
                sourceVerticalOffsets[flow.source] = sourceY + flowHeight
                targetVerticalOffsets[flow.target] = targetY + flowHeight
            }
        }

    return flowLayouts
}

fun createFlowPath(
    sourceLayout: SankeyLayoutNode,
    targetLayout: SankeyLayoutNode,
    sourceY: Float,
    targetY: Float,
    flowHeight: Float
): Path {
    val path = Path()

    // Source connection point (right side of source node)
    val sourceX = sourceLayout.x + sourceLayout.width
    val sourceBottomY = sourceY + flowHeight

    // Target connection point (left side of target node)
    val targetX = targetLayout.x
    val targetBottomY = targetY + flowHeight

    // Create curved path using cubic bezier
    val controlPoint1X = sourceX + (targetX - sourceX) / 2
    val controlPoint2X = sourceX + (targetX - sourceX) / 2

    // Top curve - from source top to target top
    path.moveTo(sourceX, sourceY)
    path.cubicTo(
        controlPoint1X, sourceY,
        controlPoint2X, targetY,
        targetX, targetY
    )

    // Right side - target connection
    path.lineTo(targetX, targetBottomY)

    // Bottom curve - from target bottom to source bottom
    path.cubicTo(
        controlPoint2X, targetBottomY,
        controlPoint1X, sourceBottomY,
        sourceX, sourceBottomY
    )

    // Left side - source connection
    path.lineTo(sourceX, sourceY)

    // Close path
    path.close()

    return path
}

@Composable
fun SankeyDiagramWithLabels(
    data: SankeyData,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            text = "Sankey Diagram Demo",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(16.dp)
        )

        SankeyDiagram(
            data = data,
            modifier = Modifier
                .fillMaxWidth()
                .height(400.dp)
        )

        // Legend
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Legend",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))

                data.nodes.forEach { node ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .drawBehind {
                                    drawRect(node.color)
                                }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = node.name, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Preview
@Composable
fun SankeyDiagramPreview() {
    // Sample data with multiple levels to demonstrate dynamic level calculation
    val sampleData = SankeyData(
        nodes = listOf(
            SankeyNode("revenue", "Revenue", Color(0xFF4CAF50)),
            SankeyNode("gross_profit", "Gross Profit", Color(0xFF8BC34A)),
            SankeyNode("operating_profit", "Operating Profit", Color(0xFF2196F3)),
            SankeyNode("cost_of_revenue", "Cost of Revenue", Color(0xFFFF5722)),
            SankeyNode("operating_expenses", "Operating Expenses", Color(0xFFFF9800)),
            SankeyNode("rd_expenses", "R&D Expenses", Color(0xFFE91E63)),
            SankeyNode("sales_expenses", "Sales Expenses", Color(0xFF9C27B0)),
            SankeyNode("net_profit", "Net Profit", Color(0xFF00BCD4))
        ),
        flows = listOf(
            // Revenue flows
            SankeyFlow("revenue", "cost_of_revenue", 300.0, Color(0xFFFF5722)),
            SankeyFlow("revenue", "gross_profit", 700.0, Color(0xFF8BC34A)),

            // Gross profit flows
            SankeyFlow("gross_profit", "operating_expenses", 200.0, Color(0xFFFF9800)),
            SankeyFlow("gross_profit", "operating_profit", 500.0, Color(0xFF2196F3)),

            // Operating expenses breakdown
            SankeyFlow("operating_expenses", "rd_expenses", 80.0, Color(0xFFE91E63)),
            SankeyFlow("operating_expenses", "net_profit", 120.0, Color(0xFF9C27B0)),

            // Final profit
            SankeyFlow("operating_profit", "net_profit", 500.0, Color(0xFF00BCD4)),
            SankeyFlow("operating_profit", "sales_expenses", 120.0, Color(0xFF9C27B0)),
        )
    )

    MaterialTheme {
        SankeyDiagramWithLabels(data = sampleData)
    }
}

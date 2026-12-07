package com.olibrauma.dipteracore.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.unit.dp
import com.olibrauma.dipteracore.ui.theme.pageBackground

/**
 * The break between rows. Cut with a background-colored divider, and round the inner corners at both ends slightly.
 * Gives rows that do not use ListItem the same look as Material's grouped lists. The cut shape extends outside the
 * divider, but the group's Surface clips it.
 */
@Composable
internal fun GroupDivider() {
    val color = MaterialTheme.colorScheme.pageBackground
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(RowGap),
    ) {
        drawRect(color)
        val radius = DividerInnerCorner.toPx()
        // Insert background color outside the divider's four corners, as much as the corner rounding (a square minus a circle).
        for (left in listOf(true, false)) {
            for (above in listOf(true, false)) {
                val x = if (left) 0f else size.width - radius
                val y = if (above) -radius else size.height
                val square = Path().apply {
                    addRect(Rect(x, y, x + radius, y + radius))
                }
                val circle = Path().apply {
                    addOval(
                        Rect(
                            center = Offset(
                                x = if (left) x + radius else x,
                                y = if (above) y else y + radius,
                            ),
                            radius = radius,
                        ),
                    )
                }
                drawPath(Path().apply { op(square, circle, PathOperation.Difference) }, color)
            }
        }
    }
}

/** The rounding of corners facing the break. Extra small in Material's shape scale. */
internal val DividerInnerCorner = 4.dp

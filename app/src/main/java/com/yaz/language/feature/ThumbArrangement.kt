package com.yaz.language.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.yaz.language.ui.component.LocalLeftHanded

/**
 * How a row of buttons is laid: as [row] says, and Left-handed ([LocalLeftHanded]) the other way round, the first button
 * on the right. [row] is handed the other direction, so Compose's own arrangements place in reverse (Start's
 * placeRightOrBottom, SpaceEvenly's reverseInput) while the layout direction, and so every text, stays as it is.
 * https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation-layout/src/commonMain/kotlin/androidx/compose/foundation/layout/Arrangement.kt#Start
 */
@Composable
internal fun thumbArrangement(row: Arrangement.Horizontal = Arrangement.Start): Arrangement.Horizontal {
    if (!LocalLeftHanded.current) return row
    return object : Arrangement.Horizontal {
        override val spacing = row.spacing

        override fun Density.arrange(totalSize: Int, sizes: IntArray, layoutDirection: LayoutDirection, outPositions: IntArray) {
            val other = if (layoutDirection == LayoutDirection.Ltr) LayoutDirection.Rtl else LayoutDirection.Ltr
            with(row) { arrange(totalSize, sizes, other, outPositions) }
        }

        override fun toString() = "Arrangement#Thumb"
    }
}

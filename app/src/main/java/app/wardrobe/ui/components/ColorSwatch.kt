package app.wardrobe.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wardrobe.R
import app.wardrobe.domain.model.ClothingItem
import app.wardrobe.domain.model.ItemColor
import app.wardrobe.ui.label

/** A small circle filled with [color]. The outline keeps white and black visible on any background. */
@Composable
fun ColorSwatch(color: ItemColor, modifier: Modifier = Modifier, size: Dp = 12.dp) {
    Box(
        modifier
            .size(size)
            .background(Color(color.argb), CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
    )
}

/** A swatch for each of the item's colors. */
@Composable
fun ColorSwatches(item: ClothingItem, size: Dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        item.colors.forEach { ColorSwatch(it, size = size) }
    }
}

/** The item's colors by name: "Red", or "Red and black" when it has a second one. */
@Composable
fun ClothingItem.colorNames(): String {
    val main = stringResource(color.label())
    val second = secondColor?.let { stringResource(it.label()).lowercase() } ?: return main
    return stringResource(R.string.list_and, main, second)
}

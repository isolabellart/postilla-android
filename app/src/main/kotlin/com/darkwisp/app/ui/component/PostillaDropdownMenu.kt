package com.darkwisp.app.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBoxScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Shared popup treatment for Postilla menus.
 *
 * Keep the underlying Material menu behavior (anchor positioning, focus,
 * dismissal and scrolling) while giving every menu the same quiet, rounded
 * surface in both light and dark themes.
 */
private val PostillaMenuShape = RoundedCornerShape(20.dp)

private const val POSTILLA_MENU_SURFACE_ALPHA = 0.94f

@Composable
fun PostillaDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = PostillaMenuShape
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = shape,
        containerColor = containerColor.copy(alpha = POSTILLA_MENU_SURFACE_ALPHA),
        tonalElevation = 0.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.58f)
        ),
        content = content
    )
}

/**
 * Exposed menus keep the platform's anchor-aware placement and width behavior.
 * The Material exposed-menu popup keeps its native text-field anchoring while
 * using the same shape, translucency, border and elevation as contextual menus.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExposedDropdownMenuBoxScope.PostillaExposedDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    ExposedDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = PostillaMenuShape,
        containerColor = MaterialTheme.colorScheme.surface.copy(
            alpha = POSTILLA_MENU_SURFACE_ALPHA
        ),
        tonalElevation = 0.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.58f)
        ),
        content = content
    )
}

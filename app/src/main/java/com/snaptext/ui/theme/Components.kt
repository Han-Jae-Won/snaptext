package com.snaptext.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val ButtonPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)

/** Shrinks a little while pressed. */
@Composable
fun Modifier.pressScale(source: InteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, appTween(), label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

/** The main action, filled with the accent. At most one per screen or dialog. */
@Composable
fun PrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).pressScale(source),
        enabled = enabled,
        shape = AppShape,
        elevation = null,
        contentPadding = ButtonPadding,
        interactionSource = source,
        content = content,
    )
}

/** Any other button that needs a visible frame. */
@Composable
fun SecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).pressScale(source),
        enabled = enabled,
        shape = AppShape,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        contentPadding = ButtonPadding,
        interactionSource = source,
        content = content,
    )
}

/** Small actions that stay in the background: plain text in the ink colour. */
@Composable
fun QuietButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable RowScope.() -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = AppShape,
        colors = ButtonDefaults.textButtonColors(contentColor = color),
        content = content,
    )
}

/** A choice chip; the chosen one has a dark frame instead of a colour. */
@Composable
fun ChoiceChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        modifier = modifier,
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        shape = AppShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surface,
            labelColor = colors.onSurfaceVariant,
            iconColor = colors.onSurfaceVariant,
            selectedContainerColor = colors.surface,
            selectedLabelColor = colors.onSurface,
            selectedLeadingIconColor = colors.onSurface,
            selectedTrailingIconColor = colors.onSurface,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = colors.outline,
            selectedBorderColor = colors.onSurface,
            selectedBorderWidth = 1.dp,
        ),
    )
}

/** Label of the big buttons at the bottom of a screen. */
@Composable
fun ButtonLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 1)
}

@Composable
fun quietRadioColors() = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.onSurface)

@Composable
fun quietCheckboxColors() = CheckboxDefaults.colors(
    checkedColor = MaterialTheme.colorScheme.onSurface,
    checkmarkColor = MaterialTheme.colorScheme.surface,
)

/** Switch colours without the accent: on is ink, off is grey. */
@Composable
fun quietSwitchColors() = MaterialTheme.colorScheme.let { c ->
    SwitchDefaults.colors(
        checkedThumbColor = c.surface,
        checkedTrackColor = c.onSurface,
        uncheckedThumbColor = c.onSurfaceVariant,
        uncheckedTrackColor = c.surface,
        uncheckedBorderColor = c.onSurfaceVariant,
    )
}

/** Colours for OutlinedTextField: a white sheet with a thin line. */
@Composable
fun fieldColors(): TextFieldColors = MaterialTheme.colorScheme.let { c ->
    OutlinedTextFieldDefaults.colors(
        focusedContainerColor = c.surface,
        unfocusedContainerColor = c.surface,
        disabledContainerColor = c.surface,
        focusedBorderColor = c.onSurfaceVariant,
        unfocusedBorderColor = c.outline,
        focusedLabelColor = c.onSurfaceVariant,
        cursorColor = c.onSurface,
    )
}

/** The ⋯ menu: a bordered sheet without a shadow. */
@Composable
fun QuietMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = AppShape,
        containerColor = MaterialTheme.colorScheme.surface,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        content = content,
    )
}

/** The one progress sign of the app. */
@Composable
fun Progress(size: Dp = 20.dp, color: Color = LocalContentColor.current) {
    CircularProgressIndicator(Modifier.size(size), color = color, strokeWidth = 2.dp)
}

/** Groups related things on a bordered sheet. */
@Composable
fun AppCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth()
            .clip(AppShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, AppShape),
        content = content,
    )
}

/** A full screen over the camera: fades in, and keeps touches from reaching the camera below. */
@Composable
fun ScreenSurface(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) { alpha.animateTo(1f, appTween()) }
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Column(
            Modifier.fillMaxSize()
                .graphicsLayer { this.alpha = alpha.value }
                .pointerInput(Unit) {}
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding().navigationBarsPadding()
                .then(modifier),
            content = content,
        )
    }
}

/** Back arrow, title, and up to a few quiet actions. */
@Composable
fun ScreenTitle(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "뒤로") }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        actions()
    }
}

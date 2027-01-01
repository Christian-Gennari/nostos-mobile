package page.nostos.app.ui.components

import android.annotation.SuppressLint
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import page.nostos.app.R
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

@Composable
fun NostosTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    enabled: Boolean = true,
    supportingText: String? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailing: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    corner: Dp = NostosSizes.corner,
    contentDescription: String? = label,
) {
    NostosField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier,
        placeholder = placeholder,
        enabled = enabled,
        supportingText = supportingText,
        isError = isError,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        trailing = trailing,
        singleLine = singleLine,
        maxLines = maxLines,
        minHeight = NostosSizes.fieldHeight,
        multiline = !singleLine || maxLines > 1,
        corner = corner,
        contentDescription = contentDescription,
    )
}

/** A placeholder-only search field with a search icon and a clear action. */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: () -> Unit = {},
) {
    val colors = NostosTheme.colors
    val clearLabel = stringResource(R.string.action_clear_search)
    NostosField(
        value = value,
        onValueChange = onValueChange,
        label = null,
        modifier = modifier,
        placeholder = placeholder,
        enabled = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        singleLine = true,
        maxLines = 1,
        minHeight = NostosSizes.fieldHeight,
        multiline = false,
        contentDescription = placeholder,
        leadingIcon = {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.iconSmall),
                tint = colors.lightText,
            )
        },
        trailing =
            if (value.isNotEmpty()) {
                {
                    Box(
                        modifier =
                            Modifier
                                .size(NostosSizes.touchTarget)
                                .clip(CircleShape)
                                .clickable(
                                    onClickLabel = clearLabel,
                                    role = Role.Button,
                                    onClick = { onValueChange("") },
                                ).semantics {
                                    contentDescription = clearLabel
                                },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = null,
                            modifier = Modifier.size(NostosSizes.iconSmall),
                            tint = colors.muted,
                        )
                    }
                }
            } else {
                null
            },
    )
}

/** A multiline text field for editing a note. */
@Composable
fun NostosMultilineField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String?,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    supportingText: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    placeholder: String? = null,
    minHeight: Dp = NostosSizes.noteEditorMinHeight,
) {
    NostosField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier,
        placeholder = placeholder,
        enabled = true,
        supportingText = supportingText,
        isError = isError,
        trailing = trailing,
        singleLine = singleLine,
        maxLines = maxLines,
        minHeight = minHeight,
        contentDescription = label ?: placeholder,
        multiline = !singleLine,
    )
}

/** A multiline note field that keeps the editor selection and cursor position. */
@Composable
fun NostosMultilineField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    enabled: Boolean = true,
    placeholder: String? = null,
    isError: Boolean = false,
    supportingText: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
) {
    NostosFieldImpl(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier,
        placeholder = placeholder,
        enabled = enabled,
        supportingText = supportingText,
        isError = isError,
        trailing = trailing,
        singleLine = singleLine,
        maxLines = maxLines,
        minHeight = NostosSizes.noteEditorMinHeight,
        multiline = !singleLine,
    )
}

@Composable
private fun NostosField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String?,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    supportingText: String? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailing: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minHeight: Dp = NostosSizes.fieldHeight,
    multiline: Boolean = false,
    corner: Dp = NostosSizes.corner,
    contentDescription: String? = label,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    var textValue by remember { mutableStateOf(TextFieldValue(text = value, selection = TextRange(value.length))) }
    // Keeps the cursor when the owner's text arrives a frame late, as BasicTextField does.
    val shownValue = textValue.copy(text = value)
    SideEffect {
        if (shownValue.selection != textValue.selection || shownValue.composition != textValue.composition) {
            textValue = shownValue
        }
    }
    var lastText by remember(value) { mutableStateOf(value) }
    NostosFieldImpl(
        value = shownValue,
        onValueChange = { updated ->
            textValue = updated
            val changed = lastText != updated.text
            lastText = updated.text
            if (changed) onValueChange(updated.text)
        },
        label = label,
        modifier = modifier,
        placeholder = placeholder,
        enabled = enabled,
        supportingText = supportingText,
        isError = isError,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        trailing = trailing,
        singleLine = singleLine,
        maxLines = maxLines,
        minHeight = minHeight,
        multiline = multiline,
        corner = corner,
        contentDescription = contentDescription,
        leadingIcon = leadingIcon,
    )
}

@Suppress("DEPRECATION")
@Composable
private fun NostosFieldImpl(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    label: String?,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    supportingText: String? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailing: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minHeight: Dp = NostosSizes.fieldHeight,
    multiline: Boolean = false,
    corner: Dp = NostosSizes.corner,
    contentDescription: String? = label,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(corner)
    var focused by remember { mutableStateOf(false) }
    val borderColor =
        when {
            isError -> colors.error
            focused -> colors.borderFocus
            else -> colors.controlBorder
        }
    val backgroundColor = if (enabled) colors.surface else colors.surfaceAlt
    val textColor = if (enabled) colors.text else colors.lightText
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = textColor)
    val verticalPadding = if (multiline) NostosSizes.fieldPaddingVertical else NostosSpacing.none
    Column(
        modifier =
            modifier.fillMaxWidth(),
    ) {
        if (label != null) {
            Text(
                text = label,
                modifier = Modifier.padding(bottom = NostosSpacing.xSmall),
                style = NostosType.fieldLabel,
                color = colors.muted,
            )
        }
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight)
                    .drawBehind {
                        if (focused) {
                            val halo = NostosSizes.fieldFocusHalo.toPx()
                            val radius = corner.toPx() + halo / 2f
                            drawRoundRect(
                                color = colors.focusRing.copy(alpha = NostosSizes.FIELD_FOCUS_HALO_ALPHA),
                                topLeft = Offset(-halo / 2f, -halo / 2f),
                                size = Size(size.width + halo, size.height + halo),
                                cornerRadius = CornerRadius(radius),
                                style = Stroke(width = halo),
                            )
                        }
                    }.background(backgroundColor, shape)
                    .border(NostosSpacing.hairline, borderColor, shape)
                    .padding(horizontal = NostosSizes.fieldPaddingHorizontal),
            verticalAlignment = if (multiline) Alignment.Top else Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                leadingIcon()
                Spacer(Modifier.width(NostosSpacing.small))
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = minHeight)
                        .onFocusChanged { focused = it.isFocused }
                        .semantics {
                            if (contentDescription != null) this.contentDescription = contentDescription
                            if (isError) error(supportingText.orEmpty())
                        },
                enabled = enabled,
                singleLine = singleLine,
                maxLines = maxLines,
                textStyle = textStyle,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                cursorBrush = SolidColor(colors.primary),
                decorationBox = { innerTextField ->
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = minHeight)
                                .padding(vertical = verticalPadding),
                        contentAlignment = if (multiline) Alignment.TopStart else Alignment.CenterStart,
                    ) {
                        if (value.text.isEmpty() && placeholder != null) {
                            Text(
                                text = placeholder,
                                style = textStyle,
                                color = colors.lightText,
                                maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                                overflow = if (singleLine) TextOverflow.Ellipsis else TextOverflow.Clip,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            if (trailing != null) {
                trailing()
            }
        }
        if (supportingText != null) {
            Text(
                text = supportingText,
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.fieldError,
                color = if (isError) colors.error else colors.muted,
            )
        }
    }
}

/** Tokenized switch drawn 42 x 24 dp inside a 48 dp touch target. */
@Composable
fun NostosSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    val toggleModifier =
        if (onCheckedChange != null) {
            Modifier.toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
        } else {
            Modifier
        }
    Box(
        modifier =
            modifier
                .size(NostosSizes.touchTarget)
                .then(toggleModifier)
                .alpha(if (enabled) 1f else 0.5f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(width = NostosSizes.switchWidth, height = NostosSizes.switchHeight)
                    .clip(shape)
                    .background(if (checked) colors.accentFill else colors.border, shape),
        ) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.CenterStart)
                        .offset(
                            x =
                                if (checked) {
                                    NostosSizes.switchWidth - NostosSizes.switchThumb - NostosSizes.switchThumbInset
                                } else {
                                    NostosSizes.switchThumbInset
                                },
                        ).size(NostosSizes.switchThumb)
                        .clip(CircleShape)
                        .background(colors.onAccentFill, CircleShape),
            )
        }
    }
}

/** An 18 dp checkbox drawn inside a 48 dp touch target when it has an action. */
@SuppressLint("ModifierParameter")
@Composable
fun NostosCheckbox(
    checked: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onCheckedChange: ((Boolean) -> Unit)? = null,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.checkboxCorner)
    val drawBox: @Composable (Modifier) -> Unit = { boxModifier ->
        Box(
            modifier =
                boxModifier
                    .size(NostosSizes.checkboxSize)
                    .clip(shape)
                    .background(
                        if (checked) colors.accentFill else Color.Transparent,
                        shape,
                    ).border(
                        NostosSpacing.hairline,
                        if (checked) colors.accentFill else colors.controlBorder,
                        shape,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.checkboxCheck),
                    tint = colors.onAccentFill,
                )
            }
        }
    }
    if (onCheckedChange != null) {
        Box(
            modifier =
                modifier
                    .size(NostosSizes.touchTarget)
                    .toggleable(
                        value = checked,
                        enabled = enabled,
                        role = Role.Checkbox,
                        onValueChange = onCheckedChange,
                    ).alpha(if (enabled) 1f else 0.5f),
            contentAlignment = Alignment.Center,
        ) {
            drawBox(Modifier)
        }
    } else {
        Box(modifier = modifier.alpha(if (enabled) 1f else 0.5f)) {
            drawBox(Modifier)
        }
    }
}

/**
 * The design's filter chip inside a 48 dp touch target. The pill is drawn
 * 32 dp high and gets a 10% accent fill when selected.
 */
@Composable
fun NostosChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    painter: Painter? = null,
    swatchBackground: Color? = null,
    swatchAccent: Color? = null,
    labelFontFamily: FontFamily? = null,
    removable: Boolean = false,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    val background =
        if (selected) {
            lerp(colors.surface, colors.accent, NostosSizes.CHIP_SELECTED_FILL_ALPHA)
        } else {
            colors.hover
        }
    val borderColor =
        if (selected) {
            colors.accent.copy(alpha = NostosSizes.CHIP_SELECTED_BORDER_ALPHA)
        } else {
            colors.border
        }
    val content = if (selected) colors.accent else colors.lightText
    val state = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    Box(
        modifier =
            modifier
                .heightIn(min = NostosSizes.touchTarget)
                .widthIn(min = NostosSizes.touchTarget)
                .clip(shape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics {
                    role = Role.Button
                    this.selected = selected
                    stateDescription = state
                },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .heightIn(min = NostosSizes.chipHeight)
                    .background(background, shape)
                    .border(NostosSpacing.hairline, borderColor, shape)
                    .padding(
                        PaddingValues(
                            horizontal = NostosSizes.chipPaddingHorizontal,
                            vertical = NostosSizes.chipTouchPadding,
                        ),
                    ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSizes.chipGap),
        ) {
            if (painter != null) {
                Icon(
                    painter = painter,
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.iconSmall),
                    tint = content,
                )
            }
            if (swatchBackground != null) {
                Box(
                    modifier =
                        Modifier
                            .size(NostosSizes.iconSmall)
                            .background(swatchBackground, CircleShape)
                            .border(
                                NostosSpacing.hairline,
                                swatchAccent ?: colors.border,
                                CircleShape,
                            ),
                )
            }
            Text(
                text = label,
                style =
                    if (labelFontFamily != null) {
                        NostosType.chipLabel.copy(fontFamily = labelFontFamily)
                    } else {
                        NostosType.chipLabel
                    },
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (removable) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.chipCloseIcon),
                    tint = content,
                )
            }
        }
    }
}

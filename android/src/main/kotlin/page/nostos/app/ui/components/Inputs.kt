package page.nostos.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

@Composable
fun NostosTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    supportingText: String? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = NostosTheme.colors
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(text = label, style = MaterialTheme.typography.bodyLarge) },
        placeholder =
            if (placeholder != null) {
                {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.lightText,
                    )
                }
            } else {
                null
            },
        supportingText =
            if (supportingText != null) {
                {
                    Text(
                        text = supportingText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isError) colors.error else colors.muted,
                    )
                }
            } else {
                null
            },
        isError = isError,
        singleLine = true,
        shape = RoundedCornerShape(NostosSizes.corner),
        textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        colors = nostosTextFieldColors(),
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
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().heightIn(min = NostosSizes.searchFieldHeight),
        placeholder = {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.lightText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.iconSmall),
                tint = colors.lightText,
            )
        },
        trailingIcon =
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
        singleLine = true,
        shape = RoundedCornerShape(NostosSizes.corner),
        textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        colors = nostosTextFieldColors(),
    )
}

/** A multiline text field for editing a note. */
@Composable
fun NostosMultilineField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().heightIn(min = NostosSizes.noteEditorMinHeight),
        label = { Text(text = label, style = MaterialTheme.typography.bodyLarge) },
        isError = isError,
        shape = RoundedCornerShape(NostosSizes.corner),
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = nostosTextFieldColors(),
    )
}

@Composable
fun nostosTextFieldColors() =
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = NostosTheme.colors.text,
        unfocusedTextColor = NostosTheme.colors.text,
        disabledTextColor = NostosTheme.colors.lightText,
        focusedContainerColor = NostosTheme.colors.surface,
        unfocusedContainerColor = NostosTheme.colors.surface,
        disabledContainerColor = NostosTheme.colors.surfaceAlt,
        cursorColor = NostosTheme.colors.primary,
        focusedBorderColor = NostosTheme.colors.primary,
        unfocusedBorderColor = NostosTheme.colors.controlBorder,
        disabledBorderColor = NostosTheme.colors.border,
        errorBorderColor = NostosTheme.colors.error,
        focusedLabelColor = NostosTheme.colors.muted,
        unfocusedLabelColor = NostosTheme.colors.muted,
        disabledLabelColor = NostosTheme.colors.lightText,
        errorLabelColor = NostosTheme.colors.error,
        focusedPlaceholderColor = NostosTheme.colors.lightText,
        unfocusedPlaceholderColor = NostosTheme.colors.lightText,
        disabledPlaceholderColor = NostosTheme.colors.lightText,
    )

/** Tokenized switch keeping consistent border and contrast across every theme. */
@Composable
fun NostosSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = NostosTheme.colors
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors =
            SwitchDefaults.colors(
                checkedThumbColor = colors.onPrimary,
                checkedTrackColor = colors.primary,
                checkedBorderColor = colors.primary,
                uncheckedThumbColor = colors.muted,
                uncheckedTrackColor = colors.surfaceAlt,
                uncheckedBorderColor = colors.controlBorder,
                disabledCheckedThumbColor = colors.surface,
                disabledCheckedTrackColor = colors.border,
                disabledUncheckedThumbColor = colors.lightText,
                disabledUncheckedTrackColor = colors.surfaceAlt,
                disabledUncheckedBorderColor = colors.border,
            ),
    )
}

/**
 * The design's round filter chip inside a 48 dp touch target. The pill is
 * 36 dp high, matching the web app's control pills.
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
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    val background = if (selected) colors.primary else colors.surface
    val content = if (selected) colors.onPrimary else colors.muted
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
        androidx.compose.foundation.layout.Row(
            modifier =
                Modifier
                    .heightIn(min = NostosSizes.chipHeight)
                    .background(background, shape)
                    .border(
                        NostosSpacing.hairline,
                        if (selected) background else colors.border,
                        shape,
                    ).padding(
                        PaddingValues(
                            horizontal = NostosSizes.chipPaddingHorizontal,
                            vertical = NostosSizes.chipTouchPadding,
                        ),
                    ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement =
                androidx.compose.foundation.layout.Arrangement
                    .spacedBy(NostosSizes.chipGap),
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
        }
    }
}

package page.nostos.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import page.nostos.app.R
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NostosDialog(
    title: String,
    body: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissText: String = stringResource(R.string.action_cancel),
    danger: Boolean = false,
    busy: Boolean = false,
    confirmEnabled: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = NostosTheme.colors
    val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
    val shape = RoundedCornerShape(NostosSizes.dialogCorner)
    BasicAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        modifier = modifier,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = NostosSpacing.screen),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.widthIn(max = NostosSizes.dialogMaxWidth).fillMaxWidth(),
                shape = shape,
                color = colors.surface,
                contentColor = colors.text,
                tonalElevation = 0.dp,
                shadowElevation = NostosSizes.menuShadow,
                border = BorderStroke(NostosSpacing.hairline, colors.border),
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(NostosSizes.dialogPadding),
                ) {
                    Text(
                        text = title,
                        modifier = Modifier.semantics { heading() },
                        style = NostosType.dialogTitle,
                        color = colors.text,
                    )
                    Spacer(Modifier.height(NostosSpacing.small))
                    Text(
                        text = body,
                        style = NostosType.dialogBody,
                        color = colors.muted,
                    )
                    val slot = content
                    if (slot != null) {
                        Spacer(Modifier.height(NostosSpacing.medium))
                        Column(content = slot)
                    }
                    Spacer(Modifier.height(NostosSpacing.xLarge))
                    val confirmStyle =
                        if (danger) {
                            NostosButtonStyle.Danger
                        } else {
                            NostosButtonStyle.Primary
                        }
                    if (largeText) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                        ) {
                            NostosCompactButton(
                                text = confirmText,
                                onClick = onConfirm,
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !busy && confirmEnabled,
                                style = confirmStyle,
                            )
                            NostosCompactButton(
                                text = dismissText,
                                onClick = onDismiss,
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !busy,
                                style = NostosButtonStyle.Outline,
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            NostosCompactButton(
                                text = dismissText,
                                onClick = onDismiss,
                                enabled = !busy,
                                style = NostosButtonStyle.Outline,
                            )
                            Spacer(Modifier.width(NostosSpacing.small))
                            NostosCompactButton(
                                text = confirmText,
                                onClick = onConfirm,
                                enabled = !busy && confirmEnabled,
                                style = confirmStyle,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NostosSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(topStart = NostosSizes.sheetCorner, topEnd = NostosSizes.sheetCorner)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = shape,
        containerColor = colors.surface,
        tonalElevation = 0.dp,
        scrimColor = colors.scrim,
        dragHandle = {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = NostosSizes.sheetHandlePadding),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(
                                width = NostosSizes.sheetHandleWidth,
                                height = NostosSizes.sheetHandleHeight,
                            ).background(
                                colors.muted.copy(alpha = NostosSizes.SHEET_HANDLE_ALPHA),
                                RoundedCornerShape(percent = 50),
                            ),
                )
            }
        },
        content = content,
    )
}

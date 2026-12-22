package page.nostos.app.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import page.nostos.app.R
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.server.ServerAddressError

/** A scrolling, width-capped screen with the design's 24 dp side margin. */
@Composable
fun NostosScreen(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = NostosTheme.colors
    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = NostosSizes.contentMaxWidth)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(top = NostosSpacing.xLarge, bottom = NostosSpacing.xScreen),
            content = content,
        )
    }
}

enum class NostosButtonStyle {
    Primary,
    Outline,
    Quiet,
}

@Composable
fun NostosButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: NostosButtonStyle = NostosButtonStyle.Primary,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.corner)
    val contentPadding = PaddingValues(horizontal = NostosSpacing.large, vertical = NostosSpacing.medium)
    when (style) {
        NostosButtonStyle.Primary -> {
            Button(
                onClick = onClick,
                enabled = enabled,
                modifier =
                    modifier
                        .fillMaxWidth()
                        .heightIn(min = NostosSizes.buttonHeight)
                        .semantics { role = Role.Button },
                shape = shape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        disabledContainerColor = colors.surfaceAlt,
                        disabledContentColor = colors.lightText,
                    ),
                contentPadding = contentPadding,
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                )
            }
        }

        NostosButtonStyle.Outline -> {
            Button(
                onClick = onClick,
                enabled = enabled,
                modifier =
                    modifier
                        .fillMaxWidth()
                        .heightIn(min = NostosSizes.buttonHeight)
                        .background(Color.Transparent, shape)
                        .border(NostosSpacing.hairline, colors.border, shape)
                        .semantics { role = Role.Button },
                shape = shape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = colors.text,
                        disabledContainerColor = Color.Transparent,
                        disabledContentColor = colors.lightText,
                    ),
                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp),
                contentPadding = contentPadding,
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                )
            }
        }

        NostosButtonStyle.Quiet -> {
            TextButton(
                onClick = onClick,
                enabled = enabled,
                modifier =
                    modifier
                        .fillMaxWidth()
                        .heightIn(min = NostosSizes.buttonHeight)
                        .semantics { role = Role.Button },
                contentPadding = contentPadding,
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (enabled) colors.text else colors.lightText,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun BackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val label = stringResource(R.string.action_back)
    // The 48 dp target starts at the screen margin so the icon lines up with
    // the title below, as in docs/design.
    Box(
        modifier =
            modifier
                .size(NostosSizes.touchTarget)
                .clickable(
                    onClickLabel = label,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics { contentDescription = label },
        contentAlignment = Alignment.CenterStart,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_arrow_left),
            contentDescription = null,
            tint = colors.text,
        )
    }
}

@Composable
fun ScreenTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineLarge,
        color = NostosTheme.colors.text,
    )
}

@Composable
fun SectionHeading(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier =
            modifier
                .semantics { heading() }
                .padding(top = NostosSpacing.xLarge, bottom = NostosSpacing.small),
        style = MaterialTheme.typography.titleMedium,
        color = NostosTheme.colors.text,
    )
}

@Composable
fun LineDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = NostosSpacing.hairline,
        color = NostosTheme.colors.border,
    )
}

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
                        color = colors.muted,
                    )
                }
            } else {
                null
            },
        isError = isError,
        singleLine = true,
        shape = RoundedCornerShape(NostosSizes.corner),
        textStyle = MaterialTheme.typography.bodyLarge,
        colors =
            OutlinedTextFieldDefaults.colors(
                focusedTextColor = colors.text,
                unfocusedTextColor = colors.text,
                disabledTextColor = colors.lightText,
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                cursorColor = colors.primary,
                focusedBorderColor = colors.primary,
                unfocusedBorderColor = colors.border,
                disabledBorderColor = colors.border,
                errorBorderColor = colors.primary,
                focusedLabelColor = colors.muted,
                unfocusedLabelColor = colors.muted,
                disabledLabelColor = colors.lightText,
                errorLabelColor = colors.muted,
                focusedPlaceholderColor = colors.lightText,
                unfocusedPlaceholderColor = colors.lightText,
                disabledPlaceholderColor = colors.lightText,
            ),
    )
}

/** A quiet inline message separated by lines, never a card. */
@Composable
fun QuietNotice(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        LineDivider()
        Spacer(Modifier.padding(top = NostosSpacing.medium))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
        Spacer(Modifier.padding(top = NostosSpacing.medium))
        LineDivider()
    }
}

/**
 * A quiet inline message separated by lines, never a card. Errors explain
 * what happened and what to do, with actions passed by the screen.
 */
@Composable
fun HelpNotice(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actions: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = NostosTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        LineDivider()
        Spacer(Modifier.padding(top = NostosSpacing.medium))
        Text(
            text = title,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
        )
        Spacer(Modifier.padding(top = NostosSpacing.xSmall))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
        Column(
            modifier = Modifier.padding(top = NostosSpacing.medium),
            content = actions,
        )
        LineDivider(modifier = Modifier.padding(top = NostosSpacing.medium))
    }
}

@Composable
fun HelpTextNotice(
    help: HelpText,
    modifier: Modifier = Modifier,
    actions: @Composable ColumnScope.() -> Unit = {},
) {
    HelpNotice(
        title = stringResource(help.title),
        body = helpBodyText(help),
        modifier = modifier,
        actions = actions,
    )
}

@Composable
fun DetailRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = label,
            modifier = Modifier.padding(top = NostosSpacing.medium),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
        )
        Spacer(Modifier.padding(top = NostosSpacing.xSmall))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
        )
        LineDivider(modifier = Modifier.padding(top = NostosSpacing.medium))
    }
}

@Composable
fun SelectableRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = selected,
                        onClick = onClick,
                        role = Role.RadioButton,
                    ).heightIn(min = NostosSizes.touchTarget)
                    .padding(vertical = NostosSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            if (selected) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = stringResource(R.string.settings_selected),
                    tint = colors.text,
                )
            }
        }
        LineDivider()
    }
}

/** Shared error-to-text map, so every screen explains a [NostosError] the same way. */
data class HelpText(
    @StringRes val title: Int,
    val body: Int,
    val bodyArg: String? = null,
    val bodyQuantity: Int? = null,
)

@Composable
fun helpTitleText(help: HelpText): String = stringResource(help.title)

@Composable
fun helpBodyText(help: HelpText): String {
    val quantity = help.bodyQuantity
    return when {
        quantity != null && help.bodyArg != null -> pluralStringResource(help.body, quantity, help.bodyArg)
        quantity != null -> pluralStringResource(help.body, quantity, quantity)
        help.bodyArg != null -> stringResource(help.body, help.bodyArg)
        else -> stringResource(help.body)
    }
}

fun errorHelp(error: NostosError): HelpText =
    when (error) {
        is NostosError.Offline -> {
            HelpText(R.string.error_offline_title, R.string.error_offline_body)
        }

        is NostosError.NotFound -> {
            HelpText(R.string.error_not_found_title, R.string.error_not_found_body)
        }

        is NostosError.Timeout -> {
            HelpText(R.string.error_timeout_title, R.string.error_timeout_body)
        }

        is NostosError.UntrustedCertificate -> {
            HelpText(R.string.error_untrusted_cert_title, R.string.error_untrusted_cert_body)
        }

        is NostosError.NotANostosServer -> {
            HelpText(R.string.error_not_nostos_title, R.string.error_not_nostos_body)
        }

        is NostosError.ServerTooOld -> {
            HelpText(R.string.error_too_old_title, R.string.error_too_old_body)
        }

        is NostosError.Unauthorised -> {
            HelpText(R.string.error_unauthorised_title, R.string.error_unauthorised_body)
        }

        is NostosError.Forbidden -> {
            HelpText(R.string.error_forbidden_title, R.string.error_forbidden_body)
        }

        is NostosError.RateLimited -> {
            val seconds = error.retryAfterSeconds
            if (seconds != null && seconds > 0) {
                HelpText(
                    R.string.error_rate_limited_title,
                    R.plurals.error_rate_limited_body,
                    seconds.toString(),
                    seconds.toInt(),
                )
            } else {
                HelpText(R.string.error_rate_limited_title, R.string.error_rate_limited_body_soon)
            }
        }

        is NostosError.ServerError -> {
            if (error.status == 404) {
                HelpText(R.string.error_not_found_title, R.string.error_not_found_body)
            } else {
                HelpText(R.string.error_server_title, R.string.error_server_body)
            }
        }

        is NostosError.MalformedAnswer -> {
            HelpText(R.string.error_malformed_title, R.string.error_malformed_body)
        }

        is NostosError.InsecureAddress -> {
            HelpText(R.string.error_insecure_title, R.string.error_insecure_body, error.host)
        }

        is NostosError.LocalFailure -> {
            HelpText(R.string.error_local_title, R.string.error_local_body)
        }
    }

fun addressErrorHelp(error: ServerAddressError): HelpText =
    when (error) {
        ServerAddressError.BlankInput -> {
            HelpText(R.string.error_address_blank, R.string.error_address_blank)
        }

        is ServerAddressError.UnsupportedScheme -> {
            HelpText(R.string.error_address_scheme, R.string.error_address_scheme)
        }

        ServerAddressError.UserInfoNotAllowed -> {
            HelpText(R.string.error_address_userinfo, R.string.error_address_userinfo)
        }

        ServerAddressError.InvalidHost -> {
            HelpText(R.string.error_address_host, R.string.error_address_host)
        }

        ServerAddressError.InvalidPort -> {
            HelpText(R.string.error_address_port, R.string.error_address_port)
        }

        is ServerAddressError.InsecurePublicHost -> {
            HelpText(
                R.string.error_address_public_http,
                R.string.error_address_public_http,
                error.host,
            )
        }
    }

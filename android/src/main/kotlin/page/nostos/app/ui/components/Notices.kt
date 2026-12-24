package page.nostos.app.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.server.ServerAddressError

/** A quiet inline message separated by lines, never a card. */
@Composable
fun QuietNotice(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        LineDivider()
        Spacer(Modifier.height(NostosSpacing.medium))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
        Spacer(Modifier.height(NostosSpacing.medium))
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
    actions: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = NostosTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        LineDivider()
        Spacer(Modifier.height(NostosSpacing.medium))
        Text(
            text = title,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
        )
        Spacer(Modifier.height(NostosSpacing.xSmall))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
        if (actions != null) {
            Column(
                modifier = Modifier.padding(top = NostosSpacing.medium),
                content = actions,
            )
        }
        LineDivider(modifier = Modifier.padding(top = NostosSpacing.medium))
    }
}

@Composable
fun HelpTextNotice(
    help: HelpText,
    modifier: Modifier = Modifier,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
) {
    HelpNotice(
        title = stringResource(help.title),
        body = helpBodyText(help),
        modifier = modifier,
        actions = actions,
    )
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
        quantity != null -> {
            val arg: Any = help.bodyArg?.toIntOrNull() ?: help.bodyArg ?: quantity
            pluralStringResource(help.body, quantity, arg)
        }

        help.bodyArg != null -> {
            stringResource(help.body, help.bodyArg)
        }

        else -> {
            stringResource(help.body)
        }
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
                    title = R.string.error_rate_limited_title,
                    body = R.plurals.error_rate_limited_body,
                    bodyArg = seconds.toString(),
                    bodyQuantity = seconds.toInt(),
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

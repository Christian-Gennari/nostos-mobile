package page.nostos.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import page.nostos.app.R
import page.nostos.app.data.formatOriginHost
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/** Account identity shown on the dock's `You` button and in the Account sheet header. */
@Immutable
data class AccountDockProfile(
    val displayName: String? = null,
    val email: String? = null,
    val origin: String? = null,
    val deviceName: String? = null,
    val planName: String? = null,
    val isCloud: Boolean = false,
    val signedOutByServer: Boolean = false,
)

private val letterOrDigitRegex = Regex("[\\p{L}\\p{N}]")

/**
 * Computes 1–2 uppercase initials for the account avatar, matching the web app's
 * `accountInitials()` helper: first letters of first and last words of [displayName]
 * (ignoring email addresses echoed as display names), else first letter of [email],
 * else empty (the avatar renders the Phosphor `user` glyph).
 */
fun accountInitials(
    displayName: String?,
    email: String?,
): String {
    val name = displayName?.trim().orEmpty()
    if (name.isNotEmpty() && !name.contains('@')) {
        val words = name.split(Regex("\\s+")).filter { letterOrDigitRegex.containsMatchIn(it) }
        val first = words.firstOrNull()?.let(::firstLetterOrDigit).orEmpty()
        val last = if (words.size > 1) words.lastOrNull()?.let(::firstLetterOrDigit).orEmpty() else ""
        if (first.isNotEmpty()) return (first + last).uppercase()
    }
    val fallback = email?.trim().takeIf { !it.isNullOrEmpty() } ?: name
    return firstLetterOrDigit(fallback).uppercase()
}

private fun firstLetterOrDigit(word: String): String = letterOrDigitRegex.find(word)?.value.orEmpty()

/**
 * Round brand-accent avatar badge matching the web app's `<app-account-avatar>`:
 * renders initials when known, else the Phosphor `user` glyph.
 */
@Composable
fun AccountAvatar(
    profile: AccountDockProfile?,
    size: Dp,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val colors = NostosTheme.colors
    val contentColor = colors.onPrimary
    val initials = accountInitials(profile?.displayName, profile?.email)
    val density = LocalDensity.current
    val initialFontSize = with(density) { (size * 0.39f).toSp() }
    val initialLineHeight = with(density) { (size * 0.44f).toSp() }
    val outerModifier =
        if (highlighted) {
            modifier
                .size(size + 4.dp)
                .border(1.5.dp, colors.accent, CircleShape)
                .padding(2.dp)
        } else {
            modifier
        }
    Box(
        modifier =
            outerModifier
                .size(size)
                .clip(CircleShape)
                .background(colors.accent, CircleShape)
                .border(NostosSpacing.hairline, contentColor.copy(alpha = 0.16f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (initials.isNotEmpty()) {
            Text(
                text = initials,
                style =
                    MaterialTheme.typography.labelMedium.copy(
                        fontSize = initialFontSize,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.4.sp,
                        lineHeight = initialLineHeight,
                    ),
                color = contentColor,
                maxLines = 1,
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_user),
                contentDescription = null,
                modifier = Modifier.size(size * 0.55f),
                tint = contentColor,
            )
        }
    }
}

/**
 * Modal bottom sheet opened by the `You` button on the bottom navigation bar or rail,
 * matching the Nostos web app's phone account sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountMenuSheet(
    profile: AccountDockProfile,
    onDismiss: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenBilling: () -> Unit,
    onConnectAgain: () -> Unit,
    onSignOut: () -> Unit,
) {
    val colors = NostosTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.text,
        scrimColor = Color.Black.copy(alpha = if (colors.isLight) 0.36f else 0.52f),
        shape = RoundedCornerShape(topStart = NostosSizes.sheetCorner, topEnd = NostosSizes.sheetCorner),
        dragHandle = {
            Box(
                modifier =
                    Modifier
                        .padding(top = 10.dp, bottom = 6.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(colors.border),
            )
        },
    ) {
        AccountMenuSheetContent(
            profile = profile,
            onOpenSearch = {
                onDismiss()
                onOpenSearch()
            },
            onOpenSettings = {
                onDismiss()
                onOpenSettings()
            },
            onOpenDownloads = {
                onDismiss()
                onOpenDownloads()
            },
            onOpenBilling = {
                onDismiss()
                onOpenBilling()
            },
            onConnectAgain = {
                onDismiss()
                onConnectAgain()
            },
            onSignOut = {
                onDismiss()
                onSignOut()
            },
            modifier = Modifier.navigationBarsPadding(),
        )
    }
}

/** Standalone sheet body rendered inside [AccountMenuSheet] and visual tests. */
@Composable
fun AccountMenuSheetContent(
    profile: AccountDockProfile,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenBilling: () -> Unit,
    onConnectAgain: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val host = formatOriginHost(profile.origin)
    val title =
        profile.displayName?.trim()?.takeIf { it.isNotEmpty() }
            ?: profile.email?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (profile.isCloud) {
                stringResource(R.string.account_menu_cloud_name)
            } else {
                host ?: stringResource(R.string.account_menu_your_account)
            }
    val devicePart = profile.deviceName?.trim()?.takeIf { it.isNotEmpty() }
    val hostPart = host?.takeIf { it != title }
    val subtitle =
        profile.email?.trim()?.takeIf { it.isNotEmpty() && it != title }
            ?: when {
                devicePart != null && hostPart != null -> {
                    stringResource(R.string.book_meta_join, devicePart, hostPart)
                }

                devicePart != null -> {
                    devicePart
                }

                hostPart != null -> {
                    hostPart
                }

                else -> {
                    null
                }
            }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .background(colors.surface)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .padding(bottom = 10.dp)
                .testTag("account-menu-sheet"),
    ) {
        // Profile header matching web <app-account-menu-header> on phones (44dp avatar).
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("account-menu-header"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccountAvatar(profile = profile, size = 44.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style =
                        MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 20.sp,
                        ),
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style =
                            MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.5.sp,
                                lineHeight = 18.sp,
                            ),
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val plan = profile.planName?.trim()?.takeIf { it.isNotEmpty() }
                if (plan != null) {
                    Spacer(Modifier.height(4.dp))
                    AccountBadgePill(
                        text = plan,
                        iconRes = R.drawable.ic_seal_check,
                        tint = colors.accent,
                        containerColor = colors.accent.copy(alpha = 0.12f),
                        borderColor = colors.accent.copy(alpha = 0.22f),
                    )
                } else if (profile.signedOutByServer) {
                    Spacer(Modifier.height(4.dp))
                    AccountBadgePill(
                        text = stringResource(R.string.account_menu_signed_out_badge),
                        iconRes = null,
                        tint = colors.muted,
                        containerColor = colors.surfaceAlt,
                        borderColor = colors.border,
                    )
                }
            }
        }

        LineDivider(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            color = colors.border.copy(alpha = 0.8f),
        )

        AccountMenuItemRow(
            iconRes = R.drawable.ic_binoculars,
            label = stringResource(R.string.account_menu_search),
            onClick = onOpenSearch,
            modifier = Modifier.testTag("account-menu-search"),
        )
        AccountMenuItemRow(
            iconRes = R.drawable.ic_settings,
            label = stringResource(R.string.account_menu_settings),
            onClick = onOpenSettings,
            modifier = Modifier.testTag("account-menu-settings"),
        )
        AccountMenuItemRow(
            iconRes = R.drawable.ic_download,
            label = stringResource(R.string.account_menu_downloads),
            onClick = onOpenDownloads,
            modifier = Modifier.testTag("account-menu-downloads"),
        )
        if (profile.isCloud) {
            AccountMenuItemRow(
                iconRes = R.drawable.ic_credit_card,
                label = stringResource(R.string.account_menu_billing),
                trailingIconRes = R.drawable.ic_arrow_up_right,
                onClick = onOpenBilling,
                modifier = Modifier.testTag("account-menu-billing"),
            )
        }

        LineDivider(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            color = colors.border.copy(alpha = 0.8f),
        )

        if (profile.signedOutByServer) {
            AccountMenuItemRow(
                iconRes = R.drawable.ic_arrow_right,
                label = stringResource(R.string.action_connect_again),
                onClick = onConnectAgain,
                modifier = Modifier.testTag("account-menu-reconnect"),
            )
        }
        AccountMenuItemRow(
            iconRes = R.drawable.ic_sign_out,
            label = stringResource(R.string.account_menu_sign_out),
            onClick = onSignOut,
            modifier = Modifier.testTag("account-menu-sign-out"),
        )
    }
}

@Composable
private fun AccountBadgePill(
    text: String,
    @DrawableRes iconRes: Int?,
    tint: Color,
    containerColor: Color,
    borderColor: Color,
) {
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier =
            Modifier
                .background(containerColor, shape)
                .border(NostosSpacing.hairline, borderColor, shape)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = tint,
            )
        }
        Text(
            text = text,
            style =
                NostosType.detailMuted.copy(
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 14.sp,
                ),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AccountMenuItemRow(
    @DrawableRes iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes trailingIconRes: Int? = null,
) {
    val colors = NostosTheme.colors
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = colors.lightText,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailingIconRes != null) {
            Spacer(Modifier.width(8.dp))
            Icon(
                painter = painterResource(trailingIconRes),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = colors.muted,
            )
        }
    }
}

/** Confirmation dialog triggered from `Sign out` inside the Account sheet. */
@Composable
fun AccountSignOutDialog(
    pendingChanges: Int,
    busy: Boolean,
    onDismiss: () -> Unit,
    onOpenSettingsToSync: () -> Unit,
    onConfirmSignOut: () -> Unit,
) {
    val colors = NostosTheme.colors
    val body =
        if (pendingChanges > 0) {
            pluralStringResource(R.plurals.account_menu_sign_out_pending_body, pendingChanges, pendingChanges)
        } else {
            stringResource(R.string.account_menu_sign_out_body)
        }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.muted,
        title = {
            Text(
                text = stringResource(R.string.account_menu_sign_out_title),
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.medium)) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
                if (pendingChanges > 0) {
                    NostosButton(
                        text = stringResource(R.string.account_menu_open_settings_to_sync),
                        onClick = onOpenSettingsToSync,
                        enabled = !busy,
                        style = NostosButtonStyle.Outline,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirmSignOut,
                enabled = !busy,
            ) {
                Text(
                    text =
                        stringResource(
                            if (busy) R.string.account_menu_signing_out else R.string.account_menu_sign_out,
                        ),
                    color = if (busy) colors.muted else colors.error,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !busy,
            ) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    color = colors.muted,
                )
            }
        },
    )
}

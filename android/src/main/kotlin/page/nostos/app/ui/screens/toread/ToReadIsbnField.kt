package page.nostos.app.ui.screens.toread

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import page.nostos.app.R
import page.nostos.app.ui.capture.BarcodeScannerView
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

@Composable
internal fun ToReadIsbnField(
    editing: ToReadEditState,
    onIsbnChange: (String) -> Unit,
    onOpenScanner: () -> Unit,
    onCloseScanner: () -> Unit,
    onBarcodeScanned: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        NostosTextField(
            value = editing.isbn,
            onValueChange = onIsbnChange,
            label = stringResource(R.string.toread_field_isbn),
            trailing = {
                NostosIconButton(
                    painter = painterResource(R.drawable.ic_barcode),
                    contentDescription = stringResource(R.string.capture_scan_open),
                    onClick = onOpenScanner,
                    enabled = !editing.saving,
                    tint = colors.muted,
                )
            },
        )
        if (editing.lookupBusy) {
            Text(
                text = stringResource(R.string.toread_lookup_busy),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
        }
        editing.lookupMessage?.let { message ->
            Text(
                text =
                    stringResource(
                        when (message) {
                            ToReadIsbnMessage.NotFound -> R.string.toread_lookup_not_found
                            ToReadIsbnMessage.Unavailable -> R.string.toread_lookup_unavailable
                            ToReadIsbnMessage.InvalidIsbn -> R.string.toread_invalid_isbn
                        },
                    ),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
        }
        if (editing.scannerOpen) {
            Spacer(Modifier.height(NostosSpacing.medium))
            Text(
                text = stringResource(R.string.capture_scan_help),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            Spacer(Modifier.height(NostosSpacing.medium))
            BarcodeScannerView(
                onBarcode = onBarcodeScanned,
                modifier = Modifier.fillMaxWidth().height(NostosSizes.scannerPreviewHeight),
            )
            Spacer(Modifier.height(NostosSpacing.small))
            NostosButton(
                text = stringResource(R.string.capture_scan_close),
                onClick = onCloseScanner,
                style = NostosButtonStyle.Outline,
            )
        }
    }
}

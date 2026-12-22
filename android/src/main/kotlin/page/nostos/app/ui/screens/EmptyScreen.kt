package page.nostos.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme

/** A screen with nothing to show yet: its title and one calm sentence. */
@Composable
internal fun EmptyScreen(
    title: String,
    message: String,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = NostosSpacing.screen, vertical = NostosSpacing.screen),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge,
            color = NostosTheme.colors.text,
        )
        Text(
            text = message,
            modifier = Modifier.padding(top = NostosSpacing.small),
            style = MaterialTheme.typography.bodyLarge,
            color = NostosTheme.colors.muted,
        )
    }
}

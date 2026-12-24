package com.flixclusive.provider.app.nightjar.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.flixclusive.provider.app.nightjar.ui.PartyIcon
import com.flixclusive.provider.app.nightjar.ui.WideButton

private val steps =
    listOf(
        "Open Cloudflare" to "Use the button below.",
        "Sign in" to "Use any option you like, or create a free account.",
        "Deploy the relay" to "Follow the steps on the page and keep the suggested settings. It may ask you to connect a Git account to hold a copy.",
        "Copy the address" to "It ends in workers.dev. You find it on the page of your new Worker.",
        "Paste it here" to "Put it under Relay address. When a check mark appears, create a room.",
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RelayGuide(onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = "Set up your relay", style = MaterialTheme.typography.headlineSmall)
                Hint("The relay passes play, pause and chat between your devices. You set it up once, and only the host needs one.")
            }
            steps.forEachIndexed { index, (title, detail) -> Step(index + 1, title, detail) }
            WideButton(text = "Open Cloudflare", icon = PartyIcon.RELAY, modifier = Modifier.fillMaxWidth()) { uriHandler.openUri(DEPLOY_URL) }
            Hint("The free plan covers 100,000 requests a day. Past that, parties stop until the next day. You are not charged.")
        }
    }
}

@Composable
private fun Step(number: Int, title: String, detail: String) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(
            modifier = Modifier.size(32.dp).background(colors.surfaceContainerHighest, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "$number", style = MaterialTheme.typography.labelLarge, color = colors.primary)
        }
        Column(modifier = Modifier.weight(1f, fill = true)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Hint(detail)
        }
    }
}

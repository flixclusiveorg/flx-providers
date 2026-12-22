package com.flixclusive.provider.app.skipit.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flixclusive.provider.app.skipit.segment.SegmentType
import com.flixclusive.provider.app.skipit.segment.SkipMode
import com.flixclusive.provider.app.skipit.ui.SkipItIcon
import com.flixclusive.provider.app.skipit.ui.SkipItTheme
import com.flixclusive.provider.app.skipit.ui.icon
import com.flixclusive.provider.app.skipit.ui.vector
import com.flixclusive.provider.extensions.getBoolAsFlow
import com.flixclusive.provider.extensions.getString
import com.flixclusive.provider.extensions.getStringAsFlow
import com.flixclusive.provider.extensions.setBool
import com.flixclusive.provider.extensions.setString
import kotlinx.coroutines.launch

@Composable
internal fun SkipItSettingsScreen(settings: DataStore<Preferences>) =
    SkipItTheme {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Header()
            SettingsCard {
                SegmentType.entries.forEach { ModeRow(settings, it) }
            }
            SettingsCard {
                MarkRow(settings)
                KeyField(settings, PrefsKey.THEINTRODB_KEY, "TheIntroDB", "https://theintrodb.org")
                KeyField(settings, PrefsKey.INTRODB_KEY, "IntroDB", "https://introdb.app")
                IconRow(icon = SkipItIcon.CHECK, text = "AniSkip") { LinkButton("AniSkip", "https://aniskip.com") }
                Text(
                    text = "Keys are only for sharing, and only go to their own service.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

@Composable
private fun Header() {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier.size(56.dp).clip(MaterialTheme.shapes.medium).background(colors.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(SkipItIcon.BRAND.vector, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(36.dp))
        }
        Column {
            Text(text = "SkipIt", style = MaterialTheme.typography.headlineSmall, color = colors.onBackground)
            Text(
                text = "Applies the next time you play.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { content() }
    }
}

@Composable
private fun IconRow(icon: SkipItIcon, text: String, content: @Composable () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon.vector, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(text = text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f, fill = true))
        content()
    }
}

@Composable
private fun ModeRow(settings: DataStore<Preferences>, type: SegmentType) {
    val scope = rememberCoroutineScope()
    val name by settings
        .getStringAsFlow(PrefsKey.mode(type))
        .collectAsStateWithLifecycle(initialValue = null)

    IconRow(icon = type.icon, text = type.label) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SkipMode.entries.forEach { mode ->
                ModeChoice(
                    mode = mode,
                    isSelected = skipModeOf(name) == mode,
                    onClick = { scope.launch { settings.setString(PrefsKey.mode(type), mode.name) } },
                )
            }
        }
    }
}

@Composable
private fun ModeChoice(mode: SkipMode, isSelected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tint = if (isSelected) colors.onPrimary else colors.onSurfaceVariant
    Row(
        modifier =
            Modifier
                .clip(CircleShape)
                .background(if (isSelected) colors.primary else colors.surfaceContainerHighest)
                .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
                .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = mode.icon.vector,
            contentDescription = if (isSelected) null else mode.label,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        if (isSelected) Text(text = mode.label, style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1)
    }
}

@Composable
private fun MarkRow(settings: DataStore<Preferences>) {
    val scope = rememberCoroutineScope()
    val canMark by settings
        .getBoolAsFlow(PrefsKey.CAN_MARK, defValue = true)
        .collectAsStateWithLifecycle(initialValue = true)

    IconRow(icon = SkipItIcon.FLAG, text = "Mark when paused") {
        Switch(
            checked = canMark,
            onCheckedChange = { scope.launch { settings.setBool(PrefsKey.CAN_MARK, it) } },
        )
    }
}

@Composable
private fun KeyField(settings: DataStore<Preferences>, key: String, service: String, url: String) {
    val scope = rememberCoroutineScope()
    var value by remember { mutableStateOf("") }

    LaunchedEffect(key) { value = settings.getString(key, null).orEmpty() }

    OutlinedTextField(
        value = value,
        onValueChange = { typed ->
            value = typed
            scope.launch { settings.setString(key, typed.trim().ifEmpty { null }) }
        },
        label = { Text(text = service) },
        leadingIcon = { Icon(SkipItIcon.KEY.vector, contentDescription = "API key") },
        trailingIcon = { LinkButton(service, url) },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        visualTransformation = PasswordVisualTransformation(),
        // Keeps the keyboard from learning or suggesting the key.
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun LinkButton(service: String, url: String) {
    val uriHandler = LocalUriHandler.current
    IconButton(onClick = { uriHandler.openUri(url) }) {
        Icon(
            imageVector = SkipItIcon.LINK.vector,
            contentDescription = "Open $service",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
    }
}

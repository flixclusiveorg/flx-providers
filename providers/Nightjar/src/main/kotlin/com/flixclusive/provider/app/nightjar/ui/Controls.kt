package com.flixclusive.provider.app.nightjar.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val DISABLED_ALPHA = 0.38f
private val controlHeight = 48.dp

@Composable
internal fun PartyGlyph(icon: PartyIcon, tint: Color, description: String? = null, size: Dp = 24.dp) =
    Icon(icon.vector, contentDescription = description, tint = tint, modifier = Modifier.size(size))

@Composable
internal fun WideButton(text: String, icon: PartyIcon, modifier: Modifier = Modifier, isEnabled: Boolean = true, onClick: () -> Unit) =
    Row(
        modifier =
            modifier
                .alpha(if (isEnabled) 1f else DISABLED_ALPHA)
                .clip(CircleShape)
                .background(Color(Brand.accent))
                .clickable(enabled = isEnabled, role = Role.Button, onClick = onClick)
                .heightIn(min = controlHeight)
                .padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PartyGlyph(icon, tint = Color(Brand.onAccent))
        Text(text = text, color = Color(Brand.onAccent), fontWeight = FontWeight.SemiBold, maxLines = 1)
    }

@Composable
internal fun RoundButton(
    icon: PartyIcon,
    description: String,
    tint: Color = Color(Brand.text),
    fill: Color = Color(Brand.chip),
    onClick: () -> Unit,
) = Box(
    modifier = Modifier.size(controlHeight).clip(CircleShape).background(fill).clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { PartyGlyph(icon, tint, description) }

@Composable
internal fun Field(
    value: String,
    hint: String,
    icon: PartyIcon,
    modifier: Modifier = Modifier,
    isAddress: Boolean = false,
    end: @Composable () -> Unit = {},
    onChange: (String) -> Unit,
) = BasicTextField(
    value = value,
    onValueChange = onChange,
    singleLine = true,
    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color(Brand.text)),
    cursorBrush = SolidColor(Color(Brand.accent)),
    keyboardOptions = KeyboardOptions(keyboardType = if (isAddress) KeyboardType.Uri else KeyboardType.Text),
    modifier = modifier.semantics { contentDescription = hint },
    decorationBox = { input ->
        Row(
            modifier = Modifier.clip(CircleShape).background(Color(Brand.chip)).heightIn(min = controlHeight).padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PartyGlyph(icon, tint = Color(Brand.accent))
            Box(modifier = Modifier.weight(1f, fill = true)) {
                if (value.isEmpty()) Text(text = hint, style = MaterialTheme.typography.bodyLarge, color = Color(Brand.mutedText))
                input()
            }
            end()
        }
    },
)

@Composable
internal fun Toggle(text: String, icon: PartyIcon, isOn: Boolean, onChange: (Boolean) -> Unit) =
    Row(
        modifier = Modifier.heightIn(min = controlHeight).toggleable(value = isOn, role = Role.Switch, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PartyGlyph(icon, tint = Color(if (isOn) Brand.accent else Brand.mutedText))
        Text(text = text, modifier = Modifier.weight(1f, fill = true))
        val shift by animateDpAsState(if (isOn) 20.dp else 0.dp, label = "toggle")
        Box(modifier = Modifier.clip(CircleShape).background(Color(if (isOn) Brand.accent else Brand.chip)).size(48.dp, 28.dp).padding(4.dp)) {
            Box(modifier = Modifier.offset(x = shift).size(20.dp).background(Color(if (isOn) Brand.onAccent else Brand.mutedText), CircleShape))
        }
    }

package com.moneytracker.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.moneytracker.app.data.local.AiEngineMode
import com.moneytracker.app.ui.haptics.LocalAppHaptics

/**
 * What actually happens with the user's data right now. Cloud is "on" only when a cloud mode
 * is selected, AI is enabled, a key is saved and consent was given; otherwise it's on-device.
 */
fun isCloudAiActive(mode: AiEngineMode, isAiEnabled: Boolean, hasKey: Boolean, hasConsent: Boolean): Boolean =
    mode != AiEngineMode.ON_DEVICE_ONLY && isAiEnabled && hasKey && hasConsent

/** Small header badge that shows where data is processed. Tap opens the privacy sheet. */
@Composable
fun PrivacyModeBadge(
    isCloudActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    val label = if (isCloudActive) "Cloud AI on" else "On-device"
    Surface(
        shape = RoundedCornerShape(50),
        color = if (isCloudActive) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button) {
                haptics.click()
                onClick()
            }
            .semantics { contentDescription = "Privacy: $label. Opens privacy settings." },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (isCloudActive) Icons.Outlined.Cloud else Icons.Outlined.Shield,
                contentDescription = null,
                tint = if (isCloudActive) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (isCloudActive) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
    }
}

/**
 * Plain-language privacy chooser. Shown once on first launch, and from the header badge.
 * Picking a cloud mode never sends anything by itself: it still needs a key and consent.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyModeSheet(
    currentMode: AiEngineMode,
    isCloudActive: Boolean,
    hasSavedKey: Boolean,
    onChoose: (AiEngineMode) -> Unit,
    onClose: () -> Unit,
) {
    val haptics = LocalAppHaptics.current
    var selected by remember(currentMode) { mutableStateOf(currentMode) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Where your data is processed", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                text = if (isCloudActive) {
                    "Right now: cloud AI is on. Message text (with account numbers, balances and phone numbers removed) is sent to Google's Gemini API using your key."
                } else {
                    "Right now: everything stays on this phone. Bank alerts are read and parsed on-device."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            PrivacyOption(
                title = "On-device only",
                body = "Nothing leaves your phone. Parsing and the spending assistant run locally.",
                isSelected = selected == AiEngineMode.ON_DEVICE_ONLY,
                onSelect = { selected = AiEngineMode.ON_DEVICE_ONLY },
            )
            PrivacyOption(
                title = "Auto",
                body = "On-device first. With your own Google AI Studio key and consent, the assistant and insights use cloud Gemini.",
                isSelected = selected == AiEngineMode.AUTO_PIXEL_FIRST,
                onSelect = { selected = AiEngineMode.AUTO_PIXEL_FIRST },
            )
            PrivacyOption(
                title = "Cloud",
                body = "Cloud Gemini for parsing, the assistant and insights. Needs your key and consent.",
                isSelected = selected == AiEngineMode.CLOUD_ONLY,
                onSelect = { selected = AiEngineMode.CLOUD_ONLY },
            )

            if (selected != AiEngineMode.ON_DEVICE_ONLY && !hasSavedKey) {
                Text(
                    text = "No API key saved yet, so this works like on-device until you add one in Settings > AI.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Button(
                onClick = {
                    haptics.success()
                    onChoose(selected)
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Save") }
        }
    }
}

@Composable
private fun PrivacyOption(
    title: String,
    body: String,
    isSelected: Boolean,
    onSelect: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onSelect),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            RadioButton(selected = isSelected, onClick = null)
            Spacer(modifier = Modifier.size(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

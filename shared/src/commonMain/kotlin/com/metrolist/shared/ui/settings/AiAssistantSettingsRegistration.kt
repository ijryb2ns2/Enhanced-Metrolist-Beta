/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@file:Suppress("FunctionName", "ktlint:standard:no-wildcard-imports")

package com.metrolist.shared.ui.settings

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import com.metrolist.shared.ai.OnDeviceAiBridge
import com.metrolist.shared.generated.resources.*
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.icons.MetrolistIcons
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SettingsUiRegistryBuilder.registerAiAssistantSettings(host: SharedSettingsHost) {
    if (SettingsPageId.AI_ASSISTANT !in host.availablePages) return
    val settings = Settings.shared
    val engineSummary =
        if (settings.aiAssistantUseAppleModel && OnDeviceAiBridge.isAvailable) {
            stringResource(Res.string.ai_assistant_engine_apple)
        } else {
            stringResource(Res.string.ai_assistant_engine_builtin)
        }
    page(
        id = SettingsPageId.AI_ASSISTANT,
        title = stringResource(Res.string.ai_assistant_title),
        subtitle = stringResource(Res.string.ai_assistant_settings_desc),
        icon = MetrolistIcons.Outlined.AutoAwesome,
        tone = SettingsTone.PURPLE,
    ) {
        group("aiAssistantCore", stringResource(Res.string.ai_assistant_title)) {
            switch(
                id = "aiAssistantEnabled",
                title = stringResource(Res.string.ai_assistant_enable),
                description = stringResource(Res.string.ai_assistant_enable_desc),
                checked = settings.aiAssistantEnabled,
            ) { settings.aiAssistantEnabled = it }
            switch(
                id = "aiAssistantShowNavTab",
                title = stringResource(Res.string.ai_assistant_show_nav_tab),
                description = stringResource(Res.string.ai_assistant_show_nav_tab_desc),
                checked = settings.aiAssistantShowNavTab,
                enabled = settings.aiAssistantEnabled,
            ) { settings.aiAssistantShowNavTab = it }
            if (OnDeviceAiBridge.isAvailable) {
                switch(
                    id = "aiAssistantUseAppleModel",
                    title = stringResource(Res.string.ai_assistant_use_apple_model),
                    description = "${stringResource(Res.string.ai_assistant_use_apple_model_desc)}\n$engineSummary",
                    checked = settings.aiAssistantUseAppleModel,
                    enabled = settings.aiAssistantEnabled,
                ) { settings.aiAssistantUseAppleModel = it }
            }
        }
    }
}

package com.example.vpn.service

import com.example.domain.model.DailySniRotator
import com.example.domain.model.ManualOverrideKey
import com.example.domain.model.NetworkPreset
import com.example.domain.model.NetworkPresetTrigger
import com.example.domain.model.VpnSettings

data class PresetAutoSwitchResult(
    val applied: Boolean,
    val matchedPreset: NetworkPreset? = null,
    val updatedSettings: VpnSettings,
    val dailySniApplied: String? = null,
    val tunnelParamsChanged: Boolean = false,
)

/**
 * Modular helper resolving automatic transport-to-preset switching (Wi-Fi / Mobile / Weak 2G)
 * without clobbering manually pinned presets, user manual overrides, or active server selection.
 */
object VpnPresetAutoSwitchHelper {

    fun evaluateAutoSwitch(
        currentSettings: VpnSettings,
        previousTransport: NetworkPresetTrigger?,
        confirmedTransport: NetworkPresetTrigger?,
        sniCatalog: List<String> = emptyList(),
        nowMillis: Long = System.currentTimeMillis(),
        allowMatchWhenActiveMismatches: Boolean = false,
    ): PresetAutoSwitchResult {
        if (!currentSettings.autoSwitchPresetsByNetwork || confirmedTransport == null) {
            return PresetAutoSwitchResult(applied = false, updatedSettings = currentSettings)
        }

        val activePreset = currentSettings.networkPresets.firstOrNull {
            it.id == currentSettings.activePresetId
        }
        val isManualPresetPinned = activePreset?.trigger == NetworkPresetTrigger.MANUAL ||
            ManualOverrideKey.PRESET in currentSettings.manualOverrides
        if (isManualPresetPinned) {
            return PresetAutoSwitchResult(applied = false, updatedSettings = currentSettings)
        }

        val matchingPreset = currentSettings.networkPresets.firstOrNull {
            it.trigger == confirmedTransport
        } ?: return PresetAutoSwitchResult(applied = false, updatedSettings = currentSettings)

        if (matchingPreset.id == currentSettings.activePresetId) {
            return PresetAutoSwitchResult(applied = false, updatedSettings = currentSettings)
        }

        val transportChanged = previousTransport != null && previousTransport != confirmedTransport
        val activeMismatches = allowMatchWhenActiveMismatches &&
            (activePreset == null || activePreset.trigger != confirmedTransport)
        if (!transportChanged && !activeMismatches && allowMatchWhenActiveMismatches) {
            return PresetAutoSwitchResult(applied = false, updatedSettings = currentSettings)
        }

        val canRotateSni = (currentSettings.autoRotateSniDaily || matchingPreset.autoRotateSniDaily) &&
            ManualOverrideKey.CUSTOM_SNI !in currentSettings.manualOverrides
        val dailySni = if (canRotateSni) {
            DailySniRotator.resolveForPreset(
                preset = matchingPreset,
                region = matchingPreset.bypassRegionOverride ?: currentSettings.bypassRegion,
                catalog = sniCatalog,
                epochDay = DailySniRotator.currentEpochDay(nowMillis),
            )
        } else {
            null
        }

        // Preserve user's server sovereignty: auto-switching a network preset NEVER jumps servers
        // unless the preset explicitly pins a server ID AND user did not lock SERVER.
        val updated = currentSettings.applyPreset(
            preset = matchingPreset,
            respectManualOverrides = true,
            dailySniOverride = dailySni,
        ).let { appliedSettings ->
            if (dailySni != null && !dailySni.equals(currentSettings.customSni, ignoreCase = true)) {
                appliedSettings.copy(lastDailySniRotationMillis = nowMillis)
            } else {
                appliedSettings
            }
        }

        val tunnelParamsChanged = updated.bypassMethod != currentSettings.bypassMethod ||
            updated.sniSpoofingMode != currentSettings.sniSpoofingMode ||
            updated.customSni != currentSettings.customSni ||
            updated.slidingTunnelMode != currentSettings.slidingTunnelMode ||
            updated.tunMtu != currentSettings.tunMtu

        return PresetAutoSwitchResult(
            applied = true,
            matchedPreset = matchingPreset,
            updatedSettings = updated,
            dailySniApplied = dailySni,
            tunnelParamsChanged = tunnelParamsChanged,
        )
    }
}

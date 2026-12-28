package com.example.vpn.service

import com.example.domain.model.DailySniRotator
import com.example.domain.model.ManualOverrideKey
import com.example.domain.model.VpnSettings

data class DailySniEvaluation(
    val shouldUpdate: Boolean,
    val nextSni: String,
    val nextRotationTimestampMillis: Long,
    val rotatedSniValue: Boolean,
)

/**
 * Coordinates global 24-hour automatic SNI camouflage rotation across [FptnVpnService] and [FptnViewModel].
 *
 * - Enabled by default (`VpnSettings.autoRotateSniDaily == true`).
 * - Strictly respects [ManualOverrideKey.CUSTOM_SNI]: if the user explicitly typed/locked a custom SNI,
 *   auto-rotation never overwrites it.
 * - Rotates once every 24 hours (`>= 86_400_000L` ms) using region-appropriate domains from
 *   [DailySniRotator], always picking a domain distinct from the current one when possible.
 */
object VpnDailySniController {

    fun evaluate(
        settings: VpnSettings,
        catalog: List<String> = emptyList(),
        nowMillis: Long = System.currentTimeMillis(),
        deviceSalt: Long = 0L,
    ): DailySniEvaluation {
        val currentSni = settings.customSni.trim().ifBlank { VpnSettings.DEFAULT_SNI_DOMAIN }
        if (!settings.autoRotateSniDaily || ManualOverrideKey.CUSTOM_SNI in settings.manualOverrides) {
            return DailySniEvaluation(
                shouldUpdate = false,
                nextSni = currentSni,
                nextRotationTimestampMillis = settings.lastDailySniRotationMillis,
                rotatedSniValue = false,
            )
        }

        val lastTs = settings.lastDailySniRotationMillis
        val activePreset = settings.networkPresets.firstOrNull { it.id == settings.activePresetId }

        // First-time baseline initialization for existing upgrades
        if (lastTs <= 0L) {
            val shouldSwapDefault = currentSni.equals(VpnSettings.DEFAULT_SNI_DOMAIN, ignoreCase = true)
            val resolved = if (shouldSwapDefault) {
                resolveFreshSni(settings, activePreset, catalog, nowMillis, deviceSalt, currentSni)
            } else {
                currentSni
            }
            return DailySniEvaluation(
                shouldUpdate = true,
                nextSni = resolved,
                nextRotationTimestampMillis = nowMillis,
                rotatedSniValue = !resolved.equals(currentSni, ignoreCase = true),
            )
        }

        val elapsed = nowMillis - lastTs
        if (elapsed < DailySniRotator.MILLIS_PER_DAY) {
            return DailySniEvaluation(
                shouldUpdate = false,
                nextSni = currentSni,
                nextRotationTimestampMillis = lastTs,
                rotatedSniValue = false,
            )
        }

        val nextSni = resolveFreshSni(settings, activePreset, catalog, nowMillis, deviceSalt, currentSni)
        return DailySniEvaluation(
            shouldUpdate = true,
            nextSni = nextSni,
            nextRotationTimestampMillis = nowMillis,
            rotatedSniValue = !nextSni.equals(currentSni, ignoreCase = true),
        )
    }

    /** Immediate user-requested SNI rotation (e.g. "Сменить SNI сейчас" button). */
    fun rotateImmediately(
        settings: VpnSettings,
        catalog: List<String> = emptyList(),
        nowMillis: Long = System.currentTimeMillis(),
        salt: Long = System.nanoTime(),
    ): DailySniEvaluation {
        val currentSni = settings.customSni.trim().ifBlank { VpnSettings.DEFAULT_SNI_DOMAIN }
        val nextSni = DailySniRotator.pickNextDistinctSni(
            region = settings.bypassRegion,
            catalog = catalog,
            currentSni = currentSni,
            salt = salt,
        )
        return DailySniEvaluation(
            shouldUpdate = true,
            nextSni = nextSni,
            nextRotationTimestampMillis = nowMillis,
            rotatedSniValue = !nextSni.equals(currentSni, ignoreCase = true),
        )
    }

    fun millisUntilNextRotation(
        settings: VpnSettings,
        nowMillis: Long = System.currentTimeMillis(),
    ): Long {
        if (!settings.autoRotateSniDaily || ManualOverrideKey.CUSTOM_SNI in settings.manualOverrides) {
            return -1L
        }
        val lastTs = settings.lastDailySniRotationMillis
        if (lastTs <= 0L) return 0L
        return (lastTs + DailySniRotator.MILLIS_PER_DAY - nowMillis).coerceAtLeast(0L)
    }

    private fun resolveFreshSni(
        settings: VpnSettings,
        activePreset: com.example.domain.model.NetworkPreset?,
        catalog: List<String>,
        nowMillis: Long,
        deviceSalt: Long,
        currentSni: String,
    ): String {
        val epochDay = DailySniRotator.currentEpochDay(nowMillis)
        val candidate = if (activePreset != null && activePreset.overrideBypass && activePreset.autoRotateSniDaily) {
            DailySniRotator.resolveForPreset(
                preset = activePreset,
                region = settings.bypassRegion,
                catalog = catalog,
                epochDay = epochDay,
                deviceSalt = deviceSalt,
            )
        } else {
            DailySniRotator.resolveGlobalDaily(
                region = settings.bypassRegion,
                catalog = catalog,
                epochDay = epochDay,
                deviceSalt = deviceSalt,
                currentSni = currentSni,
            )
        }
        return if (candidate.equals(currentSni, ignoreCase = true)) {
            DailySniRotator.pickNextDistinctSni(
                region = settings.bypassRegion,
                catalog = catalog,
                currentSni = currentSni,
                salt = epochDay xor deviceSalt xor 0x517CC1B727220A95L,
            )
        } else {
            candidate
        }
    }
}

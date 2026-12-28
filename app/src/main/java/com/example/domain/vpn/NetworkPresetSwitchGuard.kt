package com.example.domain.vpn

import com.example.domain.model.NetworkPresetTrigger
import java.util.concurrent.ConcurrentHashMap

/**
 * Result of actively probing a candidate physical network (Wi-Fi / Cellular / Ethernet)
 * before switching Network Presets or tearing down a working VPN tunnel.
 */
enum class NetworkProbeVerdict {
    /** Network is validated / reachable and can reach the FPTN server without a captive portal. */
    USABLE,

    /** Network has a captive portal / registration page (e.g. metro, cafe, airport open Wi-Fi). */
    CAPTIVE_PORTAL,

    /** Network cannot reach the FPTN server or internet (dead AP / blocked uplink). */
    UNREACHABLE,
}

/**
 * Decision produced by [NetworkPresetSwitchGuard] when a new physical network appears
 * or an existing network's capabilities change.
 */
enum class PresetProbeDecision {
    /** Run an active connectivity probe on this network before deciding whether to switch. */
    SHOULD_PROBE,

    /** Already verified as usable for this exact network handle + link signature. */
    ALREADY_VERIFIED_USABLE,

    /** Already known captive-portal or dead for this exact network; keep current preset & tunnel untouched. */
    SKIP_KNOWN_UNUSABLE,
}

/**
 * Pure, deterministic guard that prevents unvalidated or captive-portal Wi-Fi networks from
 * hijacking the active Network Preset or tearing down a working VPN tunnel:
 *
 * - Rejects any network with `isCaptivePortal == true` immediately (never switches preset).
 * - Ranks validated networks strictly above unvalidated networks so a broken open Wi-Fi
 *   never outranks a working 4G/5G cellular uplink.
 * - Remembers per-network verdicts keyed by `(networkKey, linkSignature)`:
 *   - If Wi-Fi #1 fails the probe ("нет-нет"), it stays blocked -> preset & VPN remain untouched.
 *   - If the user switches to Wi-Fi #2 (different `networkKey` or `linkSignature`), a fresh check
 *     runs automatically ("да-да / нет-нет").
 *   - If Wi-Fi #1 later finishes captive-portal sign-in (`isValidated == true && !isCaptivePortal`),
 *     its blocked verdict is automatically cleared and it is re-tested right away.
 */
class NetworkPresetSwitchGuard {

    data class NetworkRecord(
        val networkKey: String,
        val linkSignature: String,
        val transport: NetworkPresetTrigger,
        val isValidated: Boolean,
        val isCaptivePortal: Boolean,
        val verdict: NetworkProbeVerdict? = null,
    )

    private val records = ConcurrentHashMap<String, NetworkRecord>()

    fun clear() {
        records.clear()
    }

    fun onNetworkLost(networkKey: String) {
        records.remove(networkKey)
    }

    /**
     * Updates observed capabilities for [networkKey] and returns whether the caller should
     * run an active connectivity probe now.
     */
    fun onNetworkObserved(
        networkKey: String,
        linkSignature: String,
        transport: NetworkPresetTrigger,
        isValidated: Boolean,
        isCaptivePortal: Boolean,
    ): PresetProbeDecision {
        val prev = records[networkKey]

        if (isCaptivePortal) {
            records[networkKey] = NetworkRecord(
                networkKey = networkKey,
                linkSignature = linkSignature,
                transport = transport,
                isValidated = false,
                isCaptivePortal = true,
                verdict = NetworkProbeVerdict.CAPTIVE_PORTAL,
            )
            return PresetProbeDecision.SKIP_KNOWN_UNUSABLE
        }

        val linkChanged = prev != null &&
            linkSignature.isNotEmpty() &&
            prev.linkSignature.isNotEmpty() &&
            prev.linkSignature != linkSignature

        val newlyValidatedAfterFailure = prev != null &&
            isValidated &&
            !prev.isValidated &&
            prev.verdict != NetworkProbeVerdict.USABLE

        val effectivePrevVerdict = when {
            prev == null -> null
            linkChanged -> null
            newlyValidatedAfterFailure -> null
            else -> prev.verdict
        }

        val updated = NetworkRecord(
            networkKey = networkKey,
            linkSignature = linkSignature.ifEmpty { prev?.linkSignature.orEmpty() },
            transport = transport,
            isValidated = isValidated,
            isCaptivePortal = false,
            verdict = effectivePrevVerdict,
        )
        records[networkKey] = updated

        return when (effectivePrevVerdict) {
            NetworkProbeVerdict.USABLE -> PresetProbeDecision.ALREADY_VERIFIED_USABLE
            NetworkProbeVerdict.CAPTIVE_PORTAL,
            NetworkProbeVerdict.UNREACHABLE,
            -> PresetProbeDecision.SKIP_KNOWN_UNUSABLE
            null -> PresetProbeDecision.SHOULD_PROBE
        }
    }

    /**
     * Records the outcome of an active connectivity probe for [networkKey].
     * Returns true if the network passed and is safe for switching presets / routing.
     */
    fun recordProbeVerdict(
        networkKey: String,
        linkSignature: String,
        transport: NetworkPresetTrigger,
        verdict: NetworkProbeVerdict,
    ): Boolean {
        val prev = records[networkKey]
        records[networkKey] = NetworkRecord(
            networkKey = networkKey,
            linkSignature = linkSignature.ifEmpty { prev?.linkSignature.orEmpty() },
            transport = transport,
            isValidated = (verdict == NetworkProbeVerdict.USABLE) || (prev?.isValidated == true),
            isCaptivePortal = verdict == NetworkProbeVerdict.CAPTIVE_PORTAL,
            verdict = verdict,
        )
        return verdict == NetworkProbeVerdict.USABLE
    }

    /**
     * Returns true when [networkKey] is explicitly known to be captive-portal or unreachable.
     */
    fun isKnownUnusable(networkKey: String): Boolean {
        val rec = records[networkKey] ?: return false
        return rec.isCaptivePortal ||
            rec.verdict == NetworkProbeVerdict.CAPTIVE_PORTAL ||
            rec.verdict == NetworkProbeVerdict.UNREACHABLE
    }

    /**
     * Returns true when [networkKey] has either passed active probe verification or is
     * Android-validated without any captive portal / failure verdict.
     */
    fun isVerifiedUsable(networkKey: String): Boolean {
        val rec = records[networkKey] ?: return false
        if (rec.isCaptivePortal) return false
        return rec.verdict == NetworkProbeVerdict.USABLE ||
            (rec.verdict == null && rec.isValidated)
    }

    /**
     * Selects the best usable physical network key among currently tracked networks.
     *
     * Priority order (strictly prevents captive-portal/dead Wi-Fi from beating working 4G/5G):
     * 1. Verified usable (or Android-validated) Wi-Fi / Ethernet
     * 2. Verified usable (or Android-validated) Mobile / 2G
     * 3. Unprobed non-captive Wi-Fi / Ethernet (only if NO validated network exists)
     * 4. Unprobed non-captive Mobile / 2G (only if NO validated network exists)
     * Returns null when every tracked network is captive-portal or unreachable.
     */
    fun selectBestUsableNetwork(): NetworkRecord? {
        val usable = records.values.filterNot { rec ->
            rec.isCaptivePortal ||
                rec.verdict == NetworkProbeVerdict.CAPTIVE_PORTAL ||
                rec.verdict == NetworkProbeVerdict.UNREACHABLE
        }
        if (usable.isEmpty()) return null

        val validated = usable.filter { it.verdict == NetworkProbeVerdict.USABLE || it.isValidated }
        val pool = validated.ifEmpty { usable }
        return pool.firstOrNull { it.transport == NetworkPresetTrigger.WIFI }
            ?: pool.firstOrNull { it.transport == NetworkPresetTrigger.MOBILE }
            ?: pool.firstOrNull { it.transport == NetworkPresetTrigger.WEAK_2G }
            ?: pool.firstOrNull()
    }

    companion object {
        /**
         * Pure capability filter usable both in Android runtime and JVM unit tests.
         */
        fun isCapabilitiesUsable(
            hasInternet: Boolean,
            isVpn: Boolean,
            isCaptivePortal: Boolean,
        ): Boolean = hasInternet && !isVpn && !isCaptivePortal
    }
}

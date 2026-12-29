package com.example.data.repository

import com.example.data.local.SettingsDataStore
import com.example.domain.dns.DnsEndpointParser
import com.example.domain.model.AppLanguage
import com.example.domain.model.BackgroundGradientStyle
import com.example.domain.model.BypassRegion
import com.example.domain.model.DnsMode
import com.example.domain.model.FlagMatrixDirection
import com.example.domain.model.GlassMaterialStyle
import com.example.domain.model.GlowBarMode
import com.example.domain.model.HotspotBand
import com.example.domain.model.HotspotSecurity
import com.example.domain.model.ManualOverrideKey
import com.example.domain.model.MaterialPalettePreset
import com.example.domain.model.NetworkPresetCodec
import com.example.domain.model.NotificationDisplayMode
import com.example.domain.model.ServerRoutingRuleCodec
import com.example.domain.model.ServerSortOrder
import com.example.domain.model.SniSpoofingMode
import com.example.domain.model.SplitTunnelMode
import com.example.domain.model.ThemeMode
import com.example.domain.model.TokenProfile
import com.example.domain.model.VpnSettings
import com.example.domain.model.WeatherEffectMode
import com.example.domain.vpn.WatchdogSensitivity
import org.json.JSONArray
import org.json.JSONObject

data class BackupPayload(
    val profiles: List<BackupProfileEntry>,
    val settings: VpnSettings,
    val detectedFormat: BackupFormat = BackupFormat.FULL_CLIENT,
)

enum class BackupFormat(val title: String) {
    ENCRYPTED_FULL("Зашифрованная копия (AES-256)"),
    FULL_CLIENT("Полная резервная копия (v18)"),
    OFFICIAL_COMPATIBLE("Совместимый формат FPTN"),
    RAW_TOKENS("Токены fptn:/fptnb:"),
}

data class BackupProfileEntry(
    val name: String,
    val rawToken: String,
    val enabled: Boolean,
)

object BackupCodec {

    private const val BACKUP_SCHEMA_VERSION = 18
    private const val ENCRYPTED_FORMAT = "fptn_client_encrypted"
    private const val PBKDF2_ITERATIONS = 120_000
    private const val AES_KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    /**
     * Checks whether [rawText] is a password-encrypted FPTN client backup envelope.
     */
    fun isEncryptedBackup(rawText: String): Boolean {
        val trimmed = rawText.trim()
        if (!trimmed.startsWith("{")) return false
        return runCatching {
            JSONObject(trimmed).optString("format") == ENCRYPTED_FORMAT
        }.getOrDefault(false)
    }

    /**
     * Encrypts a full backup (including VPN access tokens and hotspot password) using
     * PBKDF2-HMAC-SHA256 (120,000 iterations) + AES-256-GCM with random salt and IV.
     */
    fun encodeEncrypted(
        profiles: List<TokenProfile>,
        settings: VpnSettings,
        passphrase: String,
    ): String {
        val pass = passphrase.trim()
        require(pass.length >= 4) { "Пароль шифрования должен содержать минимум 4 символа." }

        val plaintextJson = encode(
            profiles = profiles,
            settings = settings,
            includeSensitiveSecrets = true,
        )
        val rng = java.security.SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(GCM_IV_BYTES).also { rng.nextBytes(it) }
        val keyBytes = deriveAesKey(pass, salt, PBKDF2_ITERATIONS)
        val ciphertext = try {
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            val keySpec = javax.crypto.spec.SecretKeySpec(keyBytes, "AES")
            cipher.init(
                javax.crypto.Cipher.ENCRYPT_MODE,
                keySpec,
                javax.crypto.spec.GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            cipher.doFinal(plaintextJson.toByteArray(Charsets.UTF_8))
        } finally {
            keyBytes.fill(0)
        }

        val envelope = JSONObject().apply {
            put("format", ENCRYPTED_FORMAT)
            put("schema_version", BACKUP_SCHEMA_VERSION)
            put("exported_at", System.currentTimeMillis())
            put("kdf", "PBKDF2WithHmacSHA256")
            put("iterations", PBKDF2_ITERATIONS)
            put("cipher", "AES-256-GCM")
            put("salt_b64", encodeBase64(salt))
            put("iv_b64", encodeBase64(iv))
            put("ciphertext_b64", encodeBase64(ciphertext))
        }
        return envelope.toString(2)
    }

    /**
     * Full client backup (schema v18): exports VpnSettings.
     *
     * Security default: [includeSensitiveSecrets] is `false`, so unencrypted JSON NEVER writes
     * plaintext `raw_token` values or `hotspot_custom_password`. Use [encodeEncrypted] with a
     * user passphrase to back up tokens and hotspot passwords safely.
     */
    fun encode(
        profiles: List<TokenProfile>,
        settings: VpnSettings,
        includeSensitiveSecrets: Boolean = false,
    ): String {
        val root = JSONObject().apply {
            put("format", "fptn_client_full")
            put("schema_version", BACKUP_SCHEMA_VERSION)
            put("exported_at", System.currentTimeMillis())
            put("secrets_redacted", !includeSensitiveSecrets)
            put(
                "profiles",
                JSONArray().apply {
                    if (includeSensitiveSecrets) {
                        profiles.forEach { profile ->
                            put(
                                JSONObject().apply {
                                    put("name", profile.name)
                                    put("raw_token", profile.rawToken)
                                    put("enabled", profile.enabled)
                                },
                            )
                        }
                    }
                },
            )
            put(
                "settings",
                JSONObject().apply {
                    put("auto_select_best_server", settings.autoSelectBestServer)
                    put("server_sort_order", settings.serverSortOrder.name)
                    put("bypass_method", settings.bypassMethod.name)
                    put("sni_spoofing_mode", settings.sniSpoofingMode.name)
                    put("custom_sni", settings.customSni)
                    put("auto_rotate_sni_daily", settings.autoRotateSniDaily)
                    put("last_daily_sni_rotation_millis", settings.lastDailySniRotationMillis)
                    put("sliding_tunnel_mode", settings.slidingTunnelMode.name)
                    put("enable_obfuscation", settings.enableObfuscation)
                    put("smart_rf_routing", true)
                    put("bypass_region", BypassRegion.sanitize(settings.bypassRegion).name)
                    put("geoip_auto_update_enabled", settings.geoIpAutoUpdateEnabled)
                    put("geoip_update_interval_days", settings.geoIpUpdateIntervalDays)
                    put("custom_direct_domains", JSONArray(settings.customDirectDomains.toList()))
                    put("custom_vpn_domains", JSONArray(settings.customVpnDomains.toList()))
                    put("unlock_protected_ru_root", false)
                    put("force_telegram_via_vpn", true)
                    put("use_root_mode", settings.useRootMode)
                    put("allow_secondary_vpn_chaining", settings.allowSecondaryVpnChaining)
                    put("root_tun_interface_name", settings.rootTunInterfaceName)
                    put("root_adaptive_boost_enabled", settings.rootAdaptiveBoostEnabled)
                    put("root_dns_redirect_enabled", settings.rootDnsRedirectEnabled)
                    put("root_global_ttl_enabled", settings.rootGlobalTtlEnabled)
                    put("root_global_ttl_value", settings.rootGlobalTtlValue)
                    put("split_tunnel_mode", settings.splitTunnelMode.name)
                    put("selected_packages", JSONArray(settings.selectedPackages.toList()))
                    put("dns_mode", settings.dnsMode.name)
                    put("dns_primary", settings.dnsPrimary)
                    put("dns_secondary", settings.dnsSecondary)
                    put("custom_dns_url", settings.customDnsUrl)
                    put("enable_custom_dns_url", settings.dnsMode == DnsMode.SMART_DNS_DOH)
                    put("saved_dns_entries_json", DnsEndpointParser.encodeEntries(settings.savedDnsEntries))
                    put("network_presets_json", NetworkPresetCodec.encode(settings.networkPresets))
                    put("active_preset_id", settings.activePresetId ?: "")
                    put("auto_switch_presets", settings.autoSwitchPresetsByNetwork)
                    put("block_ads_dns", settings.dnsMode == DnsMode.ADBLOCK_DNS)
                    put("allow_ipv6", settings.allowIpv6)
                    put("tun_mtu", settings.tunMtu)
                    put("auto_ping_interval_sec", settings.autoPingIntervalSec)
                    put("show_traffic_in_notification", settings.showTrafficInNotification)
                    put("show_live_activity_pill", settings.showLiveActivityPill)
                    put("show_speed_in_live_activity_pill", settings.showSpeedInLiveActivityPill)
                    put("notification_display_mode", settings.notificationDisplayMode.name)
                    put("auto_start_on_boot", settings.autoStartOnBoot)
                    put("show_speed_graph", settings.showSpeedGraph)
                    put("enable_kill_switch", settings.enableKillSwitch)
                    put("keep_alive_on_task_removed", settings.keepAliveOnTaskRemoved)
                    put("enable_haptics", settings.enableHaptics)
                    put("enable_water_wave_effect", settings.enableWaterWaveEffect)
                    put("wave_speed", settings.waveSpeed.toDouble())
                    put("wave_strength", settings.waveStrength.toDouble())
                    put("wave_smoothness", settings.waveSmoothness.toDouble())
                    put("wave_elasticity", settings.waveElasticity.toDouble())
                    put("wave_tint_strength", settings.waveTintStrength.toDouble())
                    put("wave_dispersion", settings.waveDispersion.toDouble())
                    put("wave_ring_width", settings.waveRingWidth.toDouble())
                    put("enable_flag_backdrop", settings.enableFlagBackdrop)
                    put("enable_flag_matrix_transition", settings.enableFlagMatrixTransition)
                    put("flag_matrix_direction", settings.flagMatrixDirection.name)
                    put("flag_matrix_angle_degrees", settings.flagMatrixAngleDegrees.toDouble())
                    put("flag_matrix_random_angle", settings.flagMatrixRandomAngle)
                    put("flag_angle_snap_to_ticks", settings.flagAngleSnapToTicks)
                    put("flag_matrix_speed", settings.flagMatrixSpeed.toDouble())
                    put("flag_matrix_zoom", settings.flagMatrixZoom.toDouble())
                    put("flag_matrix_highlight_servers", settings.flagMatrixHighlightServers)
                    put("flag_backdrop_scale", settings.flagBackdropScale.toDouble())
                    put("flag_backdrop_dim", settings.flagBackdropDim.toDouble())
                    put("flag_show_coat_of_arms", settings.flagShowCoatOfArms)
                    put("flag_physics_intensity", settings.flagPhysicsIntensity.toDouble())
                    put("background_gradient_style", settings.backgroundGradientStyle.name)
                    put("enable_solar_atmosphere", settings.enableSolarAtmosphere)
                    put("solar_atmosphere_intensity", settings.solarAtmosphereIntensity.toDouble())
                    put("weather_effect_mode", settings.weatherEffectMode.name)
                    put("enable_weather_haptics", settings.enableWeatherHaptics)
                    put("weather_intensity", settings.weatherIntensity.toDouble())
                    put("weather_wind_strength", settings.weatherWindStrength.toDouble())
                    put("weather_fog_depth", settings.weatherFogDepth.toDouble())
                    put("dynamic_color", settings.dynamicColor)
                    put("material_palette", settings.materialPalette.name)
                    put("original_fptn_settings_only", settings.originalFptnSettingsOnly)
                    put("theme_mode", settings.themeMode.name)
                    put("app_language", settings.appLanguage.name)
                    put("reconnect_on_failure", settings.reconnectOnFailure)
                    put("reconnect_on_network_change", settings.reconnectOnNetworkChange)
                    put("captive_portal_bypass_prompt_enabled", settings.captivePortalBypassPromptEnabled)
                    put("auto_rotate_sni_on_fail", settings.autoRotateSniOnFail)
                    put("auto_failover_server", settings.autoFailoverServer)
                    put("max_reconnect_attempts", settings.maxReconnectAttempts)
                    put("reconnect_delay_sec", settings.reconnectDelaySec)
                    put("handshake_timeout_sec", settings.handshakeTimeoutSec)
                    put("ws_open_timeout_sec", settings.wsOpenTimeoutSec)
                    put("keepalive_interval_sec", settings.keepaliveIntervalSec)
                    put("network_switch_debounce_sec", settings.networkSwitchDebounceSec)
                    put("enable_stall_watchdog", settings.enableStallWatchdog)
                    put("watchdog_sensitivity", settings.watchdogSensitivity.name)
                    put("watchdog_probe_sec", settings.watchdogProbeSec)
                    put("watchdog_stall_sec", settings.watchdogStallSec)
                    put("watchdog_cooldown_sec", settings.watchdogCooldownSec)
                    put("home_quick_tiles", NetworkPresetCodec.encodeQuickTiles(settings.homeQuickTiles))
                    put("manual_overrides", JSONArray(settings.manualOverrides.map { it.name }))
                    put("server_routing_rules_json", ServerRoutingRuleCodec.encode(settings.serverRoutingRules))
                    put("server_routing_global_excluded_domains", JSONArray(settings.serverRoutingGlobalExcludedDomains.toList()))
                    put("enable_glass_design", settings.enableGlassDesign)
                    put("glass_material_style", settings.glassMaterialStyle.name)
                    put("glass_tilt_specular", settings.glassTiltSpecular)
                    put("glass_blur_strength", settings.glassBlurStrength.toDouble())
                    put("glass_tint_opacity", settings.glassTintOpacity.toDouble())
                    put("glass_border_highlight", settings.glassBorderHighlight.toDouble())
                    put("glass_refraction_shader", settings.glassRefractionShader)
                    put("glow_bar_mode", settings.glowBarMode.name)
                    put("glow_bar_intensity", settings.glowBarIntensity.toDouble())
                    put("glow_bar_react_to_vpn", settings.glowBarReactToVpn)
                    put("glow_bar_root_system_hook", settings.glowBarRootSystemHook)
                    put("hotspot_bypass_carrier_ttl", settings.hotspotBypassCarrierTtl)
                    put("hotspot_ttl_value", settings.hotspotTtlValue)
                    put("hotspot_kill_switch", settings.hotspotKillSwitch)
                    put("hotspot_auto_share_with_vpn", settings.hotspotAutoShareWithVpn)
                    put("hotspot_use_system_config", settings.hotspotUseSystemConfig)
                    put("hotspot_custom_ssid", settings.hotspotCustomSsid)
                    if (includeSensitiveSecrets) {
                        put("hotspot_custom_password", settings.hotspotCustomPassword)
                    }
                    put("hotspot_band", settings.hotspotBand.name)
                    put("hotspot_security", settings.hotspotSecurity.name)
                    put("hotspot_manual_interfaces", JSONArray(settings.hotspotManualInterfaces.toList()))
                    put("skip_all_hints", settings.skipAllHints)
                    put("dismissed_hint_ids", JSONArray(settings.dismissedHintIds.toList()))
                    put("has_seen_welcome_showcase", settings.hasSeenWelcomeShowcase)
                    put("easter_egg_best_score", settings.easterEggBestScore)
                    put("token_profile_order", JSONArray(settings.tokenProfileOrder))
                },
            )
        }
        return root.toString(2)
    }

    /**
     * Official-compatible export format: portable tokens + core FPTN parameters
     * (`sni_host`, `censorship_strategy`, `connection_strategy`, `bypass_methods`) that can be
     * transferred cleanly between official FptnClient installations and this client.
     */
    fun encodeOfficialCompatible(profiles: List<TokenProfile>, settings: VpnSettings): String {
        val root = JSONObject().apply {
            put("format", "fptn_official_compatible")
            put("version", 1)
            put("sni_host", settings.customSni)
            put("bypass_censorship_method", settings.bypassMethod.name)
            put("sni_spoofing_mode", settings.sniSpoofingMode.name)
            put("censorship_strategy", settings.effectiveCensorshipStrategyName())
            put("connection_strategy", settings.slidingTunnelMode.nativeStrategyName)
            put("reconnect_on_failure", settings.reconnectOnFailure)
            put("reconnect_on_network_change", settings.reconnectOnNetworkChange)
            put(
                "tokens",
                JSONArray().apply {
                    profiles.forEach { profile ->
                        put(
                            JSONObject().apply {
                                put("name", profile.name)
                                put("service_name", profile.serviceName)
                                put("token", profile.rawToken)
                            },
                        )
                    }
                },
            )
        }
        return root.toString(2)
    }

    /**
     * Universal auto-detecting decoder:
     * 0. Password-encrypted AES-256-GCM full backup (`fptn_client_encrypted`).
     * 1. Full client backup JSON (v1..v18).
     * 2. Official-compatible JSON (`tokens` array + `sni_host` / `censorship_strategy`).
     * 3. Plain text containing one or more `fptn:` / `fptnb:` tokens.
     */
    fun decode(
        rawText: String,
        baseSettings: VpnSettings = VpnSettings(),
        passphrase: String? = null,
    ): Result<BackupPayload> = runCatching {
        val trimmed = rawText.trim()
        require(trimmed.isNotEmpty()) { "Файл или текст резервной копии пуст." }

        // Case 3: Plain text containing raw fptn:/fptnb: token(s)
        if (!trimmed.startsWith("{")) {
            val tokens = extractRawTokensFromText(trimmed)
            require(tokens.isNotEmpty()) {
                "Не найден JSON бэкапа или токены fptn:/fptnb:."
            }
            val entries = tokens.mapIndexed { idx, tok ->
                BackupProfileEntry(
                    name = if (tokens.size == 1) "FPTN Импорт" else "FPTN Импорт #${idx + 1}",
                    rawToken = tok,
                    enabled = true,
                )
            }
            return@runCatching BackupPayload(
                profiles = entries,
                settings = baseSettings,
                detectedFormat = BackupFormat.RAW_TOKENS,
            )
        }

        val root = JSONObject(trimmed)

        // Case 0: Password-encrypted AES-256-GCM envelope
        if (root.optString("format") == ENCRYPTED_FORMAT) {
            val pass = passphrase?.trim().orEmpty()
            require(pass.isNotEmpty()) {
                "Эта резервная копия зашифрована — введите пароль для расшифровки."
            }
            val iterations = root.optInt("iterations", PBKDF2_ITERATIONS).coerceIn(10_000, 600_000)
            val salt = decodeBase64(root.getString("salt_b64"))
            val iv = decodeBase64(root.getString("iv_b64"))
            val ciphertext = decodeBase64(root.getString("ciphertext_b64"))
            require(salt.size >= 8 && iv.size == GCM_IV_BYTES && ciphertext.size > 16) {
                "Повреждённый формат зашифрованной резервной копии."
            }
            val keyBytes = deriveAesKey(pass, salt, iterations)
            val decryptedText = try {
                val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
                val keySpec = javax.crypto.spec.SecretKeySpec(keyBytes, "AES")
                cipher.init(
                    javax.crypto.Cipher.DECRYPT_MODE,
                    keySpec,
                    javax.crypto.spec.GCMParameterSpec(GCM_TAG_BITS, iv),
                )
                String(cipher.doFinal(ciphertext), Charsets.UTF_8)
            } catch (_: javax.crypto.AEADBadTagException) {
                throw IllegalArgumentException("Неверный пароль или повреждённая резервная копия.")
            } catch (_: java.security.GeneralSecurityException) {
                throw IllegalArgumentException("Не удалось расшифровать резервную копию — проверьте пароль.")
            } finally {
                keyBytes.fill(0)
            }
            val innerPayload = decode(decryptedText, baseSettings = baseSettings, passphrase = null).getOrThrow()
            return@runCatching innerPayload.copy(detectedFormat = BackupFormat.ENCRYPTED_FULL)
        }

        // Case 2: Official-compatible JSON format
        if (root.optString("format") == "fptn_official_compatible" ||
            (root.has("tokens") && !root.has("profiles"))
        ) {
            val tokensArr = root.optJSONArray("tokens") ?: JSONArray()
            val profiles = buildList {
                for (i in 0 until tokensArr.length()) {
                    val item = tokensArr.opt(i)
                    when (item) {
                        is JSONObject -> {
                            val tok = item.optString("token", item.optString("raw_token", "")).trim()
                            if (tok.isNotEmpty()) {
                                add(
                                    BackupProfileEntry(
                                        name = item.optString("name", item.optString("service_name", "FPTN Profile")),
                                        rawToken = tok,
                                        enabled = item.optBoolean("enabled", true),
                                    ),
                                )
                            }
                        }
                        is String -> {
                            val tok = item.trim()
                            if (tok.startsWith("fptn:", ignoreCase = true) || tok.startsWith("fptnb:", ignoreCase = true)) {
                                add(BackupProfileEntry(name = "FPTN #${i + 1}", rawToken = tok, enabled = true))
                            }
                        }
                    }
                }
            }
            val sniHost = root.optString("sni_host", VpnSettings.DEFAULT_SNI_DOMAIN)
                .ifBlank { VpnSettings.DEFAULT_SNI_DOMAIN }
            val strategy = root.optString("censorship_strategy", "SNI")
            val explicitBypass = root.optString("bypass_censorship_method", "")
            val bypass = when {
                explicitBypass.equals("TLS_OBFUSCATION", ignoreCase = true) ||
                    strategy.equals("OBFUSCATION", ignoreCase = true) ->
                    com.example.domain.model.BypassMethod.TLS_OBFUSCATION
                else -> com.example.domain.model.BypassMethod.SNI_REALITY
            }
            val explicitSpoof = root.optString("sni_spoofing_mode", "")
            val spoofing = SniSpoofingMode.entries.firstOrNull {
                it.name.equals(explicitSpoof, ignoreCase = true) ||
                    it.nativeStrategyName().equals(strategy, ignoreCase = true)
            } ?: SniSpoofingMode.SNI
            val connStrategy = root.optString("connection_strategy", "rolling-tunnel")
            val sliding = SettingsDataStore.parseSlidingTunnelCompat(connStrategy)

            val settings = baseSettings.copy(
                customSni = sniHost,
                bypassMethod = bypass,
                sniSpoofingMode = spoofing,
                slidingTunnelMode = sliding,
                reconnectOnFailure = root.optBoolean("reconnect_on_failure", baseSettings.reconnectOnFailure),
                reconnectOnNetworkChange = root.optBoolean("reconnect_on_network_change", baseSettings.reconnectOnNetworkChange),
            )
            return@runCatching BackupPayload(
                profiles = profiles,
                settings = settings,
                detectedFormat = BackupFormat.OFFICIAL_COMPATIBLE,
            )
        }

        // Case 1: Full client backup (v1..v6)
        val profilesArr = root.optJSONArray("profiles") ?: JSONArray()
        val profiles = buildList {
            for (i in 0 until profilesArr.length()) {
                val obj = profilesArr.optJSONObject(i) ?: continue
                val rawToken = obj.optString("raw_token", "").trim()
                if (rawToken.isEmpty()) continue
                add(
                    BackupProfileEntry(
                        name = obj.optString("name", "FPTN Profile"),
                        rawToken = rawToken,
                        enabled = obj.optBoolean("enabled", true),
                    ),
                )
            }
        }

        val s = root.optJSONObject("settings") ?: JSONObject()
        val packages = jsonArrayToStringSet(s.optJSONArray("selected_packages"))
        val customDirectDomains = jsonArrayToStringSet(s.optJSONArray("custom_direct_domains"))
        val customVpnDomains = jsonArrayToStringSet(s.optJSONArray("custom_vpn_domains"))

        val savedDns = DnsEndpointParser.decodeEntries(
            s.optString("saved_dns_entries_json", "").ifBlank { null },
        ) ?: VpnSettings.DEFAULT_DNS_ENTRIES

        val networkPresets = NetworkPresetCodec.decode(
            s.optString("network_presets_json", "").ifBlank { null },
        )?.takeIf { it.isNotEmpty() } ?: VpnSettings.DEFAULT_NETWORK_PRESETS

        val activePresetId = s.optString("active_preset_id", "").ifBlank { null }
        val homeQuickTiles = if (s.has("home_quick_tiles")) {
            NetworkPresetCodec.decodeQuickTiles(s.optString("home_quick_tiles"))
                ?: VpnSettings.DEFAULT_HOME_QUICK_TILES
        } else {
            VpnSettings.DEFAULT_HOME_QUICK_TILES
        }

        val legacyEnableCustomDns = s.optBoolean("enable_custom_dns_url", false)
        val legacyBlockAds = s.optBoolean("block_ads_dns", false)
        val dnsMode = DnsMode.entries.firstOrNull { it.name == s.optString("dns_mode") }
            ?: when {
                legacyEnableCustomDns -> DnsMode.SMART_DNS_DOH
                legacyBlockAds -> DnsMode.ADBLOCK_DNS
                else -> DnsMode.AUTO_VPN
            }

        val bypassRegion = BypassRegion.entries.firstOrNull { it.name == s.optString("bypass_region") }
            ?: BypassRegion.RUSSIA

        val settings = VpnSettings(
            autoSelectBestServer = s.optBoolean("auto_select_best_server", true),
            serverSortOrder = ServerSortOrder.entries.firstOrNull {
                it.name == s.optString("server_sort_order")
            } ?: ServerSortOrder.ORIGINAL,
            bypassMethod = SettingsDataStore.parseBypassMethodCompat(s.optString("bypass_method")),
            sniSpoofingMode = SniSpoofingMode.entries.firstOrNull {
                it.name == s.optString("sni_spoofing_mode")
            } ?: SniSpoofingMode.SNI,
            customSni = s.optString("custom_sni", VpnSettings.DEFAULT_SNI_DOMAIN),
            autoRotateSniDaily = s.optBoolean("auto_rotate_sni_daily", true),
            lastDailySniRotationMillis = s.optLong("last_daily_sni_rotation_millis", 0L).coerceAtLeast(0L),
            slidingTunnelMode = SettingsDataStore.parseSlidingTunnelCompat(s.optString("sliding_tunnel_mode")),
            enableObfuscation = s.optBoolean("enable_obfuscation", true),
            smartRfRouting = true,
            bypassRegion = BypassRegion.sanitize(bypassRegion),
            geoIpAutoUpdateEnabled = s.optBoolean("geoip_auto_update_enabled", true),
            geoIpUpdateIntervalDays = s.optInt("geoip_update_interval_days", 7).coerceIn(1, 90),
            customDirectDomains = customDirectDomains,
            customVpnDomains = customVpnDomains,
            unlockProtectedRuWithRoot = false,
            forceTelegramViaVpn = true,
            useRootMode = s.optBoolean("use_root_mode", false),
            allowSecondaryVpnChaining = s.optBoolean("allow_secondary_vpn_chaining", true),
            rootTunInterfaceName = com.example.domain.root.SafeRootRulePlanner.sanitizeTunName(
                s.optString("root_tun_interface_name", "fptn0"),
            ),
            rootAdaptiveBoostEnabled = s.optBoolean("root_adaptive_boost_enabled", false),
            rootDnsRedirectEnabled = s.optBoolean("root_dns_redirect_enabled", true),
            rootGlobalTtlEnabled = s.optBoolean("root_global_ttl_enabled", false),
            rootGlobalTtlValue = s.optInt("root_global_ttl_value", 64).coerceIn(32, 255),
            splitTunnelMode = SplitTunnelMode.entries.firstOrNull { it.name == s.optString("split_tunnel_mode") }
                ?: SplitTunnelMode.ALL_APPS,
            selectedPackages = packages,
            dnsMode = dnsMode,
            dnsPrimary = s.optString("dns_primary", "1.1.1.1"),
            dnsSecondary = s.optString("dns_secondary", "8.8.8.8"),
            customDnsUrl = s.optString("custom_dns_url", "").ifBlank { VpnSettings.DEFAULT_SMART_DNS_URL },
            enableCustomDnsUrl = dnsMode == DnsMode.SMART_DNS_DOH,
            savedDnsEntries = savedDns,
            networkPresets = networkPresets,
            activePresetId = activePresetId,
            autoSwitchPresetsByNetwork = s.optBoolean("auto_switch_presets", true),
            blockAdsDns = dnsMode == DnsMode.ADBLOCK_DNS,
            allowIpv6 = s.optBoolean("allow_ipv6", false),
            tunMtu = s.optInt("tun_mtu", 1400).coerceIn(1280, 1500),
            autoPingIntervalSec = s.optInt("auto_ping_interval_sec", 60),
            showTrafficInNotification = s.optBoolean("show_traffic_in_notification", true),
            showLiveActivityPill = s.optBoolean("show_live_activity_pill", false),
            showSpeedInLiveActivityPill = s.optBoolean("show_speed_in_live_activity_pill", false),
            notificationDisplayMode = NotificationDisplayMode.entries.firstOrNull {
                it.name == s.optString("notification_display_mode")
            } ?: NotificationDisplayMode.FULL_WITH_SPEED,
            autoStartOnBoot = s.optBoolean("auto_start_on_boot", false),
            showSpeedGraph = s.optBoolean("show_speed_graph", true),
            enableKillSwitch = s.optBoolean("enable_kill_switch", false),
            keepAliveOnTaskRemoved = s.optBoolean("keep_alive_on_task_removed", true),
            enableHaptics = s.optBoolean("enable_haptics", true),
            enableWaterWaveEffect = s.optBoolean("enable_water_wave_effect", true),
            waveSpeed = s.optDouble("wave_speed", 1.0).toFloat().coerceIn(0.35f, 1.8f),
            waveStrength = s.optDouble("wave_strength", 0.85).toFloat().coerceIn(0.25f, 1.8f),
            waveSmoothness = s.optDouble("wave_smoothness", 0.75).toFloat().coerceIn(0.25f, 1.6f),
            waveElasticity = s.optDouble("wave_elasticity", 0.65).toFloat().coerceIn(0.15f, 1.5f),
            waveTintStrength = s.optDouble("wave_tint_strength", 0.30).toFloat().coerceIn(0.05f, 1.0f),
            waveDispersion = s.optDouble("wave_dispersion", 0.85).toFloat().coerceIn(0.0f, 1.8f),
            waveRingWidth = s.optDouble("wave_ring_width", 1.0).toFloat().coerceIn(0.55f, 1.65f),
            enableFlagBackdrop = s.optBoolean("enable_flag_backdrop", true),
            enableFlagMatrixTransition = s.optBoolean("enable_flag_matrix_transition", true),
            flagMatrixDirection = FlagMatrixDirection.entries.firstOrNull {
                it.name == s.optString("flag_matrix_direction")
            } ?: FlagMatrixDirection.RIGHT_TO_LEFT,
            flagMatrixAngleDegrees = SettingsDataStore.normalizeAngle360(
                if (s.has("flag_matrix_angle_degrees")) {
                    s.optDouble("flag_matrix_angle_degrees", 270.0).toFloat()
                } else {
                    (FlagMatrixDirection.entries.firstOrNull {
                        it.name == s.optString("flag_matrix_direction")
                    } ?: FlagMatrixDirection.RIGHT_TO_LEFT).toClockDegrees()
                },
            ),
            flagMatrixRandomAngle = if (s.has("flag_matrix_random_angle")) {
                s.optBoolean("flag_matrix_random_angle", false)
            } else {
                s.optString("flag_matrix_direction") == FlagMatrixDirection.RANDOM_EACH_TIME.name
            },
            flagAngleSnapToTicks = s.optBoolean("flag_angle_snap_to_ticks", true),
            flagMatrixSpeed = s.optDouble("flag_matrix_speed", 0.38).toFloat().coerceIn(0.15f, 2.20f),
            flagMatrixZoom = s.optDouble("flag_matrix_zoom", 0.62).toFloat().coerceIn(0.40f, 1.45f),
            flagMatrixHighlightServers = s.optBoolean("flag_matrix_highlight_servers", true),
            flagBackdropScale = s.optDouble("flag_backdrop_scale", 0.68).toFloat().coerceIn(0.40f, 1.65f),
            flagBackdropDim = s.optDouble("flag_backdrop_dim", 0.42).toFloat().coerceIn(0.10f, 0.78f),
            flagShowCoatOfArms = s.optBoolean("flag_show_coat_of_arms", true),
            flagPhysicsIntensity = s.optDouble("flag_physics_intensity", 0.72).toFloat().coerceIn(0.0f, 1.6f),
            backgroundGradientStyle = BackgroundGradientStyle.entries.firstOrNull {
                it.name == s.optString("background_gradient_style")
            } ?: BackgroundGradientStyle.GLASS_AURORA,
            enableSolarAtmosphere = s.optBoolean("enable_solar_atmosphere", false),
            solarAtmosphereIntensity = s.optDouble("solar_atmosphere_intensity", 1.15).toFloat().coerceIn(0.25f, 2.0f),
            weatherEffectMode = WeatherEffectMode.entries.firstOrNull {
                it.name == s.optString("weather_effect_mode")
            } ?: WeatherEffectMode.OFF,
            enableWeatherHaptics = s.optBoolean("enable_weather_haptics", true),
            weatherIntensity = s.optDouble("weather_intensity", 0.75).toFloat().coerceIn(0.25f, 1.5f),
            weatherWindStrength = s.optDouble("weather_wind_strength", 0.55).toFloat().coerceIn(0.0f, 1.5f),
            weatherFogDepth = s.optDouble("weather_fog_depth", 0.80).toFloat().coerceIn(0.25f, 1.5f),
            dynamicColor = s.optBoolean("dynamic_color", true),
            materialPalette = MaterialPalettePreset.entries.firstOrNull {
                it.name == s.optString("material_palette")
            } ?: MaterialPalettePreset.DYNAMIC,
            originalFptnSettingsOnly = s.optBoolean("original_fptn_settings_only", false),
            themeMode = ThemeMode.entries.firstOrNull { it.name == s.optString("theme_mode") }
                ?: ThemeMode.SYSTEM,
            appLanguage = AppLanguage.entries.firstOrNull { it.name == s.optString("app_language") }
                ?: AppLanguage.SYSTEM,
            reconnectOnFailure = s.optBoolean("reconnect_on_failure", true),
            reconnectOnNetworkChange = s.optBoolean("reconnect_on_network_change", true),
            captivePortalBypassPromptEnabled = s.optBoolean("captive_portal_bypass_prompt_enabled", true),
            autoRotateSniOnFail = s.optBoolean("auto_rotate_sni_on_fail", false),
            autoFailoverServer = s.optBoolean("auto_failover_server", false),
            maxReconnectAttempts = s.optInt("max_reconnect_attempts", 15).coerceIn(3, 50),
            reconnectDelaySec = s.optInt("reconnect_delay_sec", 2).coerceIn(1, 10),
            handshakeTimeoutSec = s.optInt("handshake_timeout_sec", 8).coerceIn(4, 25),
            wsOpenTimeoutSec = s.optInt("ws_open_timeout_sec", 15).coerceIn(5, 35),
            keepaliveIntervalSec = s.optInt("keepalive_interval_sec", 0).coerceIn(0, 60),
            networkSwitchDebounceSec = s.optInt("network_switch_debounce_sec", 3).coerceIn(1, 10),
            enableStallWatchdog = s.optBoolean("enable_stall_watchdog", false),
            watchdogSensitivity = WatchdogSensitivity.entries.firstOrNull {
                it.name == s.optString("watchdog_sensitivity")
            } ?: WatchdogSensitivity.GENTLE,
            watchdogProbeSec = s.optInt("watchdog_probe_sec", 12).coerceIn(2, 25),
            watchdogStallSec = s.optInt("watchdog_stall_sec", 28).coerceIn(4, 55),
            watchdogCooldownSec = s.optInt("watchdog_cooldown_sec", 45).coerceIn(10, 90),
            homeQuickTiles = homeQuickTiles,
            manualOverrides = jsonArrayToStringSet(s.optJSONArray("manual_overrides"))
                .mapNotNull { raw -> ManualOverrideKey.entries.firstOrNull { it.name == raw } }
                .toSet(),
            serverRoutingRules = ServerRoutingRuleCodec.decode(
                s.optString("server_routing_rules_json", "").ifBlank { null },
            ),
            serverRoutingGlobalExcludedDomains = jsonArrayToStringSet(
                s.optJSONArray("server_routing_global_excluded_domains"),
            ),
            enableGlassDesign = s.optBoolean("enable_glass_design", false),
            glassMaterialStyle = GlassMaterialStyle.entries.firstOrNull {
                it.name == s.optString("glass_material_style")
            } ?: GlassMaterialStyle.CLEAR_LENS,
            glassTiltSpecular = s.optBoolean("glass_tilt_specular", false),
            glassBlurStrength = s.optDouble("glass_blur_strength", 0.50).toFloat().coerceIn(0.0f, 1.0f),
            glassTintOpacity = s.optDouble("glass_tint_opacity", 0.42).toFloat().coerceIn(0.10f, 0.90f),
            glassBorderHighlight = s.optDouble("glass_border_highlight", 0.34).toFloat().coerceIn(0.0f, 1.0f),
            glassRefractionShader = s.optBoolean("glass_refraction_shader", false),
            glowBarMode = GlowBarMode.fromStoredName(s.optString("glow_bar_mode").ifBlank { null }),
            glowBarIntensity = s.optDouble("glow_bar_intensity", 0.26).toFloat().coerceIn(0.10f, 1.30f),
            glowBarReactToVpn = s.optBoolean("glow_bar_react_to_vpn", true),
            glowBarRootSystemHook = s.optBoolean("glow_bar_root_system_hook", false),
            hotspotBypassCarrierTtl = s.optBoolean("hotspot_bypass_carrier_ttl", true),
            hotspotTtlValue = s.optInt("hotspot_ttl_value", 64).coerceIn(32, 255),
            hotspotKillSwitch = s.optBoolean("hotspot_kill_switch", false),
            hotspotAutoShareWithVpn = s.optBoolean("hotspot_auto_share_with_vpn", false),
            hotspotUseSystemConfig = s.optBoolean("hotspot_use_system_config", true),
            hotspotCustomSsid = s.optString("hotspot_custom_ssid", ""),
            hotspotCustomPassword = s.optString("hotspot_custom_password", "")
                .ifEmpty { baseSettings.hotspotCustomPassword },
            hotspotBand = HotspotBand.entries.firstOrNull { it.name == s.optString("hotspot_band") } ?: HotspotBand.AUTO,
            hotspotSecurity = HotspotSecurity.entries.firstOrNull { it.name == s.optString("hotspot_security") } ?: HotspotSecurity.WPA2,
            hotspotManualInterfaces = jsonArrayToStringSet(s.optJSONArray("hotspot_manual_interfaces")),
            skipAllHints = s.optBoolean("skip_all_hints", false),
            dismissedHintIds = jsonArrayToStringSet(s.optJSONArray("dismissed_hint_ids")),
            hasSeenWelcomeShowcase = s.optBoolean("has_seen_welcome_showcase", false),
            easterEggBestScore = s.optInt("easter_egg_best_score", 0).coerceAtLeast(0),
            tokenProfileOrder = jsonArrayToLongList(s.optJSONArray("token_profile_order")),
        )

        BackupPayload(
            profiles = profiles,
            settings = settings,
            detectedFormat = BackupFormat.FULL_CLIENT,
        )
    }

    private fun jsonArrayToStringSet(arr: JSONArray?): Set<String> = buildSet {
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optString(i, "").trim()
                if (item.isNotEmpty()) add(item)
            }
        }
    }

    private fun jsonArrayToLongList(arr: JSONArray?): List<Long> = buildList {
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val v = arr.optLong(i, Long.MIN_VALUE)
                if (v != Long.MIN_VALUE && v !in this) add(v)
            }
        }
    }

    private fun extractRawTokensFromText(text: String): List<String> {
        val regex = Regex("""fptnb?:(?://)?[A-Za-z0-9+/=_\-]+""", RegexOption.IGNORE_CASE)
        return regex.findAll(text).map { it.value.trim() }.distinct().toList()
    }

    private fun deriveAesKey(passphrase: String, salt: ByteArray, iterations: Int): ByteArray {
        val chars = passphrase.toCharArray()
        return try {
            val spec = javax.crypto.spec.PBEKeySpec(chars, salt, iterations, AES_KEY_BITS)
            try {
                javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec)
                    .encoded
            } finally {
                spec.clearPassword()
            }
        } finally {
            chars.fill('\u0000')
        }
    }

    private const val B64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    private fun encodeBase64(data: ByteArray): String {
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(B64_ALPHABET[(triple ushr 18) and 0x3F])
            sb.append(B64_ALPHABET[(triple ushr 12) and 0x3F])
            sb.append(if (hasB1) B64_ALPHABET[(triple ushr 6) and 0x3F] else '=')
            sb.append(if (hasB2) B64_ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    private fun decodeBase64(encoded: String): ByteArray {
        val clean = encoded.filterNot { it.isWhitespace() }
        require(clean.isNotEmpty() && clean.length % 4 == 0) { "Некорректная Base64 строка." }
        val out = java.io.ByteArrayOutputStream((clean.length / 4) * 3)
        var i = 0
        while (i < clean.length) {
            val c0 = b64Val(clean[i])
            val c1 = b64Val(clean[i + 1])
            val c2 = if (clean[i + 2] == '=') -1 else b64Val(clean[i + 2])
            val c3 = if (clean[i + 3] == '=') -1 else b64Val(clean[i + 3])
            require(c0 >= 0 && c1 >= 0 && (c2 >= 0 || clean[i + 2] == '=') && (c3 >= 0 || clean[i + 3] == '=')) {
                "Некорректный символ Base64."
            }
            out.write((c0 shl 2) or (c1 ushr 4))
            if (c2 >= 0) {
                out.write(((c1 and 0x0F) shl 4) or (c2 ushr 2))
                if (c3 >= 0) {
                    out.write(((c2 and 0x03) shl 6) or c3)
                }
            }
            i += 4
        }
        return out.toByteArray()
    }

    private fun b64Val(ch: Char): Int = when (ch) {
        in 'A'..'Z' -> ch - 'A'
        in 'a'..'z' -> ch - 'a' + 26
        in '0'..'9' -> ch - '0' + 52
        '+' -> 62
        '/' -> 63
        else -> -1
    }
}

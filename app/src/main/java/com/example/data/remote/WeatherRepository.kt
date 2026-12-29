package com.example.data.remote

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import com.example.core.logging.AppLogStore
import com.example.domain.model.LiveWeatherState
import com.example.domain.model.WeatherEffectMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Multi-provider foreground local weather fetcher backed strictly by device geolocation:
 * - Location source: Android on-device location ONLY (FUSED / NETWORK / GPS / PASSIVE + single
 *   low-power active fix on API 30+ when cache is stale). Never falls back to IP geolocation so
 *   active VPN exit servers (e.g. New York) never hijack local weather.
 * - Weather provider cascade: Open-Meteo -> MET Norway (Locationforecast 2.0) -> wttr.in (format=j1).
 * - Caches live weather for 60 minutes to conserve battery & bandwidth.
 */
class WeatherRepository(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    @Volatile
    private var cachedWeather: LiveWeatherState? = null

    private data class ResolvedCoordinates(
        val lat: Double,
        val lon: Double,
        val cityLabel: String?,
    )

    fun hasCoarseLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

    suspend fun fetchLiveWeather(forceRefresh: Boolean = false): Result<LiveWeatherState> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val cached = cachedWeather
            if (!forceRefresh && cached != null && (now - cached.updatedAtMillis) < CACHE_TTL_MS) {
                return@withContext Result.success(cached)
            }
            // Never wake radios or fetch weather while app is in background unless user explicitly forced refresh
            if (!forceRefresh && !com.example.core.lifecycle.AppForegroundTracker.isForeground) {
                return@withContext if (cached != null) {
                    Result.success(cached)
                } else {
                    Result.failure(IllegalStateException("Ожидание активного экрана для обновления погоды"))
                }
            }

            try {
                // 1. Resolve real device coordinates strictly via OS LocationManager (never via VPN IP!)
                val coordsResult = resolveDeviceCoordinates()
                val coords = coordsResult.getOrElse { err ->
                    return@withContext Result.failure(err)
                }

                // 2. Cascade through 3 independent keyless weather providers using real GPS coordinates
                val errors = mutableListOf<String>()
                val state = fetchFromOpenMeteo(coords, now, errors)
                    ?: fetchFromMetNorway(coords, now, errors)
                    ?: fetchFromWttrIn(coords, now, errors)

                if (state != null) {
                    cachedWeather = state
                    AppLogStore.info(
                        "Weather",
                        "Погода по гео (${state.sourceName}, ${state.locationLabel}): ${state.condition.shortTitle}, ${state.temperatureC?.let { "%.1f°C".format(it) } ?: "-"}",
                    )
                    Result.success(state)
                } else {
                    val summary = errors.take(2).joinToString("; ").ifBlank { "все источники недоступны" }
                    AppLogStore.warn("Weather", "Сбой всех погодных источников: $summary")
                    if (cached != null && !forceRefresh) {
                        Result.success(cached)
                    } else {
                        Result.failure(IllegalStateException("Источники погоды временно недоступны ($summary)"))
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                Result.failure(ex)
            }
        }

    private suspend fun resolveDeviceCoordinates(): Result<ResolvedCoordinates> {
        if (!hasCoarseLocationPermission()) {
            return Result.failure(
                IllegalStateException("Нужен доступ к геолокации устройства (погода не определяется по IP VPN)."),
            )
        }
        val location = getBestDeviceLocation()
            ?: return Result.failure(
                IllegalStateException("Координаты устройства пока недоступны. Включите геолокацию на телефоне и повторите."),
            )
        val city = resolveCityName(location.latitude, location.longitude)
        return Result.success(
            ResolvedCoordinates(
                lat = location.latitude,
                lon = location.longitude,
                cityLabel = city,
            ),
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun getBestDeviceLocation(): Location? {
        if (!hasCoarseLocationPermission()) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }
        val cachedBest = providers.mapNotNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }

        val maxFreshAgeMs = 6L * 60L * 60L * 1000L // 6 hours
        if (cachedBest != null && (System.currentTimeMillis() - cachedBest.time) <= maxFreshAgeMs) {
            return cachedBest
        }

        // Request a single low-power coarse network/fused fix on API 30+ if cache is missing or stale.
        // NEVER wake satellite GPS_PROVIDER for city weather (saves substantial radio/battery power).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val activeProviders = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(LocationManager.FUSED_PROVIDER)
                }
                add(LocationManager.NETWORK_PROVIDER)
            }
            for (provider in activeProviders) {
                val enabled = runCatching { lm.isProviderEnabled(provider) }.getOrDefault(false)
                if (!enabled) continue
                val fresh = withTimeoutOrNull(2_500L) {
                    suspendCancellableCoroutine<Location?> { cont ->
                        val signal = CancellationSignal()
                        cont.invokeOnCancellation { signal.cancel() }
                        runCatching {
                            lm.getCurrentLocation(
                                provider,
                                signal,
                                context.mainExecutor,
                            ) { loc ->
                                if (cont.isActive) cont.resume(loc)
                            }
                        }.onFailure {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                }
                if (fresh != null) return fresh
            }
        }
        return cachedBest
    }

    private suspend fun resolveCityName(lat: Double, lon: Double): String? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.getDefault())
        return runCatching {
            val address: Address? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                withTimeoutOrNull(2_500L) {
                    suspendCancellableCoroutine { cont ->
                        runCatching {
                            geocoder.getFromLocation(lat, lon, 1) { list ->
                                if (cont.isActive) cont.resume(list.firstOrNull())
                            }
                        }.onFailure {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(lat, lon, 1)?.firstOrNull()
            }
            address?.locality
                ?.takeIf { it.isNotBlank() }
                ?: address?.subAdminArea?.takeIf { it.isNotBlank() }
                ?: address?.adminArea?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun fetchFromOpenMeteo(
        coords: ResolvedCoordinates,
        now: Long,
        errors: MutableList<String>,
    ): LiveWeatherState? {
        return runCatching {
            val lat = String.format(Locale.US, "%.3f", coords.lat)
            val lon = String.format(Locale.US, "%.3f", coords.lon)
            val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,weather_code,wind_speed_10m,cloud_cover,is_day&timezone=auto"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Open-Meteo HTTP ${resp.code}")
                val root = JSONObject(resp.body?.string().orEmpty())
                val current = root.optJSONObject("current") ?: error("Open-Meteo invalid payload")
                val wmoCode = current.optInt("weather_code", 0)
                val tempC = if (current.has("temperature_2m")) current.optDouble("temperature_2m") else null
                val windKmh = if (current.has("wind_speed_10m")) current.optDouble("wind_speed_10m") else null
                val cloudCover = if (current.has("cloud_cover")) current.optDouble("cloud_cover") else null
                val isDay = current.optInt("is_day", 1) == 1
                val tzCity = root.optString("timezone", "").substringAfterLast('/').replace('_', ' ')

                var condition = mapWmoCodeToEffect(wmoCode)
                if (condition == WeatherEffectMode.CLOUDY && cloudCover != null && cloudCover in 60.0..86.0) {
                    condition = WeatherEffectMode.MOSTLY_CLOUDY
                }
                if ((condition == WeatherEffectMode.CLEAR || condition == WeatherEffectMode.MOSTLY_CLEAR || condition == WeatherEffectMode.PARTLY_CLOUDY) &&
                    windKmh != null && windKmh >= 36.0
                ) {
                    condition = WeatherEffectMode.WINDY
                }

                LiveWeatherState(
                    condition = condition,
                    temperatureC = tempC,
                    windSpeedKmh = windKmh,
                    isDay = isDay,
                    locationLabel = coords.cityLabel ?: tzCity.ifBlank { "$lat, $lon" },
                    sourceName = "Open-Meteo",
                    updatedAtMillis = now,
                )
            }
        }.onFailure { errors.add("Open-Meteo: ${it.message ?: "err"}") }.getOrNull()
    }

    private fun fetchFromMetNorway(
        coords: ResolvedCoordinates,
        now: Long,
        errors: MutableList<String>,
    ): LiveWeatherState? {
        return runCatching {
            val lat = String.format(Locale.US, "%.4f", coords.lat)
            val lon = String.format(Locale.US, "%.4f", coords.lon)
            val url = "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=$lat&lon=$lon"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("MET Norway HTTP ${resp.code}")
                val root = JSONObject(resp.body?.string().orEmpty())
                val series = root.optJSONObject("properties")?.optJSONArray("timeseries")
                    ?: error("MET Norway invalid payload")
                if (series.length() == 0) error("MET Norway empty timeseries")
                val entry = series.getJSONObject(0)
                val data = entry.optJSONObject("data") ?: error("MET Norway missing data")
                val details = data.optJSONObject("instant")?.optJSONObject("details")
                val tempC = details?.takeIf { it.has("air_temperature") }?.optDouble("air_temperature")
                val windMs = details?.takeIf { it.has("wind_speed") }?.optDouble("wind_speed")
                val windKmh = windMs?.times(3.6)
                val symbol = data.optJSONObject("next_1_hours")?.optJSONObject("summary")?.optString("symbol_code", "")
                    ?.ifBlank { null }
                    ?: data.optJSONObject("next_6_hours")?.optJSONObject("summary")?.optString("symbol_code", "")
                    ?: "fair_day"
                val isDay = !symbol.contains("night", ignoreCase = true)

                var condition = mapMetSymbolToEffect(symbol)
                if ((condition == WeatherEffectMode.CLEAR || condition == WeatherEffectMode.MOSTLY_CLEAR || condition == WeatherEffectMode.PARTLY_CLOUDY) &&
                    windKmh != null && windKmh >= 36.0
                ) {
                    condition = WeatherEffectMode.WINDY
                }

                LiveWeatherState(
                    condition = condition,
                    temperatureC = tempC,
                    windSpeedKmh = windKmh,
                    isDay = isDay,
                    locationLabel = coords.cityLabel ?: "$lat, $lon",
                    sourceName = "MET Norway",
                    updatedAtMillis = now,
                )
            }
        }.onFailure { errors.add("MET Norway: ${it.message ?: "err"}") }.getOrNull()
    }

    private fun fetchFromWttrIn(
        coords: ResolvedCoordinates,
        now: Long,
        errors: MutableList<String>,
    ): LiveWeatherState? {
        return runCatching {
            val lat = String.format(Locale.US, "%.3f", coords.lat)
            val lon = String.format(Locale.US, "%.3f", coords.lon)
            val url = "https://wttr.in/$lat,$lon?format=j1"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("wttr.in HTTP ${resp.code}")
                val root = JSONObject(resp.body?.string().orEmpty())
                val currentArr = root.optJSONArray("current_condition")
                    ?: error("wttr.in missing current_condition")
                if (currentArr.length() == 0) error("wttr.in empty current_condition")
                val cur = currentArr.getJSONObject(0)
                val tempC = cur.optString("temp_C", "").toDoubleOrNull()
                val windKmh = cur.optString("windspeedKmph", "").toDoubleOrNull()
                val wwoCode = cur.optString("weatherCode", "113").toIntOrNull() ?: 113
                val nearestArea = root.optJSONArray("nearest_area")?.optJSONObject(0)
                val areaCity = nearestArea?.optJSONArray("areaName")?.optJSONObject(0)?.optString("value", "")

                var condition = mapWwoCodeToEffect(wwoCode)
                if ((condition == WeatherEffectMode.CLEAR || condition == WeatherEffectMode.MOSTLY_CLEAR || condition == WeatherEffectMode.PARTLY_CLOUDY) &&
                    windKmh != null && windKmh >= 36.0
                ) {
                    condition = WeatherEffectMode.WINDY
                }

                val localHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                LiveWeatherState(
                    condition = condition,
                    temperatureC = tempC,
                    windSpeedKmh = windKmh,
                    isDay = localHour in 6..19,
                    locationLabel = coords.cityLabel ?: areaCity?.ifBlank { null } ?: "$lat, $lon",
                    sourceName = "wttr.in",
                    updatedAtMillis = now,
                )
            }
        }.onFailure { errors.add("wttr.in: ${it.message ?: "err"}") }.getOrNull()
    }

    companion object {
        const val CACHE_TTL_MS: Long = 60L * 60L * 1000L // 60 minutes to prevent battery drain & UI jitter
        private const val USER_AGENT = "FptnVpn/0.1 (https://fptn.org; Android)"

        /**
         * Maps standard WMO weather interpretation codes (0..99) from Open-Meteo to Google Weather
         * condition modes.
         */
        fun mapWmoCodeToEffect(wmoCode: Int): WeatherEffectMode = when (wmoCode) {
            0 -> WeatherEffectMode.CLEAR
            1 -> WeatherEffectMode.MOSTLY_CLEAR
            2 -> WeatherEffectMode.PARTLY_CLOUDY
            3 -> WeatherEffectMode.CLOUDY
            45, 48 -> WeatherEffectMode.FOG
            51, 53, 55, 56, 57 -> WeatherEffectMode.DRIZZLE
            61, 63, 80 -> WeatherEffectMode.RAIN
            66, 67 -> WeatherEffectMode.FREEZING_RAIN
            65, 81, 82 -> WeatherEffectMode.HEAVY_RAIN
            71, 73, 85 -> WeatherEffectMode.SNOW
            75, 77, 86 -> WeatherEffectMode.BLIZZARD
            95 -> WeatherEffectMode.STORM
            96, 99 -> WeatherEffectMode.HAIL
            else -> WeatherEffectMode.PARTLY_CLOUDY
        }

        /**
         * Maps MET Norway Locationforecast 2.0 `symbol_code` strings to Google Weather modes.
         */
        fun mapMetSymbolToEffect(symbolCode: String): WeatherEffectMode {
            val s = symbolCode.lowercase(Locale.US)
            return when {
                s.contains("thunder") && (s.contains("sleet") || s.contains("hail")) -> WeatherEffectMode.STORM_HAIL
                s.contains("thunder") -> WeatherEffectMode.STORM
                s.contains("heavysnow") -> WeatherEffectMode.BLIZZARD
                s.contains("snow") -> WeatherEffectMode.SNOW
                s.contains("sleet") -> WeatherEffectMode.FREEZING_RAIN
                s.contains("heavyrain") -> WeatherEffectMode.HEAVY_RAIN
                s.contains("lightrain") -> WeatherEffectMode.DRIZZLE
                s.contains("rain") -> WeatherEffectMode.RAIN
                s.contains("fog") -> WeatherEffectMode.FOG
                s.startsWith("cloudy") -> WeatherEffectMode.CLOUDY
                s.startsWith("partlycloudy") -> WeatherEffectMode.PARTLY_CLOUDY
                s.startsWith("fair") -> WeatherEffectMode.MOSTLY_CLEAR
                s.startsWith("clearsky") -> WeatherEffectMode.CLEAR
                else -> WeatherEffectMode.PARTLY_CLOUDY
            }
        }

        /**
         * Maps World Weather Online (WWO) numeric codes returned by wttr.in (`format=j1`).
         */
        fun mapWwoCodeToEffect(wwoCode: Int): WeatherEffectMode = when (wwoCode) {
            113 -> WeatherEffectMode.CLEAR
            116 -> WeatherEffectMode.PARTLY_CLOUDY
            119 -> WeatherEffectMode.MOSTLY_CLOUDY
            122 -> WeatherEffectMode.CLOUDY
            143, 248, 260 -> WeatherEffectMode.FOG
            176, 263, 266, 293 -> WeatherEffectMode.DRIZZLE
            182, 185, 281, 284, 311, 314, 317, 320, 362, 365 -> WeatherEffectMode.FREEZING_RAIN
            296, 299, 302, 353 -> WeatherEffectMode.RAIN
            305, 308, 356, 359 -> WeatherEffectMode.HEAVY_RAIN
            350, 374, 377 -> WeatherEffectMode.HAIL
            179, 227, 323, 326, 329, 332, 368 -> WeatherEffectMode.SNOW
            230, 335, 338, 371 -> WeatherEffectMode.BLIZZARD
            200, 386, 389 -> WeatherEffectMode.STORM
            392, 395 -> WeatherEffectMode.STORM_HAIL
            else -> WeatherEffectMode.PARTLY_CLOUDY
        }
    }
}

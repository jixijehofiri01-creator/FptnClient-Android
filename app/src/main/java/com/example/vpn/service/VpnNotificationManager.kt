package com.example.vpn.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.media.AudioManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.core.logging.AppLogStore
import com.example.domain.model.AppLanguage
import com.example.domain.model.FptnServer
import com.example.domain.model.NotificationDisplayMode
import com.example.domain.model.VpnErrorInfo
import java.util.Locale

/**
 * Adaptive VPN notification manager supporting 3 user-configurable profiles:
 * - [NotificationDisplayMode.FULL_WITH_SPEED] (default): full status, live speed, dual-line
 *   Download + Upload Bezier graph when enabled, and all notifications until the user changes it.
 * - [NotificationDisplayMode.MINIMAL_STEALTH]: low-profile silent foreground entry (`IMPORTANCE_MIN`)
 *   ideal for hidden Root Stealth mode with zero speed/graph churn.
 * - [NotificationDisplayMode.SILENT_ERRORS_ONLY]: silent minimal ongoing entry + dedicated
 *   low-importance silent-error channel in the notification shade (zero sound, zero vibration,
 *   zero heads-up popup banners).
 */
internal class VpnNotificationManager(
    private val context: Context,
    private val statusChannelId: String,
    private val alertChannelId: String,
    private val alertNotificationId: Int,
) {
    private val liveUpdatesChannelId = "${statusChannelId}_live_v1"
    private val stealthStatusChannelId = "${statusChannelId}_stealth_min"
    private val silentErrorChannelId = "${alertChannelId}_silent_shade"

    @Volatile
    private var appLanguage: AppLanguage = AppLanguage.SYSTEM

    private val audioManager: AudioManager? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        context.getSystemService(AudioManager::class.java)
    }
    private val systemNotificationManager: NotificationManager? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        context.getSystemService(NotificationManager::class.java)
    }

    @Volatile
    private var cachedResKey: String = ""
    @Volatile
    private var cachedRes: Resources? = null

    @Volatile
    private var cachedOpenAppIntent: PendingIntent? = null
    @Volatile
    private var cachedDisconnectIntent: PendingIntent? = null
    @Volatile
    private var cachedReconnectServerId: Long = Long.MIN_VALUE
    @Volatile
    private var cachedReconnectIntent: PendingIntent? = null

    @Volatile
    private var lastPromotionCheckMs: Long = 0L
    @Volatile
    private var cachedPromotionAvailable: Boolean = true

    private val graphLock = Any()
    private val cachedGraphBitmaps = arrayOfNulls<Bitmap>(2)
    private val cachedGraphCanvases = arrayOfNulls<Canvas>(2)
    private var graphBufferSlot = 0
    private var cachedDownloadShader: LinearGradient? = null
    private var cachedUploadShader: LinearGradient? = null
    private val captivePortalNotificationId = alertNotificationId + 1
    private val sparkGridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(26, 255, 255, 255)
        strokeWidth = 1.2f
    }
    private val sparkFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val sparkStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val sparkLinePath = Path()
    private val sparkFillPath = Path()

    fun setAppLanguage(language: AppLanguage) {
        if (appLanguage != language) {
            appLanguage = language
            cachedResKey = ""
            cachedRes = null
        }
    }

    fun localizedResources(): Resources {
        val baseConfig = context.resources.configuration
        val targetLocale = when (appLanguage) {
            AppLanguage.RU -> Locale.forLanguageTag("ru")
            AppLanguage.EN -> Locale.ENGLISH
            AppLanguage.SYSTEM -> {
                if (!baseConfig.locales.isEmpty) {
                    baseConfig.locales[0]
                } else {
                    Locale.getDefault()
                }
            }
        }
        val key = "${appLanguage.name}:${targetLocale.toLanguageTag()}"
        val existing = cachedRes
        if (existing != null && cachedResKey == key) {
            return existing
        }
        val config = Configuration(baseConfig).apply { setLocale(targetLocale) }
        return context.createConfigurationContext(config).resources.also {
            cachedResKey = key
            cachedRes = it
        }
    }

    fun getString(resId: Int, vararg formatArgs: Any): String {
        val res = localizedResources()
        return if (formatArgs.isEmpty()) res.getString(resId) else res.getString(resId, *formatArgs)
    }

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val res = localizedResources()
            val statusChannel = NotificationChannel(
                statusChannelId,
                res.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = res.getString(R.string.notification_channel_desc)
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            val stealthChannel = NotificationChannel(
                stealthStatusChannelId,
                "${res.getString(R.string.notification_channel_name)} (Minimal)",
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                description = res.getString(R.string.notification_channel_desc)
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            // Quiet alert channel: zero vibration, zero sound in background
            val alertChannel = NotificationChannel(
                alertChannelId,
                res.getString(R.string.notification_alert_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = res.getString(R.string.notification_alert_channel_desc)
                enableVibration(false)
                setSound(null, null)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            // Silent shade-only error channel: IMPORTANCE_LOW guarantees NO heads-up, NO sound, NO vibration!
            val silentErrorChannel = NotificationChannel(
                silentErrorChannelId,
                "${res.getString(R.string.notification_alert_channel_name)} (Silent)",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = res.getString(R.string.notification_alert_channel_desc)
                enableVibration(false)
                setSound(null, null)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            // Dedicated Android 16+ Live Updates channel: IMPORTANCE_DEFAULT is required for
            // promoted ongoing status-bar pills (Live Activities), while sound & vibration stay OFF.
            val liveUpdatesChannel = NotificationChannel(
                liveUpdatesChannelId,
                "${res.getString(R.string.notification_channel_name)} (Live)",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = res.getString(R.string.notification_channel_desc)
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(statusChannel)
            nm.createNotificationChannel(liveUpdatesChannel)
            nm.createNotificationChannel(stealthChannel)
            nm.createNotificationChannel(alertChannel)
            nm.createNotificationChannel(silentErrorChannel)
        }
    }

    fun buildStatusNotification(
        title: String,
        subtitle: String?,
        showReconnectAction: Boolean = true,
        reconnectServerId: Long? = null,
        shortCriticalText: String? = null,
        speedHistory: List<Float>? = null,
        uploadSpeedHistory: List<Float>? = null,
        showSpeedGraph: Boolean = false,
        allowLiveActivityPill: Boolean = false,
        displayMode: NotificationDisplayMode = NotificationDisplayMode.FULL_WITH_SPEED,
    ): Notification {
        val res = localizedResources()
        val openAppIntent = getCachedOpenAppIntent()
        val disconnectIntent = getCachedDisconnectIntent()

        if (displayMode != NotificationDisplayMode.FULL_WITH_SPEED) {
            val stealthBuilder = NotificationCompat.Builder(context, stealthStatusChannelId)
                .setSmallIcon(R.drawable.ic_qs_fptn)
                .setContentTitle(title)
                .setContentText(subtitle?.takeIf { it.isNotBlank() } ?: res.getString(R.string.vpn_notif_tunnel_active))
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setOngoing(true)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setContentIntent(openAppIntent)
            if (showReconnectAction) {
                stealthBuilder.addAction(
                    0,
                    res.getString(R.string.vpn_notif_action_reconnect),
                    getCachedReconnectIntent(reconnectServerId),
                )
            }
            stealthBuilder.addAction(
                0,
                res.getString(R.string.vpn_notif_action_disconnect),
                disconnectIntent,
            )
            return stealthBuilder.build()
        }

        val bodyText = subtitle ?: res.getString(R.string.vpn_notif_tunnel_active)

        // Android 16+ (API 36) Live Updates native builder path:
        // Automatically yields to phone / Telegram / WhatsApp calls (`isActiveCallInProgress()`)
        // and respects the user's Live Activity toggle (`allowLiveActivityPill`).
        val useAndroid16LiveUpdate = Build.VERSION.SDK_INT >= 36 &&
            allowLiveActivityPill &&
            !shortCriticalText.isNullOrBlank() &&
            !isActiveCallInProgress()

        val livePromotionAvailable = if (useAndroid16LiveUpdate) isLiveUpdatesPromotionAvailable() else false

        // Never allocate & render a 305 KB ARGB_8888 sparkline bitmap when Android 16 promoted
        // Live Updates will discard BigPictureStyle anyway!
        val graphBitmap = if (showSpeedGraph &&
            !speedHistory.isNullOrEmpty() &&
            !(useAndroid16LiveUpdate && livePromotionAvailable)
        ) {
            renderSpeedSparklineBitmap(speedHistory, uploadSpeedHistory)
        } else {
            null
        }

        if (useAndroid16LiveUpdate) {
            val liveNotif = runCatching {
                buildAndroid16LiveUpdateNotification(
                    title = title,
                    bodyText = bodyText,
                    shortCriticalText = shortCriticalText!!,
                    openAppIntent = openAppIntent,
                    disconnectIntent = disconnectIntent,
                    showReconnectAction = showReconnectAction,
                    reconnectServerId = reconnectServerId,
                    graphBitmap = graphBitmap,
                    livePromotionAvailable = livePromotionAvailable,
                    res = res,
                )
            }.getOrNull()
            if (liveNotif != null) return liveNotif
        }

        val builder = NotificationCompat.Builder(context, statusChannelId)
            .setSmallIcon(R.drawable.ic_qs_fptn)
            .setContentTitle(title)
            .setContentText(bodyText)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(openAppIntent)

        if (graphBitmap != null) {
            builder.setStyle(
                NotificationCompat.BigPictureStyle()
                    .bigPicture(graphBitmap)
                    .setSummaryText(bodyText),
            )
        }

        if (showReconnectAction) {
            builder.addAction(
                0,
                res.getString(R.string.vpn_notif_action_reconnect),
                getCachedReconnectIntent(reconnectServerId),
            )
        }
        builder.addAction(
            0,
            res.getString(R.string.vpn_notif_action_disconnect),
            disconnectIntent,
        )
        return builder.build()
    }

    private fun buildAndroid16LiveUpdateNotification(
        title: String,
        bodyText: String,
        shortCriticalText: String,
        openAppIntent: PendingIntent,
        disconnectIntent: PendingIntent,
        showReconnectAction: Boolean,
        reconnectServerId: Long?,
        graphBitmap: Bitmap?,
        livePromotionAvailable: Boolean,
        res: Resources,
    ): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, liveUpdatesChannelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        builder
            .setSmallIcon(R.drawable.ic_qs_fptn)
            .setContentTitle(title)
            .setContentText(bodyText)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(openAppIntent)

        runCatching {
            setShortCriticalTextMethod?.invoke(builder, shortCriticalText.take(7))
        }
        runCatching {
            setRequestPromotedOngoingMethod?.invoke(builder, true)
        }

        // On Android 16+, BigPictureStyle can prevent Live Update status-bar chip promotion;
        // use clean BigTextStyle when promoted Live Updates are active so the live speed pill stays promoted!
        if (graphBitmap != null && !livePromotionAvailable) {
            builder.setStyle(
                Notification.BigPictureStyle()
                    .bigPicture(graphBitmap)
                    .setSummaryText(bodyText),
            )
        } else {
            builder.setStyle(
                Notification.BigTextStyle()
                    .bigText(bodyText),
            )
        }

        if (showReconnectAction) {
            @Suppress("DEPRECATION")
            builder.addAction(
                0,
                res.getString(R.string.vpn_notif_action_reconnect),
                getCachedReconnectIntent(reconnectServerId),
            )
        }
        @Suppress("DEPRECATION")
        builder.addAction(
            0,
            res.getString(R.string.vpn_notif_action_disconnect),
            disconnectIntent,
        )
        return builder.build()
    }

    /**
     * Zero-permission check for active cellular or VoIP calls (Telegram, WhatsApp, Discord, Phone).
     * While a call is active, Android 16 Live Activity promotion is suppressed so the call chip
     * always owns the status bar cleanly without visual collision.
     */
    internal fun isActiveCallInProgress(): Boolean {
        val am = audioManager ?: return false
        return when (am.mode) {
            AudioManager.MODE_IN_CALL,
            AudioManager.MODE_IN_COMMUNICATION,
            AudioManager.MODE_RINGTONE,
            -> true
            else -> false
        }
    }

    internal fun isLiveUpdatesPromotionAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastPromotionCheckMs > 0L && (now - lastPromotionCheckMs) < 30_000L) {
            return cachedPromotionAvailable
        }
        val nm = systemNotificationManager ?: return false
        val available = runCatching {
            val method = canPostPromotedNotificationsMethod ?: return@runCatching true
            (method.invoke(nm) as? Boolean) == true
        }.getOrDefault(true)
        cachedPromotionAvailable = available
        lastPromotionCheckMs = now
        return available
    }

    /**
     * Renders a crisp dual-line anti-aliased cubic-Bezier speed wave bitmap (Download in cyan +
     * Upload in emerald) for the expanded VPN notification, reusing a single bitmap buffer.
     */
    internal fun renderSpeedSparklineBitmap(
        history: List<Float>,
        uploadHistory: List<Float>? = null,
    ): Bitmap? {
        if (history.size < 2) return null
        return synchronized(graphLock) {
            val width = 560
            val height = 136
            val slot = graphBufferSlot
            graphBufferSlot = (slot + 1) and 1
            val existing = cachedGraphBitmaps[slot]
            val bmp = if (existing != null && !existing.isRecycled && existing.width == width && existing.height == height) {
                existing
            } else {
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                    cachedGraphBitmaps[slot] = it
                    cachedGraphCanvases[slot] = Canvas(it)
                }
            }
            val canvas = cachedGraphCanvases[slot] ?: Canvas(bmp).also { cachedGraphCanvases[slot] = it }
            canvas.drawColor(Color.parseColor("#0F141C"))

            val padX = 18f
            val padTop = 20f
            val padBottom = 18f
            val chartW = width - padX * 2f
            val chartH = height - padTop - padBottom

            canvas.drawLine(padX, padTop + chartH * 0.5f, width - padX, padTop + chartH * 0.5f, sparkGridPaint)
            canvas.drawLine(padX, height - padBottom, width - padX, height - padBottom, sparkGridPaint)

            val combinedMax = maxOf(
                computeSparklineMaxScale(history),
                if (!uploadHistory.isNullOrEmpty()) computeSparklineMaxScale(uploadHistory) else 12f,
            )

            // Draw Upload line first (warm emerald/teal), then Download line on top (bright sky cyan)
            if (!uploadHistory.isNullOrEmpty() && uploadHistory.size >= 2) {
                val uploadShader = cachedUploadShader ?: LinearGradient(
                    0f, padTop, 0f, height - padBottom,
                    Color.argb(54, 122, 230, 184),
                    Color.argb(4, 122, 230, 184),
                    Shader.TileMode.CLAMP,
                ).also { cachedUploadShader = it }
                drawSparklineSeries(
                    canvas = canvas,
                    series = uploadHistory,
                    maxVal = combinedMax,
                    padX = padX,
                    padTop = padTop,
                    chartW = chartW,
                    chartH = chartH,
                    bottomY = height - padBottom,
                    lineColor = Color.rgb(122, 230, 184),
                    fillShader = uploadShader,
                    strokeWidth = 3.2f,
                )
            }

            val downloadShader = cachedDownloadShader ?: LinearGradient(
                0f, padTop, 0f, height - padBottom,
                Color.argb(92, 76, 175, 255),
                Color.argb(6, 76, 175, 255),
                Shader.TileMode.CLAMP,
            ).also { cachedDownloadShader = it }
            drawSparklineSeries(
                canvas = canvas,
                series = history,
                maxVal = combinedMax,
                padX = padX,
                padTop = padTop,
                chartW = chartW,
                chartH = chartH,
                bottomY = height - padBottom,
                lineColor = Color.rgb(106, 200, 255),
                fillShader = downloadShader,
                strokeWidth = 4.2f,
            )

            bmp
        }
    }

    private fun drawSparklineSeries(
        canvas: Canvas,
        series: List<Float>,
        maxVal: Float,
        padX: Float,
        padTop: Float,
        chartW: Float,
        chartH: Float,
        bottomY: Float,
        lineColor: Int,
        fillShader: LinearGradient,
        strokeWidth: Float,
    ) {
        val count = series.size
        val stepX = chartW / (count - 1).coerceAtLeast(1)
        sparkLinePath.rewind()
        sparkFillPath.rewind()
        var prevX = padX
        var prevY = padTop + chartH * (1f - (series[0] / maxVal).coerceIn(0f, 1f))
        sparkLinePath.moveTo(prevX, prevY)
        sparkFillPath.moveTo(prevX, bottomY)
        sparkFillPath.lineTo(prevX, prevY)

        for (i in 1 until count) {
            val x = padX + i * stepX
            val norm = (series[i] / maxVal).coerceIn(0f, 1f)
            val y = padTop + chartH * (1f - norm)
            val cx = (prevX + x) * 0.5f
            sparkLinePath.cubicTo(cx, prevY, cx, y, x, y)
            sparkFillPath.cubicTo(cx, prevY, cx, y, x, y)
            prevX = x
            prevY = y
        }
        sparkFillPath.lineTo(prevX, bottomY)
        sparkFillPath.close()

        sparkFillPaint.shader = fillShader
        canvas.drawPath(sparkFillPath, sparkFillPaint)

        sparkStrokePaint.color = lineColor
        sparkStrokePaint.strokeWidth = strokeWidth
        canvas.drawPath(sparkLinePath, sparkStrokePaint)
    }

    fun showServerDropProgressAlert(
        server: FptnServer,
        reason: String,
        displayMode: NotificationDisplayMode = NotificationDisplayMode.FULL_WITH_SPEED,
        isRootSession: Boolean = false,
    ) {
        if (displayMode == NotificationDisplayMode.ROOT_ULTRA_STEALTH_HIDDEN && isRootSession) {
            cancelDisconnectAlert()
            return
        }
        ensureChannels()
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val res = localizedResources()
        val isEn = appLanguage == AppLanguage.EN ||
            (appLanguage == AppLanguage.SYSTEM && Locale.getDefault().language == "en")
        val title = if (isEn) {
            "${server.notificationTitle} — no signal"
        } else {
            "${server.notificationTitle} — нет связи"
        }
        val conciseBody = formatConciseReason(reason, isEn)
        val channelId = if (displayMode == NotificationDisplayMode.SILENT_ERRORS_ONLY ||
            displayMode == NotificationDisplayMode.MINIMAL_STEALTH ||
            displayMode == NotificationDisplayMode.ROOT_ULTRA_STEALTH_HIDDEN
        ) {
            silentErrorChannelId
        } else {
            alertChannelId
        }
        val priority = if (channelId == silentErrorChannelId) {
            NotificationCompat.PRIORITY_LOW
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_qs_fptn)
            .setContentTitle(title)
            .setContentText(conciseBody)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(priority)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(buildOpenAppPendingIntent(103))
            .addAction(
                0,
                res.getString(R.string.vpn_notif_action_reconnect),
                buildReconnectPendingIntent(104, server.id),
            )
            .build()

        runCatching {
            context.getSystemService(NotificationManager::class.java)?.notify(alertNotificationId, notification)
        }.onFailure { ex ->
            AppLogStore.warn("VpnService", "Не удалось показать уведомление: ${ex.message}")
        }
    }

    fun showCriticalFailoverSuggestionAlert(
        failedServer: FptnServer,
        suggestedServer: FptnServer,
        reason: String,
        displayMode: NotificationDisplayMode = NotificationDisplayMode.FULL_WITH_SPEED,
        isRootSession: Boolean = false,
    ) {
        if (displayMode == NotificationDisplayMode.ROOT_ULTRA_STEALTH_HIDDEN && isRootSession) {
            cancelDisconnectAlert()
            return
        }
        ensureChannels()
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val res = localizedResources()
        val isEn = appLanguage == AppLanguage.EN ||
            (appLanguage == AppLanguage.SYSTEM && Locale.getDefault().language == "en")
        val title = formatServerSwitchArrowTitle(failedServer, suggestedServer)
        val conciseReason = formatConciseReason(reason, isEn)
        val body = if (isEn) {
            "$conciseReason — tap to switch"
        } else {
            "$conciseReason — нажмите для переключения"
        }
        val switchLabel = if (isEn) {
            "→ ${suggestedServer.cleanName}"
        } else {
            "→ ${suggestedServer.cleanName}"
        }
        val channelId = if (displayMode == NotificationDisplayMode.SILENT_ERRORS_ONLY ||
            displayMode == NotificationDisplayMode.MINIMAL_STEALTH ||
            displayMode == NotificationDisplayMode.ROOT_ULTRA_STEALTH_HIDDEN
        ) {
            silentErrorChannelId
        } else {
            alertChannelId
        }
        val priority = if (channelId == silentErrorChannelId) {
            NotificationCompat.PRIORITY_LOW
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_qs_fptn)
            .setContentTitle(title)
            .setContentText(body.take(160))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(priority)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(buildOpenAppPendingIntent(108))
            .addAction(
                0,
                switchLabel.take(28),
                buildSwitchBackupPendingIntent(109, suggestedServer.id),
            )
            .addAction(
                0,
                res.getString(R.string.vpn_notif_action_reconnect),
                buildReconnectPendingIntent(110, failedServer.id),
            )
            .build()

        runCatching {
            context.getSystemService(NotificationManager::class.java)?.notify(alertNotificationId, notification)
        }.onFailure { ex ->
            AppLogStore.warn("VpnService", "Не удалось показать уведомление о переключении: ${ex.message}")
        }
    }

    fun showDisconnectAlert(
        server: FptnServer?,
        errorInfo: VpnErrorInfo,
        displayMode: NotificationDisplayMode = NotificationDisplayMode.FULL_WITH_SPEED,
        isRootSession: Boolean = false,
        suggestedBackupServer: FptnServer? = null,
    ) {
        if (displayMode == NotificationDisplayMode.ROOT_ULTRA_STEALTH_HIDDEN && isRootSession) {
            cancelDisconnectAlert()
            return
        }
        ensureChannels()
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val res = localizedResources()
        val isEn = appLanguage == AppLanguage.EN ||
            (appLanguage == AppLanguage.SYSTEM && Locale.getDefault().language == "en")
        val title = if (server != null) {
            if (isEn) "${server.notificationTitle} — disconnected" else "${server.notificationTitle} — отключено"
        } else {
            errorInfo.title
        }
        val summary = formatConciseReason(errorInfo.details.ifBlank { errorInfo.title }, isEn)
        val channelId = if (displayMode == NotificationDisplayMode.SILENT_ERRORS_ONLY ||
            displayMode == NotificationDisplayMode.MINIMAL_STEALTH ||
            displayMode == NotificationDisplayMode.ROOT_ULTRA_STEALTH_HIDDEN
        ) {
            silentErrorChannelId
        } else {
            alertChannelId
        }
        val priority = if (channelId == silentErrorChannelId) {
            NotificationCompat.PRIORITY_LOW
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_qs_fptn)
            .setContentTitle(title)
            .setContentText(summary)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(priority)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(buildOpenAppPendingIntent(106))
            .addAction(
                0,
                res.getString(R.string.vpn_notif_action_reconnect),
                buildReconnectPendingIntent(107, server?.id),
            )
        if (suggestedBackupServer != null && suggestedBackupServer.id != server?.id) {
            val switchLabel = if (isEn) {
                "Switch: ${suggestedBackupServer.cleanName}"
            } else {
                "Сменить: ${suggestedBackupServer.cleanName}"
            }
            builder.addAction(
                0,
                switchLabel.take(28),
                buildSwitchBackupPendingIntent(111, suggestedBackupServer.id),
            )
        }

        runCatching {
            context.getSystemService(NotificationManager::class.java)?.notify(alertNotificationId, builder.build())
        }.onFailure { ex ->
            AppLogStore.warn("VpnService", "Не удалось показать уведомление: ${ex.message}")
        }
    }

    fun cancelDisconnectAlert() {
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.cancel(alertNotificationId)
        }
    }

    /**
     * Posts a clear 3-action alert when Android 100% confirms a Captive Portal (`NET_CAPABILITY_CAPTIVE_PORTAL`)
     * on the physical network while VPN is active.
     */
    fun showCaptivePortalDetectedAlert(
        networkName: String? = null,
        displayMode: NotificationDisplayMode = NotificationDisplayMode.FULL_WITH_SPEED,
        isRootSession: Boolean = false,
    ) {
        if (displayMode == NotificationDisplayMode.ROOT_ULTRA_STEALTH_HIDDEN && isRootSession) {
            return
        }
        ensureChannels()
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val isEn = appLanguage == AppLanguage.EN ||
            (appLanguage == AppLanguage.SYSTEM && Locale.getDefault().language == "en")
        val title = if (isEn) {
            "Wi-Fi sign-in required"
        } else {
            "Требуется вход в сеть"
        }
        val body = if (isEn) {
            val prefix = networkName?.takeIf { it.isNotBlank() }?.let { "$it: " }.orEmpty()
            "${prefix}Open login page outside VPN?"
        } else {
            val prefix = networkName?.takeIf { it.isNotBlank() }?.let { "$it: " }.orEmpty()
            "${prefix}Открыть страницу авторизации в обход VPN?"
        }
        val loginLabel = if (isEn) "Sign in outside VPN" else "Войти в обход VPN"
        val cancelLabel = if (isEn) "Cancel" else "Отмена"
        val neverLabel = if (isEn) "Don't show again" else "Не показывать"

        val notification = NotificationCompat.Builder(context, alertChannelId)
            .setSmallIcon(R.drawable.ic_qs_fptn)
            .setContentTitle(title)
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(buildCaptivePortalActionPendingIntent(120, FptnVpnService.ACTION_CAPTIVE_PORTAL_LOGIN))
            .addAction(0, loginLabel, buildCaptivePortalActionPendingIntent(121, FptnVpnService.ACTION_CAPTIVE_PORTAL_LOGIN))
            .addAction(0, cancelLabel, buildCaptivePortalActionPendingIntent(122, FptnVpnService.ACTION_CAPTIVE_PORTAL_DISMISS))
            .addAction(0, neverLabel, buildCaptivePortalActionPendingIntent(123, FptnVpnService.ACTION_CAPTIVE_PORTAL_DISABLE_FOREVER))
            .build()

        runCatching {
            context.getSystemService(NotificationManager::class.java)?.notify(captivePortalNotificationId, notification)
        }.onFailure { ex ->
            AppLogStore.warn("VpnService", "Не удалось показать уведомление Captive Portal: ${ex.message}")
        }
    }

    fun cancelCaptivePortalAlert() {
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.cancel(captivePortalNotificationId)
        }
    }

    private fun buildCaptivePortalActionPendingIntent(requestCode: Int, actionName: String): PendingIntent {
        val intent = Intent(context, FptnVpnService::class.java).apply {
            action = actionName
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return PendingIntent.getService(context, requestCode, intent, flags)
    }

    private fun buildSwitchBackupPendingIntent(requestCode: Int, serverId: Long): PendingIntent {
        val intent = Intent(context, FptnVpnService::class.java).apply {
            action = FptnVpnService.ACTION_SWITCH_TO_BACKUP_SERVER
            putExtra(FptnVpnService.EXTRA_SERVER_ID, serverId)
            putExtra(FptnVpnService.EXTRA_IS_SERVER_SWITCH, true)
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(context, requestCode, intent, flags)
        } else {
            PendingIntent.getService(context, requestCode, intent, flags)
        }
    }

    private fun buildReconnectPendingIntent(requestCode: Int, serverId: Long?): PendingIntent {
        val intent = Intent(context, FptnVpnService::class.java).apply {
            action = FptnVpnService.ACTION_RECONNECT
            putExtra(FptnVpnService.EXTRA_SERVER_ID, serverId ?: -1L)
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(context, requestCode, intent, flags)
        } else {
            PendingIntent.getService(context, requestCode, intent, flags)
        }
    }

    private fun getCachedOpenAppIntent(): PendingIntent =
        cachedOpenAppIntent ?: buildOpenAppPendingIntent(100).also { cachedOpenAppIntent = it }

    private fun getCachedDisconnectIntent(): PendingIntent =
        cachedDisconnectIntent ?: PendingIntent.getService(
            context,
            101,
            Intent(context, FptnVpnService::class.java).setAction(FptnVpnService.ACTION_DISCONNECT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        ).also { cachedDisconnectIntent = it }

    private fun getCachedReconnectIntent(serverId: Long?): PendingIntent {
        val normalizedId = serverId ?: -1L
        val existing = cachedReconnectIntent
        if (existing != null && cachedReconnectServerId == normalizedId) {
            return existing
        }
        return buildReconnectPendingIntent(102, serverId).also {
            cachedReconnectServerId = normalizedId
            cachedReconnectIntent = it
        }
    }

    private fun buildOpenAppPendingIntent(requestCode: Int = 100): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    companion object {
        private val setShortCriticalTextMethod by lazy(LazyThreadSafetyMode.PUBLICATION) {
            runCatching {
                Notification.Builder::class.java.getMethod("setShortCriticalText", String::class.java)
            }.getOrNull()
        }
        private val setRequestPromotedOngoingMethod by lazy(LazyThreadSafetyMode.PUBLICATION) {
            runCatching {
                Notification.Builder::class.java.getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType)
            }.getOrNull()
        }
        private val canPostPromotedNotificationsMethod by lazy(LazyThreadSafetyMode.PUBLICATION) {
            runCatching {
                NotificationManager::class.java.getMethod("canPostPromotedNotifications")
            }.getOrNull()
        }

        internal fun computeSparklineMaxScale(history: List<Float>): Float =
            ((history.maxOrNull() ?: 0f) * 1.15f).coerceAtLeast(12f)

        /** Factual arrow title for server transitions: "🇺🇸 USA → 🇩🇪 Germany". */
        internal fun formatServerSwitchArrowTitle(fromServer: FptnServer, toServer: FptnServer): String =
            "${fromServer.notificationTitle} → ${toServer.notificationTitle}"

        /** Strips verbose boilerplate into a short factual status reason. */
        internal fun formatConciseReason(rawReason: String, isEn: Boolean): String {
            val cleaned = rawReason.trim()
            if (cleaned.isEmpty()) return if (isEn) "Connection lost" else "Потеря сигнала"
            val lower = cleaned.lowercase(Locale.ROOT)
            return when {
                lower.contains("stall") || lower.contains("завис") || lower.contains("тишин") ->
                    if (isEn) "Signal stalled" else "Зависание сигнала"
                lower.contains("timeout") || lower.contains("таймаут") ->
                    if (isEn) "Server timeout" else "Сервер не отвечает"
                lower.contains("handshake") || lower.contains("tls") || lower.contains("ssl") ->
                    if (isEn) "TLS handshake failed" else "Сбой рукопожатия TLS"
                lower.contains("offline") || lower.contains("нет сети") || lower.contains("network") ->
                    if (isEn) "No internet signal" else "Потеря сигнала сети"
                else -> cleaned.take(96)
            }
        }

        /**
         * Builds a minimal, clean <= 7-char status pill for Android 16 Live Updates:
         * - Reconnecting -> "Сеть" / "Sync"
         * - Waiting for network -> "Ожид." / "Wait"
         * - When [showSpeed] is explicitly enabled AND transfer >= 16 KB/s -> crisp localized speed ("320 КБ", "2.4 МБ")
         * - Default ([showSpeed] == false, or idle) -> short character-limited server name (e.g. "Germany", "Nether…", "NL-1"),
         *   falling back to 2-letter country code or "VPN".
         */
        internal fun formatSmartLivePill(
            downBps: Long,
            upBps: Long,
            @Suppress("UNUSED_PARAMETER") adAwayBlockedCount: Long = 0L,
            countryCode: String?,
            @Suppress("UNUSED_PARAMETER") pingMs: Int? = null,
            isReconnecting: Boolean = false,
            isWaitingForNetwork: Boolean = false,
            isRussian: Boolean = true,
            serverName: String? = null,
            showSpeed: Boolean = false,
        ): String {
            if (isReconnecting) return if (isRussian) "Сеть" else "Sync"
            if (isWaitingForNetwork) return if (isRussian) "Ожид." else "Wait"

            if (showSpeed) {
                val peak = maxOf(downBps, upBps)
                if (peak >= 16_384L) {
                    val kb = peak / 1024.0
                    val kbUnit = if (isRussian) "КБ" else "KB"
                    val mbUnit = if (isRussian) "МБ" else "MB"
                    return when {
                        kb < 1000.0 -> "${kb.toInt()} $kbUnit".take(7)
                        kb < 10_240.0 -> "${String.format(Locale.US, "%.1f", kb / 1024.0)} $mbUnit".take(7)
                        else -> "${(kb / 1024.0).toInt()} $mbUnit".take(7)
                    }
                }
            }

            return formatShortServerChip(serverName = serverName, countryCode = countryCode, maxChars = 7)
        }

        /**
         * Formats a server name cleanly into <= [maxChars] characters for the compact Android 16
         * status-bar Live Activity chip (strips emoji/punctuation noise and avoids awkward clipping).
         */
        internal fun formatShortServerChip(
            serverName: String?,
            countryCode: String?,
            maxChars: Int = 7,
        ): String {
            val raw = serverName?.trim().orEmpty()
            if (raw.isNotEmpty()) {
                val withoutParens = raw.substringBefore('(').trim().ifEmpty { raw }
                val cleaned = buildString(withoutParens.length) {
                    for (ch in withoutParens) {
                        if (ch.isLetterOrDigit() || ch == '-' || ch == ' ') {
                            append(ch)
                        }
                    }
                }.replace(Regex("\\s+"), " ").trim()

                if (cleaned.isNotEmpty()) {
                    if (cleaned.length <= maxChars) return cleaned
                    val firstWord = cleaned.substringBefore(' ').trim()
                    if (firstWord.length in 4..maxChars) return firstWord
                    val cutLen = (maxChars - 1).coerceAtLeast(1)
                    return cleaned.take(cutLen).trimEnd('-', ' ') + "…"
                }
            }

            val cc = countryCode?.trim()?.uppercase(Locale.ROOT)?.take(2)
            if (!cc.isNullOrEmpty()) {
                return cc
            }
            return "VPN"
        }
    }
}

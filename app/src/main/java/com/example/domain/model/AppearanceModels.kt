package com.example.domain.model

import androidx.compose.runtime.Immutable
import kotlin.random.Random

enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    RU("ru"),
    EN("en"),
}

enum class ThemeMode(val title: String) {
    SYSTEM("Системная"),
    LIGHT("Светлая"),
    DARK("Тёмная"),
    OLED("AMOLED (чёрная)"),
}

/**
 * Curated Material 3 color palettes available on EVERY Android device (including non-Pixel phones
 * and Android < 12). When [DYNAMIC] is chosen on Android 12+, system Material You wallpaper colors
 * are used; otherwise the selected curated Material 3 palette is applied across Light, Dark, and OLED.
 */
enum class MaterialPalettePreset(
    val titleRu: String,
    val titleEn: String,
    val previewPrimaryArgb: Long,
    val previewSecondaryArgb: Long,
    val previewTertiaryArgb: Long,
) {
    DYNAMIC(
        titleRu = "Системная",
        titleEn = "System",
        previewPrimaryArgb = 0xFF4285F4L,
        previewSecondaryArgb = 0xFF34A853L,
        previewTertiaryArgb = 0xFFFBBC05L,
    ),
    OCEAN(
        titleRu = "Океан",
        titleEn = "Ocean",
        previewPrimaryArgb = 0xFF00667DL,
        previewSecondaryArgb = 0xFF4B626BL,
        previewTertiaryArgb = 0xFF1F6A4FL,
    ),
    EMERALD(
        titleRu = "Изумруд",
        titleEn = "Emerald",
        previewPrimaryArgb = 0xFF006C4CL,
        previewSecondaryArgb = 0xFF4C6358L,
        previewTertiaryArgb = 0xFF3E6374L,
    ),
    LAVENDER(
        titleRu = "Лаванда",
        titleEn = "Lavender",
        previewPrimaryArgb = 0xFF6750A4L,
        previewSecondaryArgb = 0xFF625B71L,
        previewTertiaryArgb = 0xFF7D5260L,
    ),
    CORAL(
        titleRu = "Коралл",
        titleEn = "Coral",
        previewPrimaryArgb = 0xFFB33B15L,
        previewSecondaryArgb = 0xFF77574CL,
        previewTertiaryArgb = 0xFF6A5E2FL,
    ),
    AMBER(
        titleRu = "Янтарь",
        titleEn = "Amber",
        previewPrimaryArgb = 0xFF825500L,
        previewSecondaryArgb = 0xFF6F5B40L,
        previewTertiaryArgb = 0xFF51643FL,
    ),
    CRIMSON(
        titleRu = "Рубин",
        titleEn = "Crimson",
        previewPrimaryArgb = 0xFF9C4146L,
        previewSecondaryArgb = 0xFF765657L,
        previewTertiaryArgb = 0xFF755A2FL,
    ),
    GRAPHITE(
        titleRu = "Графит",
        titleEn = "Graphite",
        previewPrimaryArgb = 0xFF455A64L,
        previewSecondaryArgb = 0xFF546E7AL,
        previewTertiaryArgb = 0xFF37474FL,
    ),
}

enum class BackgroundGradientStyle(
    val title: String,
    val subtitle: String,
) {
    GLASS_AURORA("Градиент Material You", "Плавный градиент в цветах системы"),
    DEEP_COSMOS("Глубокий космос", "Тёмный индиго-графит с акцентом"),
    EMERALD_PULSE("Изумрудный импульс", "Бирюзово-изумрудные оттенки"),
    SUNSET_GLOW("Тёплый закат", "Янтарно-коралловый градиент"),
    MINIMAL_CLEAN("Чистый минимал", "Однородный фон без градиента"),
}

enum class FlagMatrixDirection(
    val title: String,
    val shortTitle: String,
    val vx: Float,
    val vy: Float,
) {
    LEFT_TO_RIGHT("Слева направо →", "→ Вправо", -1.0f, 0.0f),
    RIGHT_TO_LEFT("Справа налево ←", "← Влево", 1.0f, 0.0f),
    UP_TO_DOWN("Сверху вниз ↓", "↓ Вниз", 0.0f, -1.0f),
    DOWN_TO_UP("Снизу вверх ↑", "↑ Вверх", 0.0f, 1.0f),
    DIAGONAL_SE("Диагональ ↘", "↘ Диаг.", -0.82f, -0.57f),
    DIAGONAL_NE("Диагональ ↗", "↗ Диаг.", -0.82f, 0.57f),
    RANDOM_EACH_TIME("Случайное", "Случайно", 1.0f, 0.0f);

    fun resolveVector(random: Random = Random.Default): Pair<Float, Float> {
        if (this != RANDOM_EACH_TIME) return vx to vy
        val concrete = entries.filter { it != RANDOM_EACH_TIME }
        val picked = concrete[random.nextInt(concrete.size)]
        return picked.vx to picked.vy
    }

    /**
     * Converts discrete direction into clock-face degrees:
     * 0° = 12 o'clock (up), 90° = 3 o'clock (right), 180° = 6 o'clock (down), 270° = 9 o'clock (left).
     */
    fun toClockDegrees(): Float = when (this) {
        LEFT_TO_RIGHT -> 90f
        RIGHT_TO_LEFT -> 270f
        UP_TO_DOWN -> 180f
        DOWN_TO_UP -> 0f
        DIAGONAL_SE -> 135f
        DIAGONAL_NE -> 45f
        RANDOM_EACH_TIME -> 270f
    }
}

enum class WeatherEffectMode(
    val title: String,
    val shortTitle: String,
    val subtitle: String,
) {
    OFF("Выкл", "Выкл", "Без погодных эффектов"),
    AUTO_LOCATION("По геолокации", "Авто", "Автоматическая погода из Open-Meteo, MET Norway и wttr.in"),
    CLEAR("Ясно / Солнце", "Ясно", "Чистое небо и солнечный свет"),
    MOSTLY_CLEAR("Малооблачно", "Малооблачно", "Лёгкие облака и солнечные блики"),
    PARTLY_CLOUDY("Переменная облачность", "Переменная", "Объёмные облака и просветы"),
    MOSTLY_CLOUDY("Облачно с прояснениями", "Облачно+", "Слоистая облачность с просветами"),
    CLOUDY("Пасмурно", "Пасмурно", "Плотный многослойный покров облаков"),
    FOG("Туман и дымка", "Туман", "Многослойный туман с параллаксом"),
    WINDY("Сильный ветер", "Ветер", "Порывы ветра и летящие шлейфы"),
    DRIZZLE("Морось", "Морось", "Лёгкая дымка и мелкая морось"),
    RAIN("Дождь", "Дождь", "Капли дождя со всплесками и виброоткликом"),
    HEAVY_RAIN("Ливень", "Ливень", "Плотный ливень, ветер и частые брызги"),
    FREEZING_RAIN("Ледяной дождь", "Мокрый снег", "Смесь холодного дождя и ледяной крупы с отскоком"),
    STORM("Гроза", "Гроза", "Грозовые тучи, ветвистые молнии, ливень и гром"),
    STORM_HAIL("Гроза с градом", "Гроза + град", "Грозовые тучи, молнии и удары ледяного града"),
    SNOW("Снег", "Снег", "Плавный объёмный снегопад с ветровым дрейфом"),
    BLIZZARD("Метель", "Метель", "Сильная вьюга с косым снегом и ледяной позёмкой"),
    HAIL("Град", "Град", "Ледяные градины с отскоком и чётким тактильным ударом"),
}

@Immutable
data class LiveWeatherState(
    val condition: WeatherEffectMode = WeatherEffectMode.OFF,
    val temperatureC: Double? = null,
    val windSpeedKmh: Double? = null,
    val isDay: Boolean = true,
    val locationLabel: String = "",
    val sourceName: String = "",
    val updatedAtMillis: Long = 0L,
)

enum class WavePhysicsPreset(
    val title: String,
    val config: WaterWaveConfig,
) {
    LIQUID_GLASS(
        "Жидкое стекло",
        WaterWaveConfig(speed = 0.74f, strength = 0.92f, smoothness = 0.80f, elasticity = 0.68f, tintStrength = 0.34f, dispersion = 1.05f, ringWidth = 1.00f),
    ),
    SILK_RIPPLE(
        "Шёлковая рябь",
        WaterWaveConfig(speed = 0.58f, strength = 0.65f, smoothness = 1.25f, elasticity = 0.45f, tintStrength = 0.24f, dispersion = 0.55f, ringWidth = 1.32f),
    ),
    HEAVY_WATER(
        "Тяжёлая вода",
        WaterWaveConfig(speed = 0.50f, strength = 1.38f, smoothness = 0.62f, elasticity = 1.05f, tintStrength = 0.46f, dispersion = 1.25f, ringWidth = 1.18f),
    ),
    CRYSTAL(
        "Кристалл",
        WaterWaveConfig(speed = 0.96f, strength = 1.05f, smoothness = 0.48f, elasticity = 0.82f, tintStrength = 0.38f, dispersion = 1.55f, ringWidth = 0.72f),
    ),
    DELICATE(
        "Деликатная",
        WaterWaveConfig(speed = 0.82f, strength = 0.45f, smoothness = 1.10f, elasticity = 0.35f, tintStrength = 0.16f, dispersion = 0.35f, ringWidth = 1.15f),
    ),
}

@Immutable
data class WaterWaveConfig(
    val speed: Float = 0.72f,
    val strength: Float = 0.85f,
    val smoothness: Float = 0.75f,
    val elasticity: Float = 0.65f,
    val tintStrength: Float = 0.30f,
    val dispersion: Float = 0.85f,
    val ringWidth: Float = 1.0f,
)

enum class LogLevel {
    DEBUG,
    INFO,
    WARN,
    ERROR,
}

@Immutable
data class LogEntry(
    val id: Long,
    val timestampMillis: Long,
    val level: LogLevel,
    val tag: String,
    val message: String,
)

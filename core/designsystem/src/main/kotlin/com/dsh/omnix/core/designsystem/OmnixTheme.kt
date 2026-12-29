package com.dsh.omnix.core.designsystem

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

enum class OmnixPalette(val id: String, val label: String, val seed: Color, val iconAlias: String) {
    MIST("mist", "薄雾蓝", Color(0xFF2563EB), ".IconMist"),
    CELADON("celadon", "青瓷绿", Color(0xFF0D9488), ".IconCeladon"),
    VIOLET("violet", "星尘紫", Color(0xFF7C3AED), ".IconViolet"),
    SAKURA("sakura", "樱花粉", Color(0xFFDB2777), ".IconSakura"),
    AMBER("amber", "琥珀金", Color(0xFFD97706), ".IconAmber"),
    MOCHA("mocha", "摩卡棕", Color(0xFF92400E), ".IconMocha"),
    GRAPHITE("graphite", "石墨灰", Color(0xFF475569), ".IconGraphite"),
    OCEAN("ocean", "深海青", Color(0xFF0284C7), ".IconOcean")
}

enum class GlassRenderTier(val id: String, val label: String, val desc: String) {
    AUTO("auto", "自动分级适配", "Android 13+ 液态玻璃 / Android 12 轻量毛玻璃 / 旧机纯净模式"),
    LIQUID_GLASS("liquid", "完整液态玻璃", "启用 AGSL 实时折射与高光描边（Android 13+ 生效）"),
    FROSTED_BLUR("frosted", "轻量毛玻璃", "仅保留柔和模糊与半透明层次，兼顾质感与续航"),
    PURE_SURFACE("pure", "纯净效率模式", "纯 Material 3 实色表面，零额外 GPU 渲染开销")
}

enum class NavBarStyle(val id: String, val label: String, val desc: String) {
    EDGE_DOCKED("docked", "贴底轻磨砂栏 (推荐)", "紧凑贴底 Edge-to-Edge，不遮挡内容，横屏/平板自动切左侧轨"),
    COMPACT_CAPSULE("capsule", "紧凑悬浮玻璃胶囊", "小巧液态玻璃悬浮底栏，竖屏单手友好，平板仍自动切左侧轨")
}

enum class ThemeMode(val id: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色")
}

data class OmnixAppearanceConfig(
    val palette: OmnixPalette = OmnixPalette.MIST,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val glassTier: GlassRenderTier = GlassRenderTier.AUTO,
    val navBarStyle: NavBarStyle = NavBarStyle.EDGE_DOCKED
) {
    fun resolvedGlassTier(): GlassRenderTier = when (glassTier) {
        GlassRenderTier.AUTO -> when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> GlassRenderTier.LIQUID_GLASS
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> GlassRenderTier.FROSTED_BLUR
            else -> GlassRenderTier.PURE_SURFACE
        }
        GlassRenderTier.LIQUID_GLASS -> when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> GlassRenderTier.LIQUID_GLASS
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> GlassRenderTier.FROSTED_BLUR
            else -> GlassRenderTier.PURE_SURFACE
        }
        GlassRenderTier.FROSTED_BLUR ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) GlassRenderTier.FROSTED_BLUR else GlassRenderTier.PURE_SURFACE
        GlassRenderTier.PURE_SURFACE -> GlassRenderTier.PURE_SURFACE
    }
}

object AppearanceStore {
    private const val PREF = "omnix_appearance_v3"

    fun load(context: Context): OmnixAppearanceConfig {
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val palette = OmnixPalette.entries.firstOrNull { it.id == p.getString("palette", null) } ?: OmnixPalette.MIST
        val mode = ThemeMode.entries.firstOrNull { it.id == p.getString("theme_mode", null) } ?: ThemeMode.SYSTEM
        val dynamic = p.getBoolean("dynamic_color", Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        val tier = GlassRenderTier.entries.firstOrNull { it.id == p.getString("glass_tier", null) } ?: GlassRenderTier.AUTO
        val nav = NavBarStyle.entries.firstOrNull { it.id == p.getString("nav_style", null) } ?: NavBarStyle.EDGE_DOCKED
        return OmnixAppearanceConfig(palette, mode, dynamic, tier, nav)
    }

    fun save(context: Context, cfg: OmnixAppearanceConfig) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString("palette", cfg.palette.id)
            .putString("theme_mode", cfg.themeMode.id)
            .putBoolean("dynamic_color", cfg.dynamicColor)
            .putString("glass_tier", cfg.glassTier.id)
            .putString("nav_style", cfg.navBarStyle.id)
            .apply()
    }
}

val LocalGlassTier = staticCompositionLocalOf { GlassRenderTier.PURE_SURFACE }
val LocalNavBarStyle = staticCompositionLocalOf { NavBarStyle.EDGE_DOCKED }
val LocalIsExpandedScreen = staticCompositionLocalOf { false }

@Composable
fun OmnixTheme(
    config: OmnixAppearanceConfig = OmnixAppearanceConfig(),
    content: @Composable () -> Unit
) {
    val dark = when (config.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current

    val colorScheme = when {
        config.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        dark -> darkColorScheme(
            primary = config.palette.seed.copy(alpha = 0.92f),
            onPrimary = Color.White,
            primaryContainer = config.palette.seed.copy(alpha = 0.24f),
            onPrimaryContainer = Color(0xFFE2E8F0),
            secondary = config.palette.seed.copy(alpha = 0.72f),
            background = Color(0xFF0B0F17),
            surface = Color(0xFF111722),
            surfaceVariant = Color(0xFF1A2232),
            surfaceContainer = Color(0xFF151C29),
            surfaceContainerHigh = Color(0xFF1D2638),
            outlineVariant = Color(0xFF283347)
        )
        else -> lightColorScheme(
            primary = config.palette.seed,
            onPrimary = Color.White,
            primaryContainer = config.palette.seed.copy(alpha = 0.14f),
            onPrimaryContainer = Color(0xFF0F172A),
            secondary = config.palette.seed.copy(alpha = 0.78f),
            background = Color(0xFFF4F6FA),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE9EEF6),
            surfaceContainer = Color(0xFFFFFFFF),
            surfaceContainerHigh = Color(0xFFF0F3F9),
            outlineVariant = Color(0xFFD6DFEC)
        )
    }

    CompositionLocalProvider(
        LocalGlassTier provides config.resolvedGlassTier(),
        LocalNavBarStyle provides config.navBarStyle
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}

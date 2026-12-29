package com.dsh.omnix.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

val LocalOmnixBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * Hardware-adaptive Liquid Glass surface built on Kyant0/AndroidLiquidGlass (backdrop).
 *
 * Restraint by design:
 * - Used ONLY for floating overlays, navigation chrome, status capsules, and hero banners.
 * - Automatically degrades across 3 hardware/user tiers:
 *   1. LIQUID_GLASS (API 33+): Real AGSL refraction + subtle vibrancy + restrained blur + specular border
 *   2. FROSTED_BLUR (API 31-32): Lightweight RenderEffect blur + translucent tint
 *   3. PURE_SURFACE (API 21-30 / Efficiency mode): High-contrast M3 tonal surface, zero shader cost
 */
@Composable
fun OmnixGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    tintColor: Color = MaterialTheme.colorScheme.surface,
    blurRadius: Dp = 14.dp,
    refractionHeight: Dp = 10.dp,
    refractionAmount: Dp = 18.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val backdrop = LocalOmnixBackdrop.current
    val tier = LocalGlassTier.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val borderColor = if (isDark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        Color.White.copy(alpha = 0.65f)
    }

    val surfaceModifier = when {
        backdrop != null && tier == GlassRenderTier.LIQUID_GLASS -> {
            modifier
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        vibrancy()
                        blur(blurRadius.toPx())
                        lens(refractionHeight.toPx(), refractionAmount.toPx())
                    },
                    onDrawSurface = {
                        drawRect(tintColor.copy(alpha = if (isDark) 0.56f else 0.70f))
                    }
                )
                .border(0.8.dp, borderColor, shape)
        }
        backdrop != null && tier == GlassRenderTier.FROSTED_BLUR -> {
            modifier
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        blur(blurRadius.toPx())
                    },
                    onDrawSurface = {
                        drawRect(tintColor.copy(alpha = if (isDark) 0.72f else 0.82f))
                    }
                )
                .border(0.8.dp, borderColor, shape)
        }
        else -> {
            modifier
                .clip(shape)
                .background(tintColor.copy(alpha = 0.96f))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), shape)
        }
    }

    Box(
        modifier = surfaceModifier.padding(contentPadding),
        content = content
    )
}

/**
 * Crisp Material 3 tonal card for high-density lists, module rows, app lists, and logs.
 * Deliberately does NOT use heavy glass refraction to guarantee 120Hz scrolling and legibility.
 */
@Composable
fun OmnixTonalCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            border = border,
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    } else {
        Card(
            modifier = modifier,
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            border = border,
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}

enum class StatusTone { OK, WARN, DANGER, INFO }

@Composable
fun OmnixStatusPill(
    text: String,
    tone: StatusTone = StatusTone.INFO,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (tone) {
        StatusTone.OK -> Color(0xFF16A34A).copy(alpha = 0.16f) to Color(0xFF16A34A)
        StatusTone.WARN -> Color(0xFFD97706).copy(alpha = 0.18f) to Color(0xFFD97706)
        StatusTone.DANGER -> Color(0xFFDC2626).copy(alpha = 0.16f) to Color(0xFFDC2626)
        StatusTone.INFO -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) to MaterialTheme.colorScheme.primary
    }
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = text,
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

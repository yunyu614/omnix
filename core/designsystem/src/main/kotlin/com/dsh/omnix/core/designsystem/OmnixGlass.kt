package com.dsh.omnix.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle

/**
 * Layer-0 ambient mesh backdrop: safe for EVERY card, pill, button, and toggle inside screens
 * because the ambient mesh is a sibling layer behind all scrolling content (zero recursion risk).
 */
val LocalAmbientBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * Layer-1 scrolling content backdrop: ONLY provided to top-level floating navigation chrome
 * painted above scrolling content.
 */
val LocalOmnixBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * Lush, calm, palette-reactive ambient mesh canvas painted in Layer 0.
 * Gives Liquid Glass surfaces genuine luminous color depth to refract cleanly in both light and dark modes.
 */
@Composable
fun OmnixAmbientBackground(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.background.luminance() < 0.5f
    val baseBg = if (isDark) Color(0xFF070B14) else Color(0xFFEFF3FA)
    val orb1 = cs.primary.copy(alpha = if (isDark) 0.34f else 0.24f)
    val orb2 = cs.tertiary.copy(alpha = if (isDark) 0.26f else 0.18f)
    val orb3 = cs.secondary.copy(alpha = if (isDark) 0.22f else 0.16f)

    Canvas(modifier = modifier.fillMaxSize().background(baseBg)) {
        val w = size.width
        val h = size.height
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(orb1, Color.Transparent),
                center = Offset(w * 0.16f, h * 0.12f),
                radius = w * 0.85f
            ),
            radius = w * 0.85f,
            center = Offset(w * 0.16f, h * 0.12f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(orb2, Color.Transparent),
                center = Offset(w * 0.88f, h * 0.36f),
                radius = w * 0.75f
            ),
            radius = w * 0.75f,
            center = Offset(w * 0.88f, h * 0.36f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(orb3, Color.Transparent),
                center = Offset(w * 0.30f, h * 0.86f),
                radius = w * 0.80f
            ),
            radius = w * 0.80f,
            center = Offset(w * 0.30f, h * 0.86f)
        )
    }
}

/**
 * Hardware-adaptive Liquid Glass surface built on Kyant0/AndroidLiquidGlass.
 * Uses continuous squircle/capsule shapes from com.kyant.shapes.
 */
@Composable
fun OmnixGlassSurface(
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = LocalOmnixBackdrop.current ?: LocalAmbientBackdrop.current,
    shape: Shape = RoundedRectangle(24.dp),
    tintColor: Color = MaterialTheme.colorScheme.surface,
    blurRadius: Dp = 18.dp,
    refractionHeight: Dp = 10.dp,
    refractionAmount: Dp = 20.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val tier = LocalGlassTier.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val specularRim = Brush.linearGradient(
        colors = if (isDark) {
            listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.12f))
        } else {
            listOf(Color.White.copy(alpha = 0.92f), Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0.72f))
        }
    )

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
                        drawRect(tintColor.copy(alpha = if (isDark) 0.44f else 0.62f))
                    }
                )
                .border(1.dp, specularRim, shape)
        }
        backdrop != null && tier == GlassRenderTier.FROSTED_BLUR -> {
            modifier
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = { blur(blurRadius.toPx()) },
                    onDrawSurface = {
                        drawRect(tintColor.copy(alpha = if (isDark) 0.62f else 0.76f))
                    }
                )
                .border(1.dp, specularRim, shape)
        }
        else -> {
            modifier
                .clip(shape)
                .background(tintColor.copy(alpha = if (isDark) 0.88f else 0.94f))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), shape)
        }
    }

    Box(
        modifier = surfaceModifier.padding(contentPadding),
        content = content
    )
}

/**
 * Signature Liquid Glass Hero Card for top-level overview banners.
 * Refracts the Layer-0 Ambient Mesh cleanly with deeper optical lens and luminous rim.
 */
@Composable
fun OmnixHeroCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.background.luminance() < 0.5f
    OmnixGlassSurface(
        modifier = modifier,
        backdrop = LocalAmbientBackdrop.current,
        shape = RoundedRectangle(28.dp),
        tintColor = if (isDark) cs.surfaceContainerHigh else Color.White,
        blurRadius = 22.dp,
        refractionHeight = 14.dp,
        refractionAmount = 26.dp,
        contentPadding = contentPadding
    ) {
        Column(content = content)
    }
}

/**
 * Modern Liquid Glass content card (replaces old flat blocky Material 3 cards).
 * Refracts Layer-0 ambient mesh cleanly with squircle corners and smooth press physics when clickable.
 */
@Composable
fun OmnixTonalCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.98f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "cardScale"
    )
    val shape = RoundedRectangle(22.dp)

    OmnixGlassSurface(
        modifier = modifier
            .scale(scale)
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                } else Modifier
            ),
        backdrop = LocalAmbientBackdrop.current,
        shape = shape,
        tintColor = containerColor,
        blurRadius = 16.dp,
        refractionHeight = 8.dp,
        refractionAmount = 16.dp,
        contentPadding = contentPadding
    ) {
        Column(content = content)
    }
}

/**
 * Tactile Capsule Liquid Glass Button with spring press physics.
 */
@Composable
fun OmnixLiquidButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.95f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "btnScale"
    )
    val tint = when {
        !enabled -> cs.surfaceVariant
        accent -> cs.primary
        else -> cs.surface
    }
    OmnixGlassSurface(
        modifier = modifier
            .scale(scale)
            .height(44.dp)
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick),
        backdrop = LocalAmbientBackdrop.current,
        shape = Capsule(),
        tintColor = tint,
        blurRadius = 12.dp,
        refractionHeight = 8.dp,
        refractionAmount = 16.dp,
        contentPadding = PaddingValues(horizontal = 18.dp)
    ) {
        Row(
            modifier = Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

/**
 * Tactile Liquid Glass Toggle Switch (52dp x 30dp capsule with spring thumb animation).
 */
@Composable
fun OmnixLiquidToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val cs = MaterialTheme.colorScheme
    val trackColor by animateColorAsState(
        targetValue = if (checked) cs.primary else cs.onSurface.copy(alpha = 0.16f),
        label = "toggleTrack"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 24.dp else 3.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "toggleThumb"
    )
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .width(52.dp)
            .height(30.dp)
            .clip(Capsule())
            .background(trackColor)
            .border(0.8.dp, Color.White.copy(alpha = if (checked) 0.35f else 0.18f), Capsule())
            .clickable(enabled = enabled, interactionSource = interaction, indication = null) {
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(24.dp)
                .clip(Capsule())
                .background(Color.White)
                .border(0.6.dp, Color.Black.copy(alpha = 0.08f), Capsule())
        )
    }
}

/**
 * Capsule Liquid Glass Search Bar replacing boxy Material OutlinedTextField.
 */
@Composable
fun OmnixLiquidSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    OmnixGlassSurface(
        modifier = modifier.fillMaxWidth().height(48.dp),
        backdrop = LocalAmbientBackdrop.current,
        shape = Capsule(),
        tintColor = cs.surface,
        blurRadius = 14.dp,
        refractionHeight = 7.dp,
        refractionAmount = 14.dp,
        contentPadding = PaddingValues(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = cs.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant.copy(alpha = 0.75f),
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = cs.onSurface),
                    cursorBrush = SolidColor(cs.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "清空", tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/**
 * Squircle tinted icon badge for clean visual hierarchy on dashboard & toolbox cards.
 */
@Composable
fun OmnixIconBadge(
    icon: ImageVector,
    tint: Color = MaterialTheme.colorScheme.primary,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedRectangle(13.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(tint.copy(alpha = 0.14f))
            .border(0.75.dp, tint.copy(alpha = 0.22f), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.52f)
        )
    }
}

@Composable
fun OmnixSectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.padding(top = 6.dp, bottom = 2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(letterSpacing = 0.2.sp),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
        shape = Capsule()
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

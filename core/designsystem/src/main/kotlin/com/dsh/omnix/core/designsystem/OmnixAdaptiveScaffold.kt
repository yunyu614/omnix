package com.dsh.omnix.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle

data class OmnixNavDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon
)

/**
 * Two-tier non-recursive Liquid Glass Scaffold:
 * - Layer 0: OmnixAmbientBackground captured by `ambientBackdrop` (refracted by every card/button/pill).
 * - Layer 1: Scrolling screens captured by `chromeBackdrop` (receives `LocalAmbientBackdrop`, NOT `chromeBackdrop`).
 * - Layer 2: Floating Adaptive Navigation Chrome refracting `chromeBackdrop` (live scrolling content!).
 */
@Composable
fun OmnixAdaptiveScaffold(
    destinations: List<OmnixNavDestination>,
    currentRoute: String,
    onSelectRoute: (String) -> Unit,
    snackbarHostState: SnackbarHostState,
    showNavigation: Boolean = true,
    content: @Composable (contentPadding: PaddingValues) -> Unit
) {
    val navStyle = LocalNavBarStyle.current
    val ambientBackdrop = rememberLayerBackdrop()
    val chromeBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 600.dp

        // Layer 0: Lush ambient glass background (sibling behind everything)
        OmnixAmbientBackground(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(ambientBackdrop)
        )

        CompositionLocalProvider(
            LocalAmbientBackdrop provides ambientBackdrop,
            LocalIsExpandedScreen provides isExpanded
        ) {
            if (isExpanded) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .displayCutoutPadding()
                ) {
                    if (showNavigation) {
                        CompositionLocalProvider(LocalOmnixBackdrop provides ambientBackdrop) {
                            OmnixGlassNavigationRail(
                                destinations = destinations,
                                currentRoute = currentRoute,
                                onSelectRoute = onSelectRoute
                            )
                        }
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .layerBackdrop(chromeBackdrop)
                        ) {
                            CompositionLocalProvider(LocalOmnixBackdrop provides null) {
                                content(PaddingValues(bottom = 20.dp))
                            }
                        }
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(16.dp)
                        )
                    }
                }
            } else {
                val bottomReserved = when {
                    !showNavigation -> 0.dp
                    navStyle == NavBarStyle.COMPACT_CAPSULE -> 94.dp
                    else -> 80.dp
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .layerBackdrop(chromeBackdrop)
                    ) {
                        CompositionLocalProvider(LocalOmnixBackdrop provides null) {
                            content(PaddingValues(bottom = bottomReserved))
                        }
                    }

                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(
                                bottom = if (showNavigation) bottomReserved + 8.dp else 16.dp,
                                start = 16.dp,
                                end = 16.dp
                            )
                    )

                    if (showNavigation) {
                        CompositionLocalProvider(LocalOmnixBackdrop provides chromeBackdrop) {
                            when (navStyle) {
                                NavBarStyle.EDGE_DOCKED -> OmnixDockedGlassBar(
                                    destinations = destinations,
                                    currentRoute = currentRoute,
                                    onSelectRoute = onSelectRoute,
                                    modifier = Modifier.align(Alignment.BottomCenter)
                                )
                                NavBarStyle.COMPACT_CAPSULE -> OmnixCompactCapsuleBar(
                                    destinations = destinations,
                                    currentRoute = currentRoute,
                                    onSelectRoute = onSelectRoute,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .navigationBarsPadding()
                                        .padding(horizontal = 24.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OmnixDockedGlassBar(
    destinations: List<OmnixNavDestination>,
    currentRoute: String,
    onSelectRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OmnixGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .navigationBarsPadding(),
        shape = RoundedRectangle(26.dp),
        blurRadius = 20.dp,
        refractionHeight = 10.dp,
        refractionAmount = 20.dp,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { dest ->
                NavBarItem(
                    dest = dest,
                    selected = currentRoute == dest.route,
                    onClick = { onSelectRoute(dest.route) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun OmnixCompactCapsuleBar(
    destinations: List<OmnixNavDestination>,
    currentRoute: String,
    onSelectRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OmnixGlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = Capsule(),
        blurRadius = 20.dp,
        refractionHeight = 12.dp,
        refractionAmount = 24.dp,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(54.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { dest ->
                NavBarItem(
                    dest = dest,
                    selected = currentRoute == dest.route,
                    onClick = { onSelectRoute(dest.route) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun OmnixGlassNavigationRail(
    destinations: List<OmnixNavDestination>,
    currentRoute: String,
    onSelectRoute: (String) -> Unit
) {
    OmnixGlassSurface(
        modifier = Modifier
            .width(86.dp)
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(vertical = 14.dp, horizontal = 8.dp),
        shape = RoundedRectangle(28.dp),
        blurRadius = 20.dp,
        refractionHeight = 10.dp,
        refractionAmount = 18.dp
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "OX",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            destinations.forEach { dest ->
                NavBarItem(
                    dest = dest,
                    selected = currentRoute == dest.route,
                    onClick = { onSelectRoute(dest.route) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun NavBarItem(
    dest: OmnixNavDestination,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val color by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "navColor"
    )
    val pillBg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
        label = "navPill"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "navScale"
    )
    val interaction = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .clip(Capsule())
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .clip(Capsule())
                .background(pillBg)
                .padding(horizontal = 14.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (selected) dest.selectedIcon else dest.icon,
                contentDescription = dest.label,
                tint = color,
                modifier = Modifier.size(21.dp).scale(iconScale)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = dest.label,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

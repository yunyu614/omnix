package com.dsh.omnix.core.designsystem

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

data class OmnixNavDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon
)

/**
 * Adaptive navigation scaffold engineered for multi-device Android form factors:
 * - Compact phones (< 600dp): Edge-to-Edge docked frosted bar (default) OR optional compact
 *   floating glass capsule (configured in Settings) — never copying oversized iOS demo chrome.
 * - Foldables / Tablets / Landscape (>= 600dp): Left glass NavigationRail + expanded content area.
 *
 * Wraps the scrolling content inside a single LayerBackdrop so floating glass bars refract live
 * content cleanly without extra render passes.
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
    val backdrop = rememberLayerBackdrop()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isExpanded = maxWidth >= 600.dp

        CompositionLocalProvider(
            LocalIsExpandedScreen provides isExpanded
        ) {
            if (isExpanded) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .displayCutoutPadding()
                ) {
                    if (showNavigation) {
                        CompositionLocalProvider(LocalOmnixBackdrop provides backdrop) {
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
                                .layerBackdrop(backdrop)
                        ) {
                            CompositionLocalProvider(LocalOmnixBackdrop provides null) {
                                content(PaddingValues(bottom = 16.dp))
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
                    navStyle == NavBarStyle.COMPACT_CAPSULE -> 92.dp
                    else -> 76.dp
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .layerBackdrop(backdrop)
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
                            .padding(bottom = if (showNavigation) bottomReserved + 8.dp else 16.dp, start = 16.dp, end = 16.dp)
                    )

                    if (showNavigation) {
                        CompositionLocalProvider(LocalOmnixBackdrop provides backdrop) {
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
                                        .padding(horizontal = 20.dp, vertical = 12.dp)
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
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        blurRadius = 16.dp,
        refractionHeight = 6.dp,
        refractionAmount = 12.dp,
        contentPadding = PaddingValues(top = 6.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(58.dp)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { dest ->
                val selected = currentRoute == dest.route
                NavBarItem(
                    dest = dest,
                    selected = selected,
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
        shape = RoundedCornerShape(28.dp),
        blurRadius = 14.dp,
        refractionHeight = 10.dp,
        refractionAmount = 18.dp,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(52.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { dest ->
                val selected = currentRoute == dest.route
                NavBarItem(
                    dest = dest,
                    selected = selected,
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
            .width(84.dp)
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(vertical = 12.dp, horizontal = 8.dp),
        shape = RoundedCornerShape(24.dp),
        blurRadius = 14.dp,
        refractionHeight = 8.dp,
        refractionAmount = 14.dp
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(vertical = 14.dp),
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
        targetValue = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
        label = "navPill"
    )
    val interaction = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(pillBg)
                .padding(horizontal = 14.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (selected) dest.selectedIcon else dest.icon,
                contentDescription = dest.label,
                tint = color,
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = dest.label,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

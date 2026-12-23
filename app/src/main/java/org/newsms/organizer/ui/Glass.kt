package org.newsms.organizer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import org.newsms.organizer.Graph

/**
 * Optional "glass" look (Settings › Look › Glass look). Bars and controls become frosted glass that
 * blurs the content scrolling underneath. Message text, OTPs and scam warnings stay on solid surfaces
 * so they remain easy to read. Off by default.
 */
object Glass {
    /** Observed by the screens, so switching it in Settings takes effect straight away. */
    val enabled = mutableStateOf(false)

    fun load() { enabled.value = Graph.prefs.glass }

    fun set(on: Boolean) { Graph.prefs.glass = on; enabled.value = on }
}

/** Frosted-glass style for bars: a strong blur with a light tint, so text on the bar stays readable. */
@Composable
fun glassStyle(): HazeStyle {
    val dark = isSystemInDarkTheme()
    val base = if (dark) Color(0xFF14172A) else Color(0xFFF6F7FF)
    return HazeStyle(
        backgroundColor = base,
        tint = HazeTint(base.copy(alpha = if (dark) 0.38f else 0.42f)),
        blurRadius = 20.dp,
        noiseFactor = 0.06f,
    )
}

/** Marks a bar as glass that blurs whatever [state]'s source draws underneath it. */
@Composable
fun Modifier.glassBar(state: HazeState): Modifier = hazeEffect(state = state, style = glassStyle())

/** Soft colour field behind the content, so the glass has something to show through. */
@Composable
fun GlassBackdrop(modifier: Modifier = Modifier) {
    val dark = isSystemInDarkTheme()
    val base = if (dark) listOf(Color(0xFF0E1124), Color(0xFF171A35), Color(0xFF1B1430))
    else listOf(Color(0xFFEAF0FF), Color(0xFFF3ECFF), Color(0xFFFFF1EA))
    val blobs = if (dark) listOf(Color(0xFF3949AB), Color(0xFF8E24AA), Color(0xFF00897B))
    else listOf(Color(0xFF90CAF9), Color(0xFFCE93D8), Color(0xFFFFCC80))
    Box(
        modifier.fillMaxSize()
            .background(Brush.linearGradient(base))
            .drawBehind {
                val r = size.minDimension * 0.75f
                val spots = listOf(Offset(size.width * 0.1f, size.height * 0.12f), Offset(size.width * 0.95f, size.height * 0.45f),
                    Offset(size.width * 0.2f, size.height * 0.85f))
                spots.forEachIndexed { i, c ->
                    drawCircle(Brush.radialGradient(listOf(blobs[i].copy(alpha = if (dark) 0.35f else 0.45f), Color.Transparent), c, r), r, c)
                }
            }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun glassTopBarColors(): TopAppBarColors =
    TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent)

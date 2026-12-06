package com.phantom.ghost.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The PHANTOM GHOST dark-only brand palette. */
object PhantomColors {
    val PhantomBlack = Color(0xFF0A0A0A)
    val PhantomCharcoal = Color(0xFF121212)
    val GhostCyan = Color(0xFF00F0FF)
    val PhantomPurple = Color(0xFF9D00FF)
    val GhostWhite = Color(0xFFE0E0E0)
    val SoftWhite = GhostWhite
    val AlertRed = Color(0xFFFF4D5E)
    val Muted = Color(0xFF8B929D)
    val Glass = Color.White.copy(alpha = 0.10f)
}

object PhantomShapes {
    val Card = RoundedCornerShape(16.dp)
    val Message = RoundedCornerShape(14.dp)
    val Input = RoundedCornerShape(24.dp)
}

/**
 * Variable TTF files are fetched from the official OFL-licensed upstreams by
 * the downloadPhantomFonts Gradle task and packaged in res/font.
 */
object PhantomType {
    val PhantomMono = FontFamily(
        Font(com.phantom.ghost.R.font.jetbrains_mono_variable, FontWeight.Normal),
        Font(com.phantom.ghost.R.font.jetbrains_mono_variable, FontWeight.Medium),
        Font(com.phantom.ghost.R.font.jetbrains_mono_variable, FontWeight.Bold)
    )
    val PhantomSans = FontFamily(
        Font(com.phantom.ghost.R.font.inter_variable, FontWeight.Normal),
        Font(com.phantom.ghost.R.font.inter_variable, FontWeight.Medium),
        Font(com.phantom.ghost.R.font.inter_variable, FontWeight.Bold)
    )
    val label = TextStyle(
        fontFamily = PhantomMono,
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 1.2.sp
    )
    val heading = TextStyle(
        fontFamily = PhantomSans,
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.1.sp
    )
    val data = TextStyle(
        fontFamily = PhantomMono,
        fontSize = 12.sp,
        letterSpacing = 0.15.sp
    )
}

fun Modifier.glassCard() = this
    .shadow(14.dp, PhantomShapes.Card, clip = false,
        ambientColor = PhantomColors.GhostCyan.copy(alpha = 0.10f),
        spotColor = PhantomColors.PhantomPurple.copy(alpha = 0.08f))
    .background(
        Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.045f))
        ),
        PhantomShapes.Card
    )
    .border(1.dp, PhantomColors.GhostCyan.copy(alpha = 0.72f), PhantomShapes.Card)

fun Modifier.glowEffect(
    color: Color = PhantomColors.GhostCyan,
    radius: androidx.compose.ui.unit.Dp = 14.dp
) = this.shadow(
    radius,
    RoundedCornerShape(50),
    clip = false,
    ambientColor = color.copy(alpha = 0.55f),
    spotColor = color.copy(alpha = 0.75f)
)

@Composable
fun PhantomDesignSystem(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = PhantomColors.GhostCyan,
            secondary = PhantomColors.PhantomPurple,
            background = PhantomColors.PhantomBlack,
            surface = PhantomColors.PhantomCharcoal,
            onBackground = PhantomColors.GhostWhite,
            onSurface = PhantomColors.GhostWhite,
            error = PhantomColors.AlertRed
        ),
        typography = MaterialTheme.typography.copy(
            bodyLarge = MaterialTheme.typography.bodyLarge.copy(fontFamily = PhantomType.PhantomSans),
            bodyMedium = MaterialTheme.typography.bodyMedium.copy(fontFamily = PhantomType.PhantomSans),
            titleLarge = MaterialTheme.typography.titleLarge.copy(fontFamily = PhantomType.PhantomSans),
            labelSmall = MaterialTheme.typography.labelSmall.copy(fontFamily = PhantomType.PhantomMono)
        ),
        content = content
    )
}

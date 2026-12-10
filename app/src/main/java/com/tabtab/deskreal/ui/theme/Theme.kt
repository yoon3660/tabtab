package com.tabtab.deskreal.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.tabtab.deskreal.ui.forest.ForestPalette

private val WhiteForest = lightColorScheme(
    primary=ForestPalette.Green, onPrimary=Color.White,
    primaryContainer=ForestPalette.Soft, onPrimaryContainer=ForestPalette.Ink,
    secondary=ForestPalette.Muted, secondaryContainer=ForestPalette.Soft,
    onSecondaryContainer=ForestPalette.Ink, tertiary=ForestPalette.Green,
    background=ForestPalette.Background, onBackground=ForestPalette.Ink,
    surface=ForestPalette.Background, onSurface=ForestPalette.Ink,
    surfaceVariant=ForestPalette.Panel, onSurfaceVariant=ForestPalette.Muted,
    surfaceContainer=ForestPalette.Panel, surfaceContainerHigh=ForestPalette.Soft,
    surfaceContainerLow=ForestPalette.Panel, surfaceContainerHighest=ForestPalette.Soft,
    outline=ForestPalette.Line, outlineVariant=ForestPalette.Line,
    error=Color(0xFFAD463D)
)

/** Fixed White Forest colors keep the selected design independent of device wallpaper. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun DeskRealTheme(darkTheme:Boolean=false,dynamicColor:Boolean=false,content:@Composable ()->Unit) {
    MaterialTheme(colorScheme=WhiteForest,typography=Typography,shapes=Shapes(
        extraSmall=RoundedCornerShape(8.dp),small=RoundedCornerShape(12.dp),
        medium=RoundedCornerShape(16.dp),large=RoundedCornerShape(20.dp),
        extraLarge=RoundedCornerShape(28.dp)
    ),content=content)
}

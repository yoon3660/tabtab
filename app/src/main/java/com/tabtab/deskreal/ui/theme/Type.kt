package com.tabtab.deskreal.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun forestStyle(size:Int,line:Int,weight:FontWeight=FontWeight.Normal,spacing:Float=-.3f) = TextStyle(
    fontFamily=FontFamily.SansSerif,fontWeight=weight,fontSize=size.sp,lineHeight=line.sp,letterSpacing=spacing.sp
)
val Typography=Typography(
    headlineLarge=forestStyle(32,40,FontWeight.Bold,-1f),
    headlineMedium=forestStyle(28,36,FontWeight.Bold,-.8f),
    titleLarge=forestStyle(22,30,FontWeight.Bold,-.5f),
    titleMedium=forestStyle(17,25,FontWeight.SemiBold),
    bodyLarge=forestStyle(15,23),bodyMedium=forestStyle(14,21),bodySmall=forestStyle(12,18),
    labelLarge=forestStyle(14,20,FontWeight.SemiBold),labelMedium=forestStyle(12,18,FontWeight.Medium)
)

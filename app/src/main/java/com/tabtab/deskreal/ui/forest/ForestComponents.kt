package com.tabtab.deskreal.ui.forest

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object ForestPalette {
    val Background = Color.White
    val Ink = Color(0xFF183D32)
    val Muted = Color(0xFF65756D)
    val Green = Color(0xFF174D3B)
    val Soft = Color(0xFFEEF4EF)
    val Line = Color(0xFFE7ECE7)
    val Panel = Color(0xFFF6F8F5)
}

/** Original line icons, drawn without extra font or icon dependencies. */
@Composable
fun ForestIcon(name: String, modifier: Modifier = Modifier, tint: Color = ForestPalette.Ink) {
    Canvas(modifier.size(24.dp)) {
        val u = size.minDimension / 24f
        fun p(x:Float,y:Float) = Offset(x*u,y*u)
        val stroke = Stroke(1.7f*u,cap=StrokeCap.Round)
        fun line(x1:Float,y1:Float,x2:Float,y2:Float) = drawLine(tint,p(x1,y1),p(x2,y2),1.7f*u,StrokeCap.Round)
        fun path(vararg points:Pair<Float,Float>) = drawPath(Path().apply {
            points.forEachIndexed { i,(x,y) -> if(i==0) moveTo(x*u,y*u) else lineTo(x*u,y*u) }
        },tint,style=stroke)
        when(name) {
            "home" -> {
                path(3f to 10f,12f to 3f,21f to 10f)
                path(5f to 9f,5f to 21f,10f to 21f,10f to 14f,14f to 14f,14f to 21f,19f to 21f,19f to 9f)
            }
            "calendar" -> {
                drawRoundRect(tint,p(3f,5f),Size(18f*u,16f*u),CornerRadius(2f*u),style=stroke)
                line(3f,10f,21f,10f); line(8f,3f,8f,7f); line(16f,3f,16f,7f)
                drawCircle(tint,1.1f*u,p(8f,15f)); drawCircle(tint,1.1f*u,p(14f,15f))
            }
            "friends" -> {
                drawCircle(tint,3.2f*u,p(9f,7f),style=stroke)
                drawArc(tint,180f,180f,false,p(2f,12f),Size(14f*u,14f*u),style=stroke)
                drawArc(tint,-80f,160f,false,p(14f,4f),Size(5f*u,7f*u),style=stroke)
                drawArc(tint,-80f,85f,false,p(12f,13f),Size(10f*u,12f*u),style=stroke)
            }
            "camera" -> {
                drawRoundRect(tint,p(2f,7f),Size(20f*u,14f*u),CornerRadius(3f*u),style=stroke)
                path(7f to 7f,9f to 3f,15f to 3f,17f to 7f)
                drawCircle(tint,4f*u,p(12f,14f),style=stroke)
            }
            "heart", "heartFilled" -> drawPath(Path().apply {
                moveTo(12f*u,21f*u)
                cubicTo(9f*u,18f*u,2f*u,13f*u,2f*u,8f*u)
                cubicTo(2f*u,2f*u,9f*u,1f*u,12f*u,6f*u)
                cubicTo(15f*u,1f*u,22f*u,2f*u,22f*u,8f*u)
                cubicTo(22f*u,13f*u,15f*u,18f*u,12f*u,21f*u)
                close()
            }, tint, style = if (name == "heartFilled") Fill else stroke)
            "lock" -> {
                drawRoundRect(tint,p(5f,10f),Size(14f*u,11f*u),CornerRadius(2f*u),style=stroke)
                drawArc(tint,180f,180f,false,p(8f,2f),Size(8f*u,15f*u),style=stroke)
                line(12f,14f,12f,17f)
            }
            "check" -> path(4f to 12f,10f to 18f,21f to 5f)
            "close" -> { line(6f,6f,18f,18f); line(18f,6f,6f,18f) }
            "edit" -> { path(4f to 16f,16f to 4f,20f to 8f,8f to 20f,3f to 21f,4f to 16f); line(13f,7f,17f,11f) }
            "back" -> path(15f to 5f,8f to 12f,15f to 19f)
            "arrow" -> { line(4f,12f,20f,12f); path(14f to 6f,20f to 12f,14f to 18f) }
            "bell" -> {
                drawPath(Path().apply {
                    moveTo(5f*u,17f*u)
                    cubicTo(6.6f*u,15.6f*u,7f*u,13.4f*u,7f*u,10f*u)
                    cubicTo(7f*u,6.6f*u,9.2f*u,4.6f*u,12f*u,4.6f*u)
                    cubicTo(14.8f*u,4.6f*u,17f*u,6.6f*u,17f*u,10f*u)
                    cubicTo(17f*u,13.4f*u,17.4f*u,15.6f*u,19f*u,17f*u)
                    close()
                },tint,style=stroke)
                line(12f,2.6f,12f,4.6f)
                drawArc(tint,0f,180f,false,p(9.6f,16.6f),Size(4.8f*u,4.8f*u),style=stroke)
            }
            "scan" -> {
                path(3f to 8f,3f to 3f,8f to 3f); path(16f to 3f,21f to 3f,21f to 8f)
                path(21f to 16f,21f to 21f,16f to 21f); path(8f to 21f,3f to 21f,3f to 16f)
                drawCircle(tint,3f*u,p(12f,12f),style=stroke)
            }
            else -> drawCircle(tint,7f*u,center,style=stroke)
        }
    }
}

@Composable
fun ForestAvatar(nickname:String,modifier:Modifier=Modifier,size:Dp=40.dp) {
    Box(modifier.size(size).background(ForestPalette.Soft,CircleShape),contentAlignment=Alignment.Center) {
        Text(nickname.trim().take(1).ifEmpty { "Me" },color=ForestPalette.Green,
            fontSize=(size.value*.38f).sp,fontWeight=FontWeight.Bold)
    }
}

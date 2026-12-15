package com.golddrop.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

class GoldDropTouchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val transition = rememberInfiniteTransition(label = "goldDropTouch")
            val meet by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1500, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "phoneMeet"
            )
            val pulse by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(1000), RepeatMode.Reverse),
                label = "goldPulse"
            )
            LaunchedEffect(Unit) {
                delay(5000)
                finish()
            }
            MaterialTheme {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color(0xFF080B13)),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val radius = size.minDimension * (0.13f + pulse * 0.08f)
                        drawCircle(
                            color = Color(0xFFFFC45B).copy(alpha = 0.12f + pulse * 0.16f),
                            radius = radius,
                            center = center
                        )
                        drawCircle(
                            color = Color(0xFFFFC45B).copy(alpha = 0.45f),
                            radius = radius * 1.65f,
                            center = center,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text("GOLD DROP", color = Color(0xFFFFC45B), fontSize = 25.sp)
                        Spacer(Modifier.height(12.dp))
                        Text("CONNECTED", color = Color.White, fontSize = 14.sp, letterSpacing = 3.sp)
                        Spacer(Modifier.height(48.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            PhoneGlyph(
                                modifier = Modifier.offset { IntOffset((meet * 34f).roundToInt(), 0) },
                                tint = Color(0xFFFFD88A)
                            )
                            Spacer(Modifier.size(24.dp))
                            PhoneGlyph(
                                modifier = Modifier.offset { IntOffset((-meet * 34f).roundToInt(), 0) },
                                tint = Color(0xFFFFB93F)
                            )
                        }
                        Spacer(Modifier.height(42.dp))
                        Text("Your devices are connected", color = Color.White, fontSize = 17.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("Ready to share", color = Color(0xFFB7BAC4), fontSize = 13.sp)
                        Spacer(Modifier.height(28.dp))
                        TextButton(onClick = { finish() }) {
                            Text("CLOSE", color = Color(0xFFFFC45B))
                        }
                    }
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun PhoneGlyph(modifier: Modifier = Modifier, tint: Color) {
    Canvas(modifier = modifier.size(width = 72.dp, height = 124.dp)) {
        drawRoundRect(
            color = tint,
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(18.dp.toPx()),
            style = Stroke(width = 3.dp.toPx())
        )
        drawRoundRect(
            color = tint.copy(alpha = 0.18f),
            topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.12f, size.height * 0.10f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.76f, size.height * 0.78f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx())
        )
        drawCircle(
            color = tint,
            radius = 2.dp.toPx(),
            center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height * 0.94f)
        )
    }
}

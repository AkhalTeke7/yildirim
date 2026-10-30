package com.pricealert.dossier.alert

import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.ui.components.AmbientBackground
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.PriceAlertTheme
import com.pricealert.dossier.ui.theme.ThemeMode

class AlertAlarmActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PAIR = "extra_pair"
        const val EXTRA_TARGET = "extra_target"
        const val EXTRA_NOTE = "extra_note"
        const val EXTRA_CHART_IMAGE = "extra_chart_image"
        const val EXTRA_STOP = "extra_stop"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        if (intent.getBooleanExtra(EXTRA_STOP, false)) {
            AlarmPlayer.stop(applicationContext)
            finish()
            return
        }

        val pair = intent.getStringExtra(EXTRA_PAIR).orEmpty().ifBlank { "Yildirim alert" }
        val target = intent.getStringExtra(EXTRA_TARGET).orEmpty()
        val note = intent.getStringExtra(EXTRA_NOTE).orEmpty()
        val chartImage = intent.getStringExtra(EXTRA_CHART_IMAGE)
            ?.let { path -> runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull() }

        setContent {
            PriceAlertTheme(mode = ThemeMode.NIGHT) {
                AlarmScreen(pair, target, note, chartImage) {
                    AlarmPlayer.stop(applicationContext)
                    finish()
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_STOP, false)) {
            AlarmPlayer.stop(applicationContext)
            finish()
        }
    }
}

@androidx.compose.runtime.Composable
private fun AlarmScreen(
    pair: String,
    target: String,
    note: String,
    chartImage: androidx.compose.ui.graphics.ImageBitmap?,
    onStop: () -> Unit,
) {
    val palette = Dossier.colors
    val pulse = rememberInfiniteTransition(label = "alarm")
    val scale by pulse.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
        label = "pulse",
    )

    AmbientBackground {
        Column(
            Modifier.fillMaxSize().padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(108.dp)
                    .scale(scale)
                    .clip(RoundedCornerShape(28.dp))
                    .background(palette.red),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.NotificationsActive,
                    null,
                    tint = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier.size(54.dp),
                )
            }
            Spacer(Modifier.height(26.dp))
            MonoLabel("Target reached", palette.red)
            Spacer(Modifier.height(10.dp))
            Text(
                pair,
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.SemiBold,
                fontSize = 30.sp,
                color = palette.bone,
                textAlign = TextAlign.Center,
            )
            if (target.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    target,
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 18.sp,
                    color = palette.muted,
                )
            }
            chartImage?.let { image ->
                Spacer(Modifier.height(18.dp))
                Image(
                    bitmap = image,
                    contentDescription = "Rendered price chart at alert trigger",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth(0.94f).heightIn(max = 240.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            }
            if (note.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    note,
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 14.sp,
                    color = palette.muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(0.85f),
                )
            }
            Spacer(Modifier.height(36.dp))
            DossierButton(
                text = "Stop alarm",
                onClick = onStop,
                variant = com.pricealert.dossier.ui.components.ButtonVariant.RED,
                modifier = Modifier.fillMaxWidth(0.8f),
            )
        }
    }
}

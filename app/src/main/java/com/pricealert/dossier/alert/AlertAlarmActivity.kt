package com.pricealert.dossier.alert
import com.pricealert.dossier.ui.theme.corner

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.db.TriggeredEntity
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.PriceAlertTheme
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

internal fun formatAlarmNumber(raw: String): String {
    val clean = raw.trim()
    val match = Regex("""^(-?)(\d+)(\.\d+)?$""").matchEntire(clean) ?: return clean
    val sign = match.groupValues[1]
    val whole = match.groupValues[2].toLongOrNull() ?: return clean
    val fraction = match.groupValues[3]
    val grouped = DecimalFormat("#,###", DecimalFormatSymbols(Locale.US)).format(whole)
    return "$sign$grouped$fraction"
}

internal fun formatAlarmHeadline(target: String, source: String, state: String): String {
    val cleanTarget = target.trim()
    val formatted = formatAlarmNumber(cleanTarget)
    return when {
        source == "test" -> "test alarm · sound check"
        source == "time" -> if (cleanTarget.isNotBlank()) "scheduled · $cleanTarget" else "scheduled time alert"
        source == "bullish_mss_1m" -> "bullish 1m MSS · $formatted"
        source == "bearish_mss_1m" -> "bearish 1m MSS · $formatted"
        source == "bullish_mss_5m" -> "bullish 5m MSS · $formatted"
        source == "bearish_mss_5m" -> "bearish 5m MSS · $formatted"
        state == "up" && formatted.isNotBlank() -> "rose to $formatted"
        state == "down" && formatted.isNotBlank() -> "fell to $formatted"
        formatted.isNotBlank() -> "reached $formatted"
        else -> "target reached"
    }
}

private data class AlarmPayload(
    val pair: String,
    val target: String,
    val note: String,
    val source: String,
    val state: String,
    val chartImagePath: String?,
)

class AlertAlarmActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PAIR = "extra_pair"
        const val EXTRA_TARGET = "extra_target"
        const val EXTRA_NOTE = "extra_note"
        const val EXTRA_SOURCE = "extra_source"
        const val EXTRA_STATE = "extra_state"
        const val EXTRA_CHART_IMAGE = "extra_chart_image"
        const val EXTRA_STOP = "extra_stop"
        const val EXTRA_SNOOZE = "extra_snooze"
    }

    private var payloadState by mutableStateOf(
        AlarmPayload(
            pair = "Gold / USD",
            target = "",
            note = "",
            source = "",
            state = "",
            chartImagePath = null,
        )
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        if (handleActionIntent(intent)) return
        payloadState = readPayload(intent)

        setContent {
            val app = applicationContext as PriceAlertApp
            val settings by app.settings.settings.collectAsState(initial = AppSettings())
            PriceAlertTheme(
                mode = settings.themeMode,
                uiStyle = settings.uiStyle,
                customBackground = settings.themeBackground,
                customFilled = settings.themeFilled,
            ) {
                val payload = payloadState
                AlarmScreen(
                    pair = payload.pair,
                    subtitle = formatAlarmHeadline(payload.target, payload.source, payload.state),
                    note = payload.note.takeIf { it.isNotBlank() && payload.source != "test" }.orEmpty(),
                    onSnooze = {
                        AlarmPlayer.snooze(applicationContext, payload.toTriggeredEntity(), payload.state)
                        finish()
                    },
                    onDismiss = {
                        AlarmPlayer.stop(applicationContext)
                        finish()
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AlarmPlayer.onScreenResumed(applicationContext)
    }

    override fun onStop() {
        super.onStop()
        if (!isFinishing) {
            AlarmPlayer.onScreenStopped(applicationContext)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (handleActionIntent(intent)) return
        payloadState = readPayload(intent)
        AlarmPlayer.onScreenResumed(applicationContext)
    }

    private fun handleActionIntent(intent: Intent): Boolean {
        if (intent.getBooleanExtra(EXTRA_STOP, false)) {
            AlarmPlayer.stop(applicationContext)
            finish()
            return true
        }
        if (intent.getBooleanExtra(EXTRA_SNOOZE, false)) {
            val payload = readPayload(intent)
            AlarmPlayer.snooze(applicationContext, payload.toTriggeredEntity(), payload.state)
            finish()
            return true
        }
        return false
    }

    private fun readPayload(intent: Intent): AlarmPayload = AlarmPayload(
        pair = intent.getStringExtra(EXTRA_PAIR).orEmpty().ifBlank { "Yildirim alert" },
        target = intent.getStringExtra(EXTRA_TARGET).orEmpty(),
        note = intent.getStringExtra(EXTRA_NOTE).orEmpty(),
        source = intent.getStringExtra(EXTRA_SOURCE).orEmpty(),
        state = intent.getStringExtra(EXTRA_STATE).orEmpty(),
        chartImagePath = intent.getStringExtra(EXTRA_CHART_IMAGE),
    )

    private fun AlarmPayload.toTriggeredEntity(): TriggeredEntity = TriggeredEntity(
        id = "snoozed-${System.currentTimeMillis()}",
        pair = pair,
        target = target,
        note = note,
        channel = "Phone",
        source = source,
        triggeredAt = "",
        chartImagePath = chartImagePath,
    )
}

/** The alarm's own palette; Bento swaps every token for its tile voices. */
private data class AlarmColors(
    val bg: Color,
    val glowCore: Color,
    val glowMid: Color,
    val action: Color,
    val onAction: Color,
    val eyebrow: Color,
    val clock: Color,
    val cardBg: Color,
    val cardBorder: Color,
    val pair: Color,
    val subtitle: Color,
    val note: Color,
    val snoozeBg: Color,
    val snoozeBorder: Color,
)

private val ClassicAlarmColors = AlarmColors(
    bg = Color(0xFF0B0806),
    glowCore = Color(0xFF47230F),
    glowMid = Color(0xFF241208),
    action = Color(0xFFEF8345),
    onAction = Color(0xFF17100B),
    eyebrow = Color(0xFFCBB9A8),
    clock = Color(0xFFFBF9F6),
    cardBg = Color(0xE01D1815),
    cardBorder = Color(0x2CF5E6D8),
    pair = Color(0xFFF5F1EB),
    subtitle = Color(0xFFD6CCC2),
    note = Color(0xFFA89E94),
    snoozeBg = Color(0xFF282320),
    snoozeBorder = Color(0x22F5E6D8),
)

@Composable
private fun alarmColors(): AlarmColors {
    if (!Dossier.bentoMode) return ClassicAlarmColors
    val b = Dossier.bento
    return AlarmColors(
        bg = b.page,
        glowCore = b.violet,
        glowMid = b.plum,
        action = b.action,
        onAction = b.onAction,
        eyebrow = b.inkDim,
        clock = b.ink,
        cardBg = b.surface.copy(alpha = 0.88f),
        cardBorder = b.hairline,
        pair = b.ink,
        subtitle = b.inkSoft,
        note = b.inkDim,
        snoozeBg = b.surface2,
        snoozeBorder = b.hairline,
    )
}

@Composable
private fun AlarmScreen(
    pair: String,
    subtitle: String,
    note: String,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = alarmColors()
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            val remainder = 1_000L - (System.currentTimeMillis() % 1_000L)
            delay(remainder.coerceIn(200L, 1_000L))
            nowMillis = System.currentTimeMillis()
        }
    }
    val clockText = remember(nowMillis / 1_000L) {
        SimpleDateFormat("HH:mm", Locale.US).format(Date(nowMillis))
    }

    val transition = rememberInfiniteTransition(label = "yildirimAlarm")
    val badgeScale by transition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "badgeScale",
    )
    val ringWave by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ringWave",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg),
    ) {
        // Warm ambient radial glow centered on the alarm badge stage.
        Canvas(modifier = Modifier.fillMaxSize()) {
            val glowCenter = Offset(size.width * 0.5f, size.height * 0.46f)
            val glowRadius = size.minDimension * 0.88f
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to c.glowCore.copy(alpha = 0.82f),
                        0.42f to c.glowMid.copy(alpha = 0.65f),
                        0.78f to c.bg.copy(alpha = 0.95f),
                        1.0f to c.bg,
                    ),
                    center = glowCenter,
                    radius = glowRadius,
                ),
                radius = glowRadius,
                center = glowCenter,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(28.dp))

            Text(
                text = "YILDIRIM  ·  ALERT",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.Medium,
                fontSize = 11.5.sp,
                letterSpacing = 3.8.sp,
                color = c.eyebrow,
            )

            Spacer(Modifier.height(14.dp))

            Text(
                text = clockText,
                fontFamily = Dossier.fonts.inter,
                fontWeight = FontWeight.Bold,
                fontSize = 72.sp,
                letterSpacing = (-2).sp,
                color = c.clock,
            )

            // Central concentric ripple rings + orange Yildirim lightning disc.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val strokePx = 1.1.dp.toPx()
                    val baseRadii = floatArrayOf(
                        68.dp.toPx(),
                        104.dp.toPx(),
                        142.dp.toPx(),
                        182.dp.toPx(),
                    )
                    val baseAlphas = floatArrayOf(0.28f, 0.19f, 0.12f, 0.06f)
                    baseRadii.forEachIndexed { index, r ->
                        val drift = 1f + (ringWave * 0.035f * (index + 1) * 0.45f)
                        val alphaBoost = 1f + (ringWave * 0.18f)
                        drawCircle(
                            color = c.action.copy(alpha = (baseAlphas[index] * alphaBoost).coerceAtMost(0.42f)),
                            radius = r * drift,
                            center = center,
                            style = Stroke(width = strokePx),
                        )
                    }
                    // Soft inner halo right around the orange disc.
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                c.action.copy(alpha = 0.28f),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = 74.dp.toPx(),
                        ),
                        radius = 74.dp.toPx(),
                        center = center,
                    )
                }

                Box(
                    modifier = Modifier
                        .size(92.dp)
                        .scale(badgeScale)
                        .clip(CircleShape)
                        .background(c.action),
                    contentAlignment = Alignment.Center,
                ) {
                    LightningBoltGlyph(
                        color = c.onAction,
                        modifier = Modifier.size(46.dp),
                    )
                }
            }

            // Frosted alert summary card above the action pills.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(Dossier.corner(20.dp))
                    .background(c.cardBg)
                    .border(1.dp, c.cardBorder, Dossier.corner(20.dp))
                    .padding(horizontal = 22.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = pair,
                    fontFamily = Dossier.fonts.inter,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    color = c.pair,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.Normal,
                    fontSize = 15.sp,
                    color = c.subtitle,
                )
                if (note.isNotBlank()) {
                    Text(
                        text = note,
                        style = TextStyle(
                            fontFamily = Dossier.fonts.inter,
                            fontSize = 13.5.sp,
                            lineHeight = 19.sp,
                            color = c.note,
                            textDirection = TextDirection.Content,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // Side-by-side Snooze & Dismiss pill buttons.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .clip(Dossier.corner(999.dp))
                        .background(c.snoozeBg)
                        .border(1.dp, c.snoozeBorder, Dossier.corner(999.dp))
                        .clickable(onClick = onSnooze),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Snooze",
                        fontFamily = Dossier.fonts.inter,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = c.clock,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .clip(Dossier.corner(999.dp))
                        .background(c.action)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Dismiss",
                        fontFamily = Dossier.fonts.inter,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = c.onAction,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
        }
    }
}

/**
 * Yildirim's signature lightning bolt mark (`M60,24 L40,58 h11 l-5,26 l22,-36 h-11 z`
 * on a 108×108 viewport, centered at `(54, 54)`).
 */
@Composable
private fun LightningBoltGlyph(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 64f
        val sy = size.height / 64f
        fun px(x: Float) = (x - 22f) * sx
        fun py(y: Float) = (y - 22f) * sy
        val bolt = Path().apply {
            moveTo(px(60f), py(24f))
            lineTo(px(40f), py(58f))
            lineTo(px(51f), py(58f))
            lineTo(px(46f), py(84f))
            lineTo(px(68f), py(48f))
            lineTo(px(57f), py(48f))
            close()
        }
        drawPath(path = bolt, color = color)
    }
}

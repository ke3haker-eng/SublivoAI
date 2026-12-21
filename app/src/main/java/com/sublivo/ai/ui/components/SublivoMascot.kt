package com.sublivo.ai.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sublivo.ai.R
import com.sublivo.ai.data.model.MascotSkin

enum class MascotMood(
    @DrawableRes val drawableRes: Int,
    val defaultLineAr: String,
    val defaultLineEn: String
) {
    HAPPY(R.drawable.mascot_happy, "أهلاً! جاهز أفهم معك كل فيديو.", "Hi! Ready to understand every video."),
    LISTENING(R.drawable.mascot_listening, "أستمع بتركيز لصوت الفيديو...", "Listening closely to the audio..."),
    TRANSLATING(R.drawable.mascot_translating, "أترجم الآن بأفضل صياغة!", "Translating smoothly!"),
    SLEEPING(R.drawable.mascot_sleeping, "أخذ قسطاً من الراحة... اضغط لبدء الجلسة", "Resting... tap Start when ready"),
    ALERT(R.drawable.mascot_alert, "أحتاج حزمة لغة لأعمل أوفلاين!", "I need a language pack to work offline!")
}

/**
 * Interactive animated mascot with live audio-reactive halo glow (driven by dBFS),
 * selectable MascotSkin accent colors, mood crossfades, and tap-to-bounce feedback.
 */
@Composable
fun SublivoMascot(
    mood: MascotMood,
    size: Dp = 96.dp,
    isArabic: Boolean = true,
    showBubble: Boolean = false,
    bubbleText: String? = null,
    audioLevelDbfs: Float = -96f,
    skin: MascotSkin = MascotSkin.TEAL,
    onTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var tapCount by remember { mutableIntStateOf(0) }
    val tapScale by animateFloatAsState(
        targetValue = if (tapCount % 2 == 1) 1.12f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "mascotTapScale"
    )

    val normAudio = ((audioLevelDbfs + 70f) / 70f).coerceIn(0f, 1f)
    val glowAlpha by animateFloatAsState(
        targetValue = (0.12f + normAudio * 0.55f).coerceIn(0.12f, 0.68f),
        animationSpec = tween(120),
        label = "mascotGlowAlpha"
    )
    val audioBoostScale by animateFloatAsState(
        targetValue = 1.0f + normAudio * 0.08f,
        animationSpec = tween(120),
        label = "mascotAudioScale"
    )

    val accentColor = Color(skin.glowColorHex.toInt())

    val infinite = rememberInfiniteTransition(label = "mascotIdle")
    val bobOffset by infinite.animateFloat(
        initialValue = -4f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (mood) {
                    MascotMood.LISTENING -> 650
                    MascotMood.TRANSLATING -> 900
                    MascotMood.SLEEPING -> 2200
                    else -> 1400
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "mascotBob"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (showBubble) {
            val text = bubbleText ?: if (isArabic) mood.defaultLineAr else mood.defaultLineEn
            Box(
                modifier = Modifier
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    translationY = bobOffset
                    scaleX = audioBoostScale * tapScale
                    scaleY = audioBoostScale * tapScale
                }
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(accentColor.copy(alpha = glowAlpha), Color.Transparent)
                    ),
                    shape = CircleShape
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    tapCount++
                    onTap?.invoke()
                },
            contentAlignment = Alignment.Center
        ) {
            Crossfade(targetState = mood, animationSpec = tween(260), label = "mascotMoodCrossfade") { m ->
                Image(
                    painter = painterResource(id = m.drawableRes),
                    contentDescription = if (isArabic) m.defaultLineAr else m.defaultLineEn,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(size)
                )
            }
        }
    }
}

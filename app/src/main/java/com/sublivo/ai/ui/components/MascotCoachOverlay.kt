package com.sublivo.ai.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.sublivo.ai.data.model.MascotSkin
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private data class RoamingGuideStep(
    val mood: MascotMood,
    val titleAr: String,
    val descAr: String,
    val titleEn: String,
    val descEn: String,
    // Normalized mascot hover coordinates on screen (0f..1f)
    val mascotX: Float,
    val mascotY: Float,
    // Optional spotlight ring target (e.g. bottom nav tab or Home card)
    val spotX: Float? = null,
    val spotY: Float? = null,
    val spotRadiusDp: Float = 38f
)

private val roamingSteps = listOf(
    RoamingGuideStep(
        mood = MascotMood.WELCOME,
        titleAr = "أهلاً بك في سوبليفو AI!",
        descAr = "أنا مساعدك العائم فوق يوتيوب والفيديوهات. تعال أطير معك في جولة سريعة أريك فيها أهم الأماكن!",
        titleEn = "Welcome to Sublivo AI!",
        descEn = "I'm your floating subtitle buddy. Let me fly around and show you the key spots!",
        mascotX = 0.50f,
        mascotY = 0.27f
    ),
    RoamingGuideStep(
        mood = MascotMood.POINTING,
        titleAr = "تبديل اللغة وكشفها تلقائياً",
        descAr = "من بطاقة (اتجاه الترجمة) هنا تقدر تختار العربية أو الإنجليزية أو كشف تلقائي، وتعكس الاتجاه بضغطة واحدة!",
        titleEn = "Switch & Auto-Detect Languages",
        descEn = "Tap the Languages card here to pick Arabic, English, or Auto-Detect — and swap instantly!",
        mascotX = 0.72f,
        mascotY = 0.42f,
        spotX = 0.72f,
        spotY = 0.49f,
        spotRadiusDp = 50f
    ),
    RoamingGuideStep(
        mood = MascotMood.LISTENING,
        titleAr = "تبويب (مباشر) فوق يوتيوب",
        descAr = "اضغط هنا لاختيار صوت التطبيقات أو المايك البديل، وإظهار الشخصية العائمة فوق أي تطبيق!",
        titleEn = "Live Subtitles Tab",
        descEn = "Tap here to pick App Audio or Mic Fallback and launch the floating overlay over any app!",
        mascotX = 0.70f,
        mascotY = 0.78f,
        spotX = 0.70f,
        spotY = 0.94f,
        spotRadiusDp = 36f
    ),
    RoamingGuideStep(
        mood = MascotMood.ALERT,
        titleAr = "تبويب (الحزم) للترجمة أوفلاين",
        descAr = "نزّل حزم اللغات مرة واحدة من هنا لتعمل الترجمة بسرعة فائقة وبدون الحاجة للإنترنت.",
        titleEn = "Offline Language Packs",
        descEn = "Download language packs once here for fast offline translation anytime.",
        mascotX = 0.30f,
        mascotY = 0.78f,
        spotX = 0.30f,
        spotY = 0.94f,
        spotRadiusDp = 36f
    ),
    RoamingGuideStep(
        mood = MascotMood.CELEBRATING,
        titleAr = "الإعدادات وتخصيص شخصيتك!",
        descAr = "من هنا غيّر حجمي، هالتي، حركتي، وعدد أسطر الترجمة كما تحب. أنت جاهز تماماً الآن!",
        titleEn = "Customize Me & You're Ready!",
        descEn = "Change my size, aura, animations, and subtitle lines right here. Enjoy!",
        mascotX = 0.12f,
        mascotY = 0.78f,
        spotX = 0.10f,
        spotY = 0.94f,
        spotRadiusDp = 36f
    )
)

/**
 * Free-floating interactive mascot coach overlay: instead of trapping the mascot in a card,
 * it smoothly flies and glides across the real app interface with pulsing spotlight rings,
 * velocity tilt, continuous hovering bob, and tap-to-hop joy reactions.
 */
@Composable
fun MascotCoachOverlay(
    isArabic: Boolean,
    skin: MascotSkin,
    onFinish: () -> Unit
) {
    var stepIndex by remember { mutableIntStateOf(0) }
    var tapHopTrigger by remember { mutableFloatStateOf(0f) }
    val step = roamingSteps[stepIndex]
    val glowColor = Color(skin.glowColorHex.toInt())
    val density = LocalDensity.current

    // Smooth flight coordinates across the screen
    val animX by animateFloatAsState(
        targetValue = step.mascotX,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = Spring.StiffnessVeryLow),
        label = "roamX"
    )
    val animY by animateFloatAsState(
        targetValue = step.mascotY,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessVeryLow),
        label = "roamY"
    )

    // Subtle flight tilt in the direction the mascot is flying
    val targetTilt = ((step.mascotX - animX) * 48f).coerceIn(-16f, 16f)
    val animTilt by animateFloatAsState(
        targetValue = targetTilt,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "roamTilt"
    )

    // Joyful hop reaction when tapped
    val hopOffset by animateFloatAsState(
        targetValue = tapHopTrigger,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
        label = "hop"
    )
    LaunchedEffect(tapHopTrigger) {
        if (tapHopTrigger < 0f) {
            delay(180)
            tapHopTrigger = 0f
        }
    }

    // Continuous gentle floating bob + breathing halo pulse
    val infinite = rememberInfiniteTransition(label = "roamFloat")
    val bobY by infinite.animateFloat(
        initialValue = -7f,
        targetValue = 7f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bobY"
    )
    val pulseRadius by infinite.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
    ) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val mascotSizeDp = 108.dp
        val mascotSizePx = with(density) { mascotSizeDp.toPx() }

        // Pulsing target spotlight ring pointing at the actual UI landmark
        if (step.spotX != null && step.spotY != null) {
            val animSpotX by animateFloatAsState(
                targetValue = step.spotX,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessLow),
                label = "spotX"
            )
            val animSpotY by animateFloatAsState(
                targetValue = step.spotY,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessLow),
                label = "spotY"
            )
            val spotRadiusPx = with(density) { step.spotRadiusDp.dp.toPx() }

            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = animSpotX * wPx
                val cy = animSpotY * hPx
                drawCircle(
                    color = glowColor.copy(alpha = 0.16f),
                    radius = spotRadiusPx * pulseRadius,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = glowColor.copy(alpha = 0.85f),
                    radius = spotRadiusPx,
                    center = Offset(cx, cy),
                    style = Stroke(width = 3.dp.toPx())
                )
            }
        }

        // Soft glowing aura behind the free-floating mascot + the mascot itself (NO CARD!)
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        x = (animX * wPx - mascotSizePx / 2f).roundToInt(),
                        y = (animY * hPx - mascotSizePx / 2f + bobY + hopOffset).roundToInt()
                    )
                }
                .size(mascotSizeDp)
                .graphicsLayer {
                    rotationZ = animTilt
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    tapHopTrigger = -32f
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .background(glowColor.copy(alpha = 0.18f), CircleShape)
            )
            SublivoMascot(
                mood = step.mood,
                size = mascotSizeDp,
                isArabic = isArabic,
                showBubble = false,
                skin = skin
            )
        }

        // Sleek floating speech-bubble pill anchored cleanly away from the mascot
        val placeBubbleAtTop = step.mascotY > 0.62f
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 48.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                modifier = Modifier
                    .align(if (placeBubbleAtTop) Alignment.Center else Alignment.BottomCenter)
                    .padding(bottom = if (placeBubbleAtTop) 0.dp else 44.dp)
                    .fillMaxWidth()
                    .shadow(16.dp, RoundedCornerShape(22.dp))
                    .border(1.5.dp, glowColor.copy(alpha = 0.72f), RoundedCornerShape(22.dp))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (isArabic) step.titleAr else step.titleEn,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = glowColor,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (isArabic) step.descAr else step.descEn,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "\u2066${stepIndex + 1} / ${roamingSteps.size}\u2069",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onFinish,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isArabic) "تخطّي" else "Skip")
                        }
                        Button(
                            onClick = {
                                if (stepIndex < roamingSteps.lastIndex) stepIndex++
                                else onFinish()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                if (stepIndex < roamingSteps.lastIndex) {
                                    if (isArabic) "التالي" else "Next"
                                } else {
                                    if (isArabic) "ابدأ الآن!" else "Let's Go!"
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

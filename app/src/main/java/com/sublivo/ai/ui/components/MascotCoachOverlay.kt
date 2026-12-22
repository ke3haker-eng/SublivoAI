package com.sublivo.ai.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.sublivo.ai.data.model.MascotSkin
import kotlin.math.roundToInt

private data class GuideStep(
    val mood: MascotMood,
    val titleAr: String,
    val descAr: String,
    val titleEn: String,
    val descEn: String,
    val xBias: Float,
    val yBias: Float
)

private val guideSteps = listOf(
    GuideStep(
        mood = MascotMood.WELCOME,
        titleAr = "أهلاً بك في سوبليفو AI!",
        descAr = "أنا مساعدك الذكي للترجمة الفورية فوق يوتيوب والفيديوهات. تعال نعمل جولة سريعة في 10 ثوانٍ!",
        titleEn = "Welcome to Sublivo AI!",
        descEn = "I'm your floating subtitle buddy. Let's take a quick 10-second tour!",
        xBias = 0.0f,
        yBias = 0.0f
    ),
    GuideStep(
        mood = MascotMood.POINTING,
        titleAr = "الخطوة 1: الترجمة المباشرة",
        descAr = "من تبويب (مباشر) اختر صوت التطبيقات أو الميكروفون البديل، ثم اضغط إظهار العائمة وبدء الاستماع.",
        titleEn = "Step 1: Live Subtitles",
        descEn = "Open Live, pick App Audio or Mic Fallback, then toggle the floating overlay.",
        xBias = -0.10f,
        yBias = 0.14f
    ),
    GuideStep(
        mood = MascotMood.ALERT,
        titleAr = "الخطوة 2: تنزيل حزم اللغات",
        descAr = "من تبويب (الحزم) نزّل اللغة الإنجليزية والعربية مرة واحدة لتعمل الترجمة أوفلاين بسرعة وبدون إنترنت.",
        titleEn = "Step 2: Offline Language Packs",
        descEn = "Download English & Arabic once inside Packs for fast offline translation.",
        xBias = 0.10f,
        yBias = 0.14f
    ),
    GuideStep(
        mood = MascotMood.CELEBRATING,
        titleAr = "أنت جاهز تماماً!",
        descAr = "يمكنك تخصيص الخط والألوان من (الإعدادات) أو إضافة الودجت للشاشة الرئيسية. مشاهدة ممتعة!",
        titleEn = "You're all set!",
        descEn = "Customize fonts/colors in Settings or add the home-screen widget. Enjoy!",
        xBias = 0.0f,
        yBias = -0.02f
    )
)

/**
 * Animated interactive mascot coach overlay where the character glides smoothly
 * across the screen explaining key app features step by step.
 */
@Composable
fun MascotCoachOverlay(
    isArabic: Boolean,
    skin: MascotSkin,
    onFinish: () -> Unit
) {
    var stepIndex by remember { mutableIntStateOf(0) }
    val step = guideSteps[stepIndex]

    val animatedBiasY by animateFloatAsState(
        targetValue = step.yBias,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow),
        label = "coachY"
    )
    val animatedBiasX by animateFloatAsState(
        targetValue = step.xBias,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow),
        label = "coachX"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(20.dp)
    ) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset {
                    IntOffset(
                        x = (animatedBiasX * wPx * 0.45f).roundToInt(),
                        y = (animatedBiasY * hPx * 0.45f).roundToInt()
                    )
                }
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.5.dp, Color(skin.glowColorHex.toInt()).copy(alpha = 0.65f), RoundedCornerShape(24.dp))
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    SublivoMascot(
                        mood = step.mood,
                        size = 128.dp,
                        isArabic = isArabic,
                        showBubble = false,
                        skin = skin
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (isArabic) step.titleAr else step.titleEn,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (isArabic) step.descAr else step.descEn,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "\u2066${stepIndex + 1} / ${guideSteps.size}\u2069",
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
                                if (stepIndex < guideSteps.lastIndex) stepIndex++
                                else onFinish()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                if (stepIndex < guideSteps.lastIndex) {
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

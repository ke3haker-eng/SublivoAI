package com.sublivo.ai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sublivo.ai.data.model.SubtitleDisplayMode
import com.sublivo.ai.data.model.SubtitleStyle

@Composable
fun SubtitlePreviewCard(
    style: SubtitleStyle,
    translatedSample: String = "أهلاً بك في سوبليفو AI — افهم كل فيديو بسهولة.",
    originalSample: String = "Welcome to Sublivo AI — Understand every video.",
    modifier: Modifier = Modifier
) {
    val bgColor = Color(style.backgroundColorHex.toInt()).copy(alpha = style.backgroundOpacity.coerceIn(0f, 1f))
    val shape = RoundedCornerShape(style.cornerRadiusDp.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF060911))
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(style.widthFraction.coerceIn(0.6f, 1f))
                .clip(shape)
                .background(bgColor)
                .border(1.dp, Color(0x3300D4AA), shape)
                .padding(style.paddingDp.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (style.displayMode != SubtitleDisplayMode.ORIGINAL_ONLY) {
                Text(
                    text = translatedSample,
                    color = Color(style.textColorHex.toInt()),
                    fontSize = style.fontSizeSp.sp,
                    fontWeight = if (style.isBold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (style.isItalic) FontStyle.Italic else FontStyle.Normal,
                    lineHeight = (style.fontSizeSp * style.lineSpacingMultiplier).sp,
                    maxLines = style.maxLines,
                    textAlign = TextAlign.Center
                )
            }
            if (style.displayMode != SubtitleDisplayMode.TRANSLATION_ONLY) {
                Text(
                    text = originalSample,
                    color = Color(style.originalTextColorHex.toInt()),
                    fontSize = style.originalFontSizeSp.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = if (style.displayMode == SubtitleDisplayMode.BILINGUAL) 4.dp else 0.dp)
                )
            }
        }
    }
}

package com.sublivo.ai.overlay

import androidx.compose.runtime.Immutable
import com.sublivo.ai.data.model.MascotSettings
import com.sublivo.ai.data.model.MascotSkin
import com.sublivo.ai.data.model.SubtitleCue
import com.sublivo.ai.data.model.SubtitleStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Immutable
data class OverlayState(
    val isVisible: Boolean = false,
    val isMinimized: Boolean = false,
    val isLocked: Boolean = false,
    val isTouchThrough: Boolean = false,
    val isSubtitleHidden: Boolean = false,
    val currentCue: SubtitleCue? = null,
    val statusNotice: String? = null,
    val bubbleTip: String? = null,
    val bubbleTipSeq: Long = 0L,
    val mascotSkin: MascotSkin = MascotSkin.TEAL,
    val mascotSettings: MascotSettings = MascotSettings(),
    val savedX: Int? = null,
    val savedY: Int? = null,
    val style: SubtitleStyle = SubtitleStyle()
)

@Singleton
class OverlayController @Inject constructor() {
    private val _state = MutableStateFlow(OverlayState())
    val state: StateFlow<OverlayState> = _state.asStateFlow()

    fun setVisible(visible: Boolean) { _state.value = _state.value.copy(isVisible = visible) }
    fun toggleMinimized() { _state.value = _state.value.copy(isMinimized = !_state.value.isMinimized) }
    fun toggleLocked() { _state.value = _state.value.copy(isLocked = !_state.value.isLocked) }
    fun toggleTouchThrough() { _state.value = _state.value.copy(isTouchThrough = !_state.value.isTouchThrough) }
    fun toggleSubtitleHidden() { _state.value = _state.value.copy(isSubtitleHidden = !_state.value.isSubtitleHidden) }
    fun updateCue(cue: SubtitleCue?) { _state.value = _state.value.copy(currentCue = cue) }
    fun updateNotice(notice: String?) { _state.value = _state.value.copy(statusNotice = notice) }
    fun showBubbleTip(message: String) {
        if (message.isBlank()) return
        val nextSeq = _state.value.bubbleTipSeq + 1L
        _state.value = _state.value.copy(bubbleTip = message.trim(), bubbleTipSeq = nextSeq)
    }
    fun clearBubbleTip() { _state.value = _state.value.copy(bubbleTip = null) }
    fun updateStyle(style: SubtitleStyle) { _state.value = _state.value.copy(style = style) }
    fun updateMascotSettings(settings: MascotSettings) { _state.value = _state.value.copy(mascotSettings = settings) }
    fun updateMascotSkin(skin: MascotSkin) { _state.value = _state.value.copy(mascotSkin = skin) }
}

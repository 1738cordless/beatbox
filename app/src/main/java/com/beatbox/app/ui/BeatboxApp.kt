package com.beatbox.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Root shell: top bar, the active screen, the hint bar, then overlays and the
 * toast banner on top of everything. All state comes from the ViewModel flows;
 * audio owns time, the UI only observes playhead / bar / levels.
 */
@Composable
fun BeatboxApp(vm: BeatboxViewModel) {
    val state by vm.state.collectAsState()
    val playhead by vm.playhead.collectAsState()
    val bar by vm.bar.collectAsState()
    val levels by vm.levels.collectAsState()

    Box(Modifier.fillMaxSize().background(Palette.Graphite)) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            TopBar(state, playhead, bar)
            Spacer(Modifier.height(4.dp))

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (state.screen) {
                    Screen.BEAT -> BeatScreen(state, playhead)
                    Screen.PADS -> PadsScreen(state)
                    Screen.SOUND -> SoundScreen(state)
                    Screen.PIANO -> PianoScreen(state, playhead)
                    Screen.SONG -> SongScreen(state, playhead, bar)
                    Screen.MIXER -> MixerScreen(state, levels)
                    Screen.KIT -> KitScreen(state)
                }
                // Screens stay visible but obviously non-interactive until audio is ready.
                EngineGate(state.engine)
            }

            Spacer(Modifier.height(4.dp))
            HintBar(state)
        }

        state.overlay?.let { overlay ->
            OverlayHost(overlay, state)
        }

        // Toast sits above the hint bar and on top of any overlay.
        state.toast?.let { message ->
            ToastBanner(message, Modifier.align(Alignment.BottomCenter))
        }
    }
}

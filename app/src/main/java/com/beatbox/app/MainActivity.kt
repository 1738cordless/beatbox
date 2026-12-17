package com.beatbox.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.beatbox.app.audio.WavDecodeException
import com.beatbox.app.audio.WavDecoder
import com.beatbox.app.input.ButtonEvent
import com.beatbox.app.input.ControllerMapper
import com.beatbox.app.ui.BeatboxApp
import com.beatbox.app.ui.BeatboxTheme
import com.beatbox.app.ui.BeatboxViewModel
import com.beatbox.app.ui.UiEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.IOException

class MainActivity : ComponentActivity() {
    // Explicit factory: always hands the ViewModel this Activity's Application
    // (AndroidViewModelFactory's cached singleton can be stale after process-level reuse).
    private val vm: BeatboxViewModel by viewModels {
        object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                BeatboxViewModel(application) as T
        }
    }
    private val mapper = ControllerMapper()
    private val bus = ArrayList<ButtonEvent>(8)

    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importUri(uri)
    }

    private val folderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (_: Exception) {
            }
            vm.onFolderChosen(uri)
        } else {
            vm.onFolderPickerCancelled()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent {
            BeatboxTheme {
                LaunchedEffect(Unit) {
                    vm.events.collect { ev ->
                        when (ev) {
                            is UiEvent.ImportRequest -> try {
                                importLauncher.launch(arrayOf("audio/wav", "audio/x-wav", "audio/*"))
                            } catch (_: Exception) {
                                vm.importWavFileError("No file picker is available on this device")
                            }
                            is UiEvent.ChooseFolderRequest -> try {
                                folderLauncher.launch(null)
                            } catch (_: Exception) {
                                vm.onFolderPickerCancelled()
                            }
                        }
                    }
                }
                BeatboxApp(vm)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        mapper.reset()
        vm.onActivityStart()
    }

    override fun onStop() {
        super.onStop()
        mapper.reset()
        vm.onActivityStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) {
            mapper.reset()
            vm.onFocusLost()
        }
    }

    /**
     * All controller keys go through here before the view hierarchy, so an
     * action can never fire twice (once in this dispatcher and once in a
     * focused Compose element).
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        bus.clear()
        val consumed = mapper.onKey(
            event.keyCode,
            event.action == KeyEvent.ACTION_DOWN,
            event.repeatCount > 0,
            event.eventTime,
            bus,
        )
        if (consumed) {
            dispatchToViewModel()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * Handles controllers that report the D-pad as hat axes and L2/R2 as
     * analog triggers. Sticks are deliberately ignored for now.
     */
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val src = event.source
        val gamepad = (src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        if (!gamepad) return super.dispatchGenericMotionEvent(event)

        bus.clear()
        var consumed = false
        for (axis in TRACKED_AXES) {
            if (mapper.onAxis(axis, event.getAxisValue(axis), event.eventTime, bus)) consumed = true
        }
        if (bus.isNotEmpty()) dispatchToViewModel()
        return consumed || super.dispatchGenericMotionEvent(event)
    }

    private fun dispatchToViewModel() {
        for (i in bus.indices) {
            val e = bus[i]
            vm.onButton(e.button, e.pressed, e.repeat, e.timeNanos)
        }
    }

    private fun importUri(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                var name = "Imported sound"
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) c.getString(idx)?.let { name = it }
                    }
                }
                val bytes = contentResolver.openInputStream(uri)?.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(64 * 1024)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > WavDecoder.MAX_FILE_BYTES) {
                            throw WavDecodeException("File is larger than 40 MB")
                        }
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                } ?: throw IOException("Could not open the file")
                vm.importWavFile(name, bytes)
            } catch (e: WavDecodeException) {
                vm.importWavFileError(e.message ?: "That file can't be used")
            } catch (e: Exception) {
                vm.importWavFileError("The file could not be read from storage")
            }
        }
    }

    companion object {
        private val TRACKED_AXES = intArrayOf(
            ControllerMapper.AXIS_HAT_X,
            ControllerMapper.AXIS_HAT_Y,
            ControllerMapper.AXIS_BRAKE,
            ControllerMapper.AXIS_GAS,
        )
    }
}

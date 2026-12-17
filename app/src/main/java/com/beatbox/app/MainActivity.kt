package com.beatbox.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.beatbox.app.audio.KitZip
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

    // Left-stick repeat: the OS sends axis values on change only, so a held stick
    // is turned into repeat events here (same cadence as a keyboard's key repeat).
    private val stickHandler = Handler(Looper.getMainLooper())
    private var stickRepeating = false
    private val stickRepeatRunnable = object : Runnable {
        override fun run() {
            bus.clear()
            if (mapper.stickRepeat(SystemClock.uptimeMillis(), bus)) dispatchToViewModel()
            if (mapper.hasStickDirection() && !isFinishing && !isDestroyed) {
                stickHandler.postDelayed(this, STICK_REPEAT_MS)
            } else {
                stickRepeating = false
            }
        }
    }

    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) importUris(uris)
    }

    private val kitZipLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) importKitUris(uris)
    }

    private val kitsFolderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            vm.onKitsFolderChosen(uri)
        } else {
            vm.onKitsFolderPickerCancelled()
        }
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
        // The handheld's dedicated Back button (and predictive-back gesture) opens
        // the project menu; it never closes the app. The controller's B key stays
        // "cancel / back to Beat".
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                vm.onSystemBack()
            }
        })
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
                            is UiEvent.ImportKitRequest -> try {
                                kitZipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*"))
                            } catch (_: Exception) {
                                vm.importKitFileError("No file picker is available on this device")
                            }
                            is UiEvent.ChooseKitsFolderRequest -> try {
                                kitsFolderLauncher.launch(null)
                            } catch (_: Exception) {
                                vm.onKitsFolderPickerCancelled()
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
        stopStickRepeat()
        vm.onActivityStart()
    }

    override fun onStop() {
        super.onStop()
        mapper.reset()
        stopStickRepeat()
        vm.onActivityStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) {
            mapper.reset()
            stopStickRepeat()
            vm.onFocusLost()
        }
    }

    override fun onDestroy() {
        stopStickRepeat()
        super.onDestroy()
    }

    /**
     * All controller keys go through here before the view hierarchy, so an
     * action can never fire twice (once in this dispatcher and once in a
     * focused Compose element). The hardware Back key is handled here too and
     * routed to the project menu.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) vm.onSystemBack()
            return true
        }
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
     * Handles controllers that report the D-pad as hat axes, L2/R2 as analog
     * triggers and the left stick as X/Y axes.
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
        if (mapper.hasStickDirection()) {
            if (!stickRepeating) {
                stickRepeating = true
                stickHandler.removeCallbacks(stickRepeatRunnable)
                stickHandler.postDelayed(stickRepeatRunnable, STICK_REPEAT_DELAY_MS)
            }
        } else {
            stopStickRepeat()
        }
        return consumed || super.dispatchGenericMotionEvent(event)
    }

    private fun stopStickRepeat() {
        stickRepeating = false
        stickHandler.removeCallbacks(stickRepeatRunnable)
    }

    private fun dispatchToViewModel() {
        for (i in bus.indices) {
            val e = bus[i]
            vm.onButton(e.button, e.pressed, e.repeat, e.timeNanos)
        }
    }

    private fun importUris(uris: List<Uri>) {
        lifecycleScope.launch(Dispatchers.IO) {
            val files = ArrayList<Pair<String, ByteArray>>()
            val failures = ArrayList<String>()
            var overflow = 0
            for (uri in uris) {
                if (files.size >= MAX_IMPORT_FILES) {
                    overflow++
                    continue
                }
                var name = "Imported sound"
                try {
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
                                throw WavDecodeException("larger than 40 MB")
                            }
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    } ?: throw IOException("Could not open the file")
                    files.add(name to bytes)
                } catch (e: WavDecodeException) {
                    failures.add("$name: ${e.message ?: "too large"}")
                } catch (e: Exception) {
                    failures.add("$name: could not be read")
                }
            }
            if (overflow > 0) failures.add("$overflow more file${if (overflow == 1) "" else "s"} skipped (limit $MAX_IMPORT_FILES at once)")
            vm.importWavFiles(files, failures)
        }
    }

    private fun importKitUris(uris: List<Uri>) {
        lifecycleScope.launch(Dispatchers.IO) {
            val files = ArrayList<Pair<String, ByteArray>>()
            val failures = ArrayList<String>()
            var overflow = 0
            for (uri in uris) {
                if (files.size >= MAX_KIT_ZIPS) {
                    overflow++
                    continue
                }
                var name = "kit.zip"
                try {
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
                            if (total > KitZip.MAX_ZIP_BYTES) throw IOException("larger than 48 MB")
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    } ?: throw IOException("Could not open the file")
                    files.add(name to bytes)
                } catch (e: Exception) {
                    failures.add("$name — ${e.message ?: "could not be read"}")
                }
            }
            if (overflow > 0) failures.add("$overflow more file${if (overflow == 1) "" else "s"} skipped (limit $MAX_KIT_ZIPS at once)")
            vm.importKitZipFiles(files, failures)
        }
    }

    companion object {
        private const val MAX_IMPORT_FILES = 24
        private const val MAX_KIT_ZIPS = 12
        private const val STICK_REPEAT_DELAY_MS = 380L
        private const val STICK_REPEAT_MS = 110L

        private val TRACKED_AXES = intArrayOf(
            ControllerMapper.AXIS_X,
            ControllerMapper.AXIS_Y,
            ControllerMapper.AXIS_HAT_X,
            ControllerMapper.AXIS_HAT_Y,
            ControllerMapper.AXIS_BRAKE,
            ControllerMapper.AXIS_GAS,
        )
    }
}

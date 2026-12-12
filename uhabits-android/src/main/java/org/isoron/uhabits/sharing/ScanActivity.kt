/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.sharing

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import org.isoron.uhabits.BuildConfig
import org.isoron.uhabits.R
import org.isoron.uhabits.core.sharing.FriendLinks
import org.isoron.uhabits.core.sharing.FriendsException
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.Tone
import org.isoron.uhabits.sharing.ui.margins
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Scans a friend code with a live preview (#348) and returns its text. The
 * camera is only asked for here; without it, a picture of the code can be
 * picked. Frames are decoded in memory and never stored.
 */
class ScanActivity : FriendsScreenActivity() {

    private enum class Camera { ASKING, ON, DENIED, MISSING }

    private var camera = Camera.ASKING
    private var message: String? = null
    private var done = false
    private var preview: PreviewView? = null
    private lateinit var analyzer: ExecutorService

    private val askForCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else show(Camera.DENIED)
    }

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val text = readQrCode(this, uri)
            if (text == null) showMessage(getString(R.string.fc_no_qr)) else onText(text)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        analyzer = Executors.newSingleThreadExecutor()
        when {
            !packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) -> show(Camera.MISSING)
            hasPermission() -> startCamera()
            else -> {
                render()
                if (savedInstanceState == null) askForCamera.launch(Manifest.permission.CAMERA)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Allowed in the system settings in the meantime.
        if (camera != Camera.ON && camera != Camera.MISSING && hasPermission()) startCamera()
    }

    override fun onDestroy() {
        analyzer.shutdown()
        super.onDestroy()
    }

    private fun hasPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun show(state: Camera) {
        camera = state
        render()
    }

    private fun showMessage(text: String) {
        if (message == text) return
        message = text
        render()
    }

    private fun render() {
        val body = mutableListOf<View>()
        message?.let { body.add(ui.banner(Tone.DANGER, null, it)) }
        val footer = mutableListOf<View>(
            ui.button(getString(R.string.friends_pick_picture), ButtonKind.SECONDARY) { pickImage.launch("image/*") }
        )
        when (camera) {
            Camera.ON -> {
                preview?.let {
                    (it.parent as? android.view.ViewGroup)?.removeView(it)
                    body.add(it)
                }
                body.add(ui.paragraph(getString(R.string.friends_scan_hint), muted = true, center = true))
            }
            Camera.ASKING -> body.add(ui.paragraph(getString(R.string.friends_scan_hint), muted = true, center = true))
            Camera.DENIED, Camera.MISSING -> {
                val title = if (camera == Camera.DENIED) R.string.friends_no_camera_access else R.string.fc_no_camera
                body.add(ui.hero("📷", getString(title), getString(R.string.friends_no_camera_text)))
                // Back to the first step, where a link can be pasted.
                footer.add(ui.button(getString(R.string.friends_paste_link), ButtonKind.TEXT) { finish() })
            }
        }
        show(body = body, footerViews = footer, title = getString(R.string.friends_scan_code))
    }

    private fun startCamera() {
        val view = PreviewView(this)
        view.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        view.contentDescription = getString(R.string.friends_camera_preview)
        view.background = ui.rounded(android.graphics.Color.BLACK, 20)
        view.clipToOutline = true
        view.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ui.dp(PREVIEW_HEIGHT))
        view.margins(bottom = 12)
        preview = view
        show(Camera.ON)

        val pending = ProcessCameraProvider.getInstance(this)
        pending.addListener(
            {
                if (isDestroyed) return@addListener
                try {
                    bind(pending.get(), view)
                } catch (e: Exception) {
                    // No camera that can be used, e.g. taken by another app or blocked by the system.
                    android.util.Log.w("ScanActivity", "Starting the camera failed", e)
                    preview = null
                    show(Camera.MISSING)
                }
            },
            ContextCompat.getMainExecutor(this)
        )
    }

    private fun bind(provider: ProcessCameraProvider, view: PreviewView) {
        val selector = if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
            CameraSelector.DEFAULT_BACK_CAMERA
        } else {
            CameraSelector.DEFAULT_FRONT_CAMERA
        }
        val shown = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        analysis.setAnalyzer(analyzer) { analyze(it) }
        provider.unbindAll()
        provider.bindToLifecycle(this, selector, shown, analysis)
    }

    private fun analyze(image: ImageProxy) = image.use {
        val plane = it.planes[0]
        val data = ByteArray(plane.buffer.remaining())
        plane.buffer.get(data)
        // The last row may be shorter than the stride.
        val full = if (data.size < plane.rowStride * it.height) data.copyOf(plane.rowStride * it.height) else data
        val text = readQrFrame(full, plane.rowStride, it.width, it.height) ?: return@use
        runOnUiThread { onText(text) }
    }

    /** Returns a friend code; anything else is named and scanning goes on. */
    private fun onText(text: String) {
        if (done || isFinishing) return
        val friendCode = FriendLinks.isCode(text) || try {
            FriendLinks.parse(text, BuildConfig.DEBUG)
            true
        } catch (e: FriendsException) {
            // A link of a newer version is a friend link; the next screen says to update.
            e.error == org.isoron.uhabits.core.sharing.FriendsError.FRIEND_LINK_VERSION_UNSUPPORTED
        }
        if (!friendCode) {
            showMessage(getString(R.string.fc_link_invalid))
            return
        }
        done = true
        setResult(RESULT_OK, Intent().putExtra(EXTRA_TEXT, text))
        finish()
    }

    /** Scans a code; the result is its text, or null if the user left. */
    class Contract : androidx.activity.result.contract.ActivityResultContract<Unit, String?>() {
        override fun createIntent(context: Context, input: Unit) = Intent(context, ScanActivity::class.java)

        override fun parseResult(resultCode: Int, intent: Intent?): String? =
            intent?.takeIf { resultCode == RESULT_OK }?.getStringExtra(EXTRA_TEXT)
    }

    private companion object {
        const val EXTRA_TEXT = "text"
        const val PREVIEW_HEIGHT = 360
    }
}

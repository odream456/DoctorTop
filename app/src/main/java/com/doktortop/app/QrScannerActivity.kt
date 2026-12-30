package com.doktortop.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.PassVerificationResult
import com.doktortop.app.util.UiHelper
import com.google.android.material.button.MaterialButton
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.EnumMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * DoctorTop 5.0 — CameraX + ZXing Digital Visit Pass QR Scanner.
 * Requests CAMERA permission only when opened, decodes opaque Visit Pass tokens,
 * validates strictly on the backend, and allows one-tap Check-In -> Live Queue.
 */
class QrScannerActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var tvStatus: TextView
    private lateinit var tvDetails: TextView
    private lateinit var btnCheckIn: MaterialButton
    private lateinit var btnRescan: MaterialButton

    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val pausedForVerification = AtomicBoolean(false)
    private var lastScannedToken: String? = null

    private val qrReader = MultiFormatReader().apply {
        val hints = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java)
        hints[DecodeHintType.POSSIBLE_FORMATS] = listOf(BarcodeFormat.QR_CODE)
        setHints(hints)
    }

    private val camPermLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera()
            else {
                tvStatus.setText(R.string.qr_camera_permission_needed)
                showManualDialog()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_qr_scanner)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        previewView = findViewById(R.id.cameraPreview)
        tvStatus = findViewById(R.id.tvScanStatus)
        tvDetails = findViewById(R.id.tvScanDetails)
        btnCheckIn = findViewById(R.id.btnConfirmCheckIn)
        btnRescan = findViewById(R.id.btnRescan)

        findViewById<MaterialButton>(R.id.btnManualFallback).setOnClickListener { showManualDialog() }
        btnRescan.setOnClickListener { resetScan() }
        btnCheckIn.setOnClickListener { performCheckIn() }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            camPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onDestroy() {
        cameraExecutor.shutdown()
        super.onDestroy()
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { it.setAnalyzer(cameraExecutor) { img -> decodeFrame(img) } }

                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            } catch (e: Exception) {
                tvDetails.text = e.message ?: getString(R.string.qr_camera_permission_needed)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun decodeFrame(image: ImageProxy) {
        try {
            if (pausedForVerification.get()) return
            val plane = image.planes.firstOrNull() ?: return
            val buf = plane.buffer
            val bytes = ByteArray(buf.remaining())
            buf.get(bytes)
            val source = PlanarYUVLuminanceSource(
                bytes,
                plane.rowStride,
                image.height,
                0,
                0,
                image.width.coerceAtMost(plane.rowStride),
                image.height,
                false
            )
            val result = try {
                qrReader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
            } catch (_: Exception) {
                null
            } finally {
                qrReader.reset()
            }
            val text = result?.text?.trim()
            if (!text.isNullOrBlank() && pausedForVerification.compareAndSet(false, true)) {
                runOnUiThread { verifyToken(text) }
            }
        } finally {
            image.close()
        }
    }

    private fun verifyToken(rawToken: String) {
        lastScannedToken = rawToken
        tvStatus.text = getString(R.string.server_connecting)
        tvDetails.text = ""
        btnCheckIn.visibility = View.GONE
        btnRescan.visibility = View.VISIBLE

        ApiClient.verifyVisitPass(this, rawToken) { res ->
            if (isFinishing || isDestroyed) return@verifyVisitPass
            when (res) {
                is ApiResult.Ok -> bindVerification(res.data)
                is ApiResult.Err -> {
                    tvStatus.text = res.code
                    tvStatus.setBackgroundResource(R.drawable.bg_badge_err)
                    tvStatus.setTextColor(getColor(R.color.status_red))
                    tvDetails.text = if (res.httpStatus == 404) getString(R.string.backend_upgrade_required) else res.message
                }
            }
        }
    }

    private fun bindVerification(r: PassVerificationResult) {
        tvStatus.text = r.verificationStatus
        if (r.valid) {
            tvStatus.setBackgroundResource(R.drawable.bg_badge_on)
            tvStatus.setTextColor(getColor(R.color.status_green))
            btnCheckIn.visibility = View.VISIBLE
        } else {
            tvStatus.setBackgroundResource(R.drawable.bg_badge_err)
            tvStatus.setTextColor(getColor(R.color.status_red))
            btnCheckIn.visibility = View.GONE
        }
        val v = r.visit
        val extra = if (v != null) "\n${v.confirmationRef} · ${v.patientName} → ${v.doctorName}" else ""
        tvDetails.text = "${r.message}$extra"
    }

    private fun performCheckIn() {
        val tok = lastScannedToken ?: return
        btnCheckIn.isEnabled = false
        ApiClient.checkInVisitPass(this, tok) { res ->
            if (isFinishing || isDestroyed) return@checkInVisitPass
            btnCheckIn.isEnabled = true
            when (res) {
                is ApiResult.Ok -> {
                    tvStatus.text = res.data.verificationStatus
                    tvStatus.setBackgroundResource(R.drawable.bg_badge_on)
                    tvStatus.setTextColor(getColor(R.color.status_green))
                    tvDetails.text = res.data.message
                    btnCheckIn.visibility = View.GONE
                    UiHelper.toastText(this, res.data.message)
                }
                is ApiResult.Err -> {
                    tvStatus.text = res.code
                    tvStatus.setBackgroundResource(R.drawable.bg_badge_err)
                    tvStatus.setTextColor(getColor(R.color.status_red))
                    tvDetails.text = res.message
                }
            }
        }
    }

    private fun resetScan() {
        lastScannedToken = null
        pausedForVerification.set(false)
        tvStatus.setText(R.string.qr_scanner_hint)
        tvStatus.setBackgroundResource(R.drawable.bg_badge_off)
        tvStatus.setTextColor(getColor(R.color.text_primary))
        tvDetails.text = ""
        btnCheckIn.visibility = View.GONE
        btnRescan.visibility = View.GONE
    }

    private fun showManualDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.verify_pass_hint)
            inputType = InputType.TYPE_CLASS_TEXT
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.verify_pass_title)
            .setView(input)
            .setPositiveButton(R.string.btn_verify_only) { _, _ ->
                val raw = input.text.toString().trim()
                if (raw.isNotBlank()) {
                    pausedForVerification.set(true)
                    verifyToken(raw)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}

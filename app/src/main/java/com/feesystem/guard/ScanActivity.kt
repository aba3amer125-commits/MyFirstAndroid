package com.feesystem.guard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class ScanActivity : ComponentActivity() {

    private lateinit var session: SessionManager
    private lateinit var previewView: PreviewView
    private lateinit var resultCard: LinearLayout
    private lateinit var tvVerdict: TextView
    private lateinit var tvInfo: TextView
    private lateinit var tvStatus: TextView
    private lateinit var btnException: Button
    private lateinit var btnNext: Button
    private lateinit var btnTorch: Button
    private lateinit var btnLogout: Button

    private var camera: Camera? = null
    private var scanner: BarcodeScanner? = null
    private val analyzerExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    private var paused = false
    private var lastCode = ""
    private var lastCodeAt = 0L
    private var pendingExceptionId = 0
    private var torchOn = false
    private var hasFlash = false
    private var cameraStarted = false

    private val cameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startCamera()
        } else {
            showStatus("لم يُسمح باستخدام الكاميرا — فعّل صلاحية الكاميرا من إعدادات التطبيق")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scan)

        session = SessionManager(this)
        previewView = findViewById(R.id.previewView)
        resultCard = findViewById(R.id.resultCard)
        tvVerdict = findViewById(R.id.tvVerdict)
        tvInfo = findViewById(R.id.tvInfo)
        tvStatus = findViewById(R.id.tvStatus)
        btnException = findViewById(R.id.btnException)
        btnNext = findViewById(R.id.btnNext)
        btnTorch = findViewById(R.id.btnTorch)
        btnLogout = findViewById(R.id.btnLogout)

        if (session.token.isEmpty() || session.baseUrl.isEmpty()) {
            goToLogin()
            return
        }

        scanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build()
        )

        btnNext.setOnClickListener { resumeScanning() }
        btnException.setOnClickListener { useException() }
        btnTorch.setOnClickListener { toggleTorch() }
        btnLogout.setOnClickListener { logout() }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        if (cameraStarted) return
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
                analysis.setAnalyzer(analyzerExecutor) { imageProxy ->
                    processFrame(imageProxy)
                }

                provider.unbindAll()
                camera = provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
                cameraStarted = true

                hasFlash = camera?.cameraInfo?.hasFlashUnit() ?: false
                btnTorch.visibility = if (hasFlash) View.VISIBLE else View.GONE
            } catch (e: Exception) {
                showStatus("تعذر فتح الكاميرا: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    private fun processFrame(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        val currentScanner = scanner
        if (mediaImage == null || currentScanner == null || paused) {
            imageProxy.close()
            return
        }

        val input = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        currentScanner.process(input)
            .addOnSuccessListener { barcodes ->
                val raw = barcodes.firstOrNull { !it.rawValue.isNullOrEmpty() }?.rawValue
                if (!raw.isNullOrEmpty() && !paused) {
                    handler.post {
                        if (!paused) {
                            onCode(raw)
                        }
                    }
                }
            }
            .addOnCompleteListener { imageProxy.close() }
    }

    private fun onCode(raw: String) {
        val now = System.currentTimeMillis()
        if (raw == lastCode && now - lastCodeAt < 2500) {
            return
        }
        lastCode = raw
        lastCodeAt = now

        paused = true
        resultCard.visibility = View.GONE
        btnException.visibility = View.GONE
        btnNext.visibility = View.GONE
        pendingExceptionId = 0
        showStatus("جارٍ التحقق…")

        val auth = "Bearer " + session.token

        ApiClient.api(session.baseUrl).check(auth, CheckRequest(qrtext = raw))
            .enqueue(object : Callback<CheckResponse> {
                override fun onResponse(
                    call: Call<CheckResponse>,
                    response: Response<CheckResponse>
                ) {
                    if (response.code() == 401) {
                        handleAuthExpired()
                        return
                    }
                    val body = response.body()
                    if (response.isSuccessful && body != null) {
                        handleResult(body)
                    } else {
                        showStatus("خطأ من الخادم (${response.code()})")
                        showNextOnly()
                    }
                }

                override fun onFailure(call: Call<CheckResponse>, t: Throwable) {
                    showStatus("تعذر الاتصال بالخادم — تحقق من الشبكة")
                    showNextOnly()
                }
            })
    }

    private fun handleResult(d: CheckResponse) {
        if (!d.ok) {
            when (d.error) {
                "auth" -> handleAuthExpired()
                "bad_qr" -> {
                    showStatus("تعذر قراءة هذا الرمز أو فك تشفيره")
                    showNextOnly()
                }
                "bad_id" -> {
                    showStatus("رقم القيد غير صحيح")
                    showNextOnly()
                }
                "no_year" -> {
                    showStatus("لا توجد سنة أكاديمية نشطة")
                    showNextOnly()
                }
                else -> {
                    showStatus("تعذر التحقق")
                    showNextOnly()
                }
            }
            return
        }

        val info = buildInfo(d)

        when (d.verdict) {
            "allowed" -> showResult("مسموح", R.color.allowed, info, 2500L)

            "exception" -> {
                pendingExceptionId = d.exceptionId ?: 0
                showResult("مسموح باستثناء", R.color.exception, info, 0L)
                if (pendingExceptionId > 0) {
                    btnException.visibility = View.VISIBLE
                }
            }

            "blocked" -> showResult("غير مسموح", R.color.blocked, info, 0L)

            "not_found" -> showResult(
                "لا يوجد طالب",
                R.color.notfound,
                "رقم القيد: ${d.id ?: ""}",
                2500L
            )

            else -> {
                showStatus("نتيجة غير معروفة")
                showNextOnly()
            }
        }
    }

    private fun buildInfo(d: CheckResponse): String {
        val name = d.name ?: ""
        val id = d.id ?: ""
        return if (name.isNotEmpty()) "$name\nرقم القيد: $id" else "رقم القيد: $id"
    }

    private fun showResult(title: String, colorRes: Int, info: String, autoResumeMs: Long) {
        resultCard.visibility = View.VISIBLE
        resultCard.setBackgroundColor(ContextCompat.getColor(this, colorRes))
        tvVerdict.text = title
        tvInfo.text = info
        btnException.visibility = View.GONE
        btnNext.visibility = View.GONE

        if (autoResumeMs > 0) {
            showStatus("سيعود الماسح تلقائياً…")
            handler.postDelayed({ resumeScanning() }, autoResumeMs)
        } else {
            showNextOnly()
        }
    }

    private fun showNextOnly() {
        btnNext.visibility = View.VISIBLE
        if (tvStatus.text.isEmpty()) {
            showStatus("اضغط «قراءة بطاقة أخرى» للمتابعة")
        }
    }

    private fun resumeScanning() {
        handler.removeCallbacksAndMessages(null)
        resultCard.visibility = View.GONE
        btnException.visibility = View.GONE
        btnNext.visibility = View.GONE
        pendingExceptionId = 0
        lastCode = ""
        lastCodeAt = 0L
        paused = false
        showStatus("وجّه الكاميرا نحو رمز QR على البطاقة")
    }

    private fun useException() {
        val eid = pendingExceptionId
        if (eid <= 0) return

        btnException.isEnabled = false
        showStatus("جارٍ تسجيل المرور…")

        val auth = "Bearer " + session.token

        ApiClient.api(session.baseUrl)
            .useException(auth, UseExceptionRequest(eid))
            .enqueue(object : Callback<SimpleResponse> {
                override fun onResponse(
                    call: Call<SimpleResponse>,
                    response: Response<SimpleResponse>
                ) {
                    btnException.isEnabled = true
                    if (response.code() == 401) {
                        handleAuthExpired()
                        return
                    }
                    val body = response.body()
                    if (response.isSuccessful && body != null && body.ok) {
                        pendingExceptionId = 0
                        resultCard.setBackgroundColor(
                            ContextCompat.getColor(this@ScanActivity, R.color.allowed)
                        )
                        tvVerdict.text = "تم تسجيل المرور"
                        tvInfo.text = "تم استهلاك مرة من الاستثناء"
                        btnException.visibility = View.GONE
                        btnNext.visibility = View.VISIBLE
                        showStatus("اضغط «قراءة بطاقة أخرى» للمتابعة")
                    } else {
                        val msg = when (body?.error) {
                            "exception_invalid", "exception_used" -> "الاستثناء لم يعد صالحاً"
                            "no_longer_overdue" -> "الطالب لم يعد عليه مستحقات متأخرة"
                            "auth" -> "انتهت الجلسة — سجّل الدخول من جديد"
                            else -> "تعذر تسجيل المرور"
                        }
                        showStatus(msg)
                        btnException.visibility = View.GONE
                        btnNext.visibility = View.VISIBLE
                    }
                }

                override fun onFailure(call: Call<SimpleResponse>, t: Throwable) {
                    btnException.isEnabled = true
                    showStatus("تعذر الاتصال بالخادم")
                }
            })
    }

    private fun toggleTorch() {
        if (!hasFlash) return
        torchOn = !torchOn
        camera?.cameraControl?.enableTorch(torchOn)
    }

    private fun logout() {
        val token = session.token
        if (token.isNotEmpty()) {
            ApiClient.api(session.baseUrl).logout("Bearer $token").enqueue(
                object : Callback<SimpleResponse> {
                    override fun onResponse(
                        call: Call<SimpleResponse>,
                        response: Response<SimpleResponse>
                    ) {}
                    override fun onFailure(call: Call<SimpleResponse>, t: Throwable) {}
                }
            )
        }
        handler.removeCallbacksAndMessages(null)
        session.clearToken()
        goToLogin()
    }

    private fun handleAuthExpired() {
        session.clearToken()
        showStatus("انتهت الجلسة — سجّل الدخول من جديد")
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ goToLogin() }, 1500)
    }

    private fun goToLogin() {
        startActivity(Intent(this, LoginActivity::class.java))
        finish()
    }

    private fun showStatus(s: String) {
        tvStatus.text = s
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        analyzerExecutor.shutdown()
        try {
            scanner?.close()
        } catch (e: Exception) {
            // تجاهل
        }
        super.onDestroy()
    }
}

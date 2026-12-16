@file:Suppress("DEPRECATION")
package org.miniworks.qinggong.kt

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.hardware.Camera
import android.net.Uri
import android.provider.Settings
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.compose.BackHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.*

private val schoolLogin = Regex("""https://(?:kys\.zzuli\.edu\.cn|webvpn\.zzuli\.edu\.cn(?:/https?/[0-9a-f]{64})?)/cas/openAuth\?uuid=([0-9a-f]{4}4[0-9a-f]{3}[89ab][0-9a-f]{7})""")
internal fun schoolConfirmation(text: String): String? {
    val match = schoolLogin.matchEntire(text) ?: return null
    return "https://kys.zzuli.edu.cn/cas/openAuth?uuid=" + match.groupValues[1]
}
internal fun isSchoolLogin(text: String) = schoolConfirmation(text) != null

internal fun decodeLoginImage(source: LuminanceSource): String? =
    readQr(source) ?: readQr(source.invert())

private fun readQr(source: LuminanceSource): String? = try {
    QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), mapOf(DecodeHintType.TRY_HARDER to true)).text
} catch (_: ReaderException) {
    null
}

private fun imageCode(context: Context, uri: Uri): String? {
    val resolver = context.contentResolver
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 1600) options.inSampleSize *= 2
    val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    bitmap.recycle()
    return decodeLoginImage(RGBLuminanceSource(width, height, pixels))
}

@Composable
private fun Finder(modifier: Modifier, color: Color, center: Boolean) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val leg = w * .28f
        val stroke = if (center) 2.dp.toPx() else 3.dp.toPx()
        for (x in listOf(0f, w)) for (y in listOf(0f, h)) {
            val corner = Offset(x, y)
            drawLine(color, corner, Offset(if (x == 0f) leg else w - leg, y), stroke)
            drawLine(color, corner, Offset(x, if (y == 0f) leg else h - leg), stroke)
        }
        if (center) drawLine(color, Offset(.09f*w, h/2), Offset(.91f*w, h/2), stroke)
    }
}

@Composable
internal fun ScanButton(scan: () -> Unit) {
    Box(Modifier.action("扫一扫登录", scan), Alignment.Center) {
        Finder(Modifier.size(20.dp), colors.primary, true)
    }
}

@Composable
internal fun LoginScanner(close: () -> Unit, accept: (String) -> Unit) {
    BackHandler(onBack = close)
    FullScreenPane("扫一扫", close) {
        val context = LocalContext.current
        val owner = LocalLifecycleOwner.current
        val scope = rememberCoroutineScope()
        var resumed by remember { mutableStateOf(false) }
        var permission by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var hint by remember { mutableStateOf("将电脑上的轻工大登录码放入框内") }
        var candidate by remember { mutableStateOf<String?>(null) }
        val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            permission = it
        }
        fun receive(text: String?) {
            if (text != null && isSchoolLogin(text)) candidate = text
            else hint = if (text == null) "未识别到二维码，请换一张清晰图片" else "请使用学校统一身份认证登录码"
        }
        val select = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                busy = true
                scope.launch {
                    val code = withContext(Dispatchers.IO) { runCatching { imageCode(context, uri) }.getOrNull() }
                    receive(code)
                    busy = false
                }
            }
        }
        DisposableEffect(owner) {
            val observer = LifecycleEventObserver { _, _ ->
                resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                permission = context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }
        Column(Modifier.fillMaxSize().background(colors.background),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                TextAction("关闭", Modifier.align(Alignment.CenterStart), close)
                Text("扫一扫", Modifier.align(Alignment.Center), style = Type.headline)
            }
            Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black), Alignment.Center) {
                when {
                    candidate != null -> Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (candidate?.startsWith("https://webvpn.") == true) "WebVPN 统一身份认证" else "统一身份认证", style = Type.title2, color = Color.White)
                        Text("kys.zzuli.edu.cn", color = Color.LightGray)
                        Text("仅在你本人正在登录电脑时继续。请在学校页面核对并确认。", Modifier.padding(vertical = 22.dp),
                            color = Color.White, textAlign = TextAlign.Center)
                    }
                    busy -> Text("正在识别…", color = Color.White)
                    !permission || failed -> Column(Modifier.background(colors.surface).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (failed) "相机不可用" else "需要相机权限才能扫码")
                        TextAction(if (failed) "重试" else "允许使用相机") {
                            if (failed) failed = false else request.launch(Manifest.permission.CAMERA)
                        }
                        if (!permission) TextAction("系统设置") {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}")))
                        }
                    }
                    resumed -> {
                        // MainActivity keeps the current WebView through rotation. Recreate only
                        // the camera preview, whose transform depends on the display orientation.
                        key(androidx.compose.ui.platform.LocalConfiguration.current.orientation) {
                            AndroidView(factory = { CameraFinder(it, scope, { failed = true }, ::receive) },
                                modifier = Modifier.fillMaxSize(), onRelease = { it.release() })
                        }
                        Finder(Modifier.fillMaxWidth(.68f).aspectRatio(1f), Color.White, false)
                    }
                }
            }
            if (candidate != null) {
                TextAction("前往学校确认", Modifier.fillMaxWidth()) { candidate?.let(::schoolConfirmation)?.let(accept) }
                TextAction("重新扫描") { candidate = null }
            } else {
                Text(hint, Modifier.padding(14.dp), style = Type.subhead, textAlign = TextAlign.Center)
                TextAction("从相册识别", Modifier.fillMaxWidth()) {
                    if (!busy) try { select.launch("image/*") }
                    catch (_: android.content.ActivityNotFoundException) { hint = "设备没有图片选择器" }
                }
            }
        }
    }
}

// One frame in flight, decoded off the main thread. No image is saved or uploaded.
private class CameraFinder(context: Context, val scope: CoroutineScope, val fail: () -> Unit,
    val receive: (String) -> Unit) : TextureView(context), TextureView.SurfaceTextureListener {
    private var camera: Camera? = null
    private var reader: Job? = null
    init { surfaceTextureListener = this }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        try {
            val id = (0 until Camera.getNumberOfCameras()).firstOrNull {
                val info = Camera.CameraInfo()
                Camera.getCameraInfo(it, info)
                info.facing == Camera.CameraInfo.CAMERA_FACING_BACK
            } ?: 0
            val info = Camera.CameraInfo().also { Camera.getCameraInfo(id, it) }
            val device = Camera.open(id)
            camera = device
            val params = device.parameters
            val size = params.supportedPreviewSizes.minBy { kotlin.math.abs(it.width - 1280) }
            params.setPreviewSize(size.width, size.height)
            if (Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE in params.supportedFocusModes)
                params.focusMode = Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE
            device.parameters = params
            val angle = (info.orientation - (display?.rotation ?: 0) * 90 + 360) % 360
            device.setDisplayOrientation(angle)
            val ratio = if (angle % 180 == 0) size.width.toFloat()/size.height else size.height.toFloat()/size.width
            val factor = ratio * height / width
            setTransform(android.graphics.Matrix().apply {
                setScale(maxOf(factor, 1f), maxOf(1f/factor, 1f), width/2f, height/2f)
            })
            device.setPreviewTexture(surface)
            device.startPreview()
            fun next() {
                if (camera !== device) return
                device.setOneShotPreviewCallback { bytes, _ ->
                    if (camera !== device || bytes == null) return@setOneShotPreviewCallback
                    reader = scope.launch {
                        val result = withContext(Dispatchers.Default) {
                            decodeLoginImage(PlanarYUVLuminanceSource(bytes, size.width, size.height,
                                0, 0, size.width, size.height, false))
                        }
                        if (result != null) receive(result)
                        delay(180)
                        next()
                    }
                }
            }
            next()
        } catch (_: Exception) {
            release()
            fail()
        }
    }

    fun release() {
        reader?.cancel()
        val device = camera ?: return
        camera = null
        device.release()
    }
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean { release(); return true }
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
}

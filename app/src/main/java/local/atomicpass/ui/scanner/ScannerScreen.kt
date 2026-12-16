package local.atomicpass.ui.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import local.atomicpass.R
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Constantes del decodificador QR (ZXing, empaquetado local, sin red).
 */
private val QR_HINTS = mapOf(
    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
    DecodeHintType.TRY_HARDER to true
)

/**
 * Decodifica un [com.google.zxing.LuminanceSource] probando rotaciones
 * (los datos de la cámara pueden llegar girados según el sensor).
 */
private fun decodeLuminance(source: com.google.zxing.LuminanceSource): String? {
    val reader = MultiFormatReader()
    return try {
        reader.setHints(QR_HINTS)
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        try {
            reader.decodeWithState(bitmap).text
        } catch (e: Exception) {
            try {
                reader.decodeWithState(bitmap.rotateCounterClockwise()).text
            } catch (e2: Exception) {
                try {
                    reader.decodeWithState(
                        bitmap.rotateCounterClockwise().rotateCounterClockwise()
                    ).text
                } catch (e3: Exception) {
                    null
                }
            }
        }
    } catch (e: Exception) {
        null
    } finally {
        reader.reset()
    }
}

/**
 * Extrae la luminancia del plano Y de un frame de cámara.
 */
private fun luminanceFromImageProxy(proxy: ImageProxy): PlanarYUVLuminanceSource? {
    return try {
        val plane = proxy.planes[0]
        val buffer = plane.buffer
        val width = proxy.width
        val height = proxy.height
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride

        val yBytes = ByteArray(width * height)
        for (row in 0 until height) {
            buffer.position(row * rowStride)
            if (pixelStride == 1) {
                buffer.get(yBytes, row * width, width)
            } else {
                for (col in 0 until width) {
                    yBytes[row * width + col] =
                        buffer.get(row * rowStride + col * pixelStride)
                }
            }
        }
        buffer.rewind()

        PlanarYUVLuminanceSource(
            yBytes, width, height, 0, 0, width, height, false
        )
    } catch (e: Exception) {
        null
    }
}

/**
 * Indica si el texto escaneado es una URI aceptada: otpauth:// siempre y,
 * en modo migración, también otpauth-migration:// (Google Authenticator).
 */
private fun isAcceptedUri(text: String, acceptMigration: Boolean): Boolean {
    return text.startsWith("otpauth://", ignoreCase = true) ||
        (acceptMigration && text.startsWith("otpauth-migration://", ignoreCase = true))
}

/**
 * Pantalla de escaneo de códigos QR.
 *
 * La cámara se usa exclusivamente para decodificar QR en memoria; no se
 * guarda ni se envía ninguna imagen (la app no tiene permiso de red).
 * Solo se aceptan URI otpauth://totp y, en modo migración
 * ([acceptMigration]), otpauth-migration://.
 */
@Composable
fun ScannerScreen(
    acceptMigration: Boolean = false,
    onQrDecoded: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var invalidQrMessage by remember { mutableStateOf<String?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    val handled = remember { AtomicBoolean(false) }
    val lastInvalidText = remember { mutableStateOf<String?>(null) }
    val mainHandler = remember {
        android.os.Handler(android.os.Looper.getMainLooper())
    }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    val errorInvalidQr = stringResource(R.string.error_invalid_qr)
    val errorNoQrInImage = stringResource(R.string.error_no_qr_in_image)
    val errorCamera = stringResource(R.string.error_camera_unavailable)

    val scope = rememberCoroutineScope()
    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val text = try {
                    val bitmap = context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it)
                    }
                    if (bitmap != null && bitmap.width > 0 && bitmap.height > 0) {
                        val pixels = IntArray(bitmap.width * bitmap.height)
                        bitmap.getPixels(
                            pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height
                        )
                        decodeLuminance(
                            RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
                        )
                    } else {
                        null
                    }
                } catch (e: Exception) {
                    null
                }
                withContext(Dispatchers.Main) {
                    if (text != null && isAcceptedUri(text, acceptMigration)) {
                        handled.set(true)
                        onQrDecoded(text)
                    } else {
                        invalidQrMessage = errorNoQrInImage
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.scanner_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (!hasPermission) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(R.string.scanner_permission_rationale),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                permissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            modifier = Modifier.padding(top = 16.dp)
                        ) {
                            Text(stringResource(R.string.action_grant_camera))
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    AndroidView(
                        factory = { ctx ->
                            val previewView = PreviewView(ctx)
                            val future = ProcessCameraProvider.getInstance(ctx)
                            future.addListener({
                                try {
                                    val provider = future.get()
                                    val preview = Preview.Builder().build().also {
                                        it.setSurfaceProvider(previewView.surfaceProvider)
                                    }
                                    val analysis = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(
                                            ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                                        )
                                        .build()
                                    analysis.setAnalyzer(cameraExecutor) { proxy ->
                                        try {
                                            if (handled.get()) {
                                                return@setAnalyzer
                                            }
                                            val source = luminanceFromImageProxy(proxy)
                                            val text = source?.let { decodeLuminance(it) }
                                            if (text != null &&
                                                isAcceptedUri(text, acceptMigration)
                                            ) {
                                                if (handled.compareAndSet(false, true)) {
                                                    mainHandler.post {
                                                        onQrDecoded(text)
                                                    }
                                                }
                                            } else if (text != null) {
                                                // QR válido pero no otpauth: avisar una vez por texto.
                                                if (lastInvalidText.value != text) {
                                                    lastInvalidText.value = text
                                                    mainHandler.post {
                                                        invalidQrMessage = errorInvalidQr
                                                    }
                                                }
                                            }
                                        } catch (e: Exception) {
                                            // Frame ilegible: continuar con el siguiente.
                                        } finally {
                                            proxy.close()
                                        }
                                    }
                                    provider.unbindAll()
                                    provider.bindToLifecycle(
                                        ctx as androidx.lifecycle.LifecycleOwner,
                                        CameraSelector.DEFAULT_BACK_CAMERA,
                                        preview,
                                        analysis
                                    )
                                } catch (e: Exception) {
                                    mainHandler.post { cameraError = errorCamera }
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                            previewView
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    Text(
                        text = if (acceptMigration) {
                            stringResource(R.string.scanner_migration_hint)
                        } else {
                            stringResource(R.string.scanner_hint)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(16.dp)
                    )
                }

                invalidQrMessage?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp)
                    )
                }
                cameraError?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp)
                    )
                }

                OutlinedButton(
                    onClick = { pickImage.launch("image/*") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Text(stringResource(R.string.action_from_image))
                }
            }
        }
    }
}

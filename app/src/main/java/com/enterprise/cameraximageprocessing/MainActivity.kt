package com.enterprise.cameraximageprocessing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.YuvImage
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.enterprise.cameraximageprocessing.ui.theme.CameraXImageProcessingTheme
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Button
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import android.Manifest
import android.graphics.Matrix
import android.util.Log
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.layout.ContentScale
import com.enterprise.cameraximageprocessing.ui.theme.ButtonGreen


class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CameraXImageProcessingTheme {
                CameraXImageProcessingApp()
            }
        }
    }
}


@Composable
fun CameraXImageProcessingApp() {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
       Column(horizontalAlignment = Alignment.CenterHorizontally,
           verticalArrangement = Arrangement.Center,
           modifier = Modifier.fillMaxSize().padding(innerPadding)) {

           CameraScreen()

       }
    }
}


@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = ContextCompat.getMainExecutor(context)
    val bitmapState = remember { mutableStateOf<Bitmap?>(null) }
    val permissionState = remember { mutableStateOf(false) }

    // Request camera permission on launch
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        permissionState.value = isGranted
    }

    LaunchedEffect(Unit) {
        permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    if (!permissionState.value) {
        Text("Camera permission is required.")
        return
    }

    LaunchedEffect(Unit) {
        val cameraProvider = context.getCameraProvider()


        val imageAnalyzer =  ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()

        imageAnalyzer.setAnalyzer(executor, ImageAnalysis.Analyzer { imageProxy ->

            val mutableBitmap = processImageByDrawingRectangle(imageProxy)

            imageProxy.close()

            bitmapState.value = mutableBitmap

        })


        cameraProvider.unbindAll()
        cameraProvider.bindToLifecycle(
            lifecycleOwner,
            CameraSelector.DEFAULT_BACK_CAMERA,
            imageAnalyzer
        )
    }



    // Save Button
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxSize()
    ) {

        bitmapState.value?.let { bitmapTest ->
            Image(
                bitmap = bitmapTest.asImageBitmap(),
                contentDescription = "Processed Image",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().weight(1F)
            )
        }


        Button(
            onClick = {
                bitmapState.value?.let {
                    saveBitmapToInternalStorage(context, it)
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = ButtonGreen),
            modifier = Modifier
                .padding(5.dp)
        ) {
            Text("Save Frame")
        }
    }
}

private fun processImageByDrawingRectangle(imageProxy: ImageProxy): Bitmap? {
    val bitmap = imageProxy.toBitmap()
    val rotationDegrees = imageProxy.imageInfo.rotationDegrees
    val rotatedBitmap = bitmap.rotate(rotationDegrees)

    val mutableBitmap = rotatedBitmap.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = Canvas(mutableBitmap)
    val paint = Paint().apply {
        color = Color.GREEN
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }

    val centerX = mutableBitmap.width / 2
    val centerY = mutableBitmap.height / 2
    val size = 200
    canvas.drawRect(
        (centerX - size / 2).toFloat(),
        (centerY - size / 2).toFloat(),
        (centerX + size / 2).toFloat(),
        (centerY + size / 2).toFloat(),
        paint
    )
    return mutableBitmap
}


suspend fun Context.getCameraProvider(): ProcessCameraProvider =
    suspendCancellableCoroutine { cont ->
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({ cont.resume(future.get(), null) }, ContextCompat.getMainExecutor(this))
    }

fun Bitmap.rotate(degrees: Int): Bitmap {
    val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
    return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
}


fun ImageProxy.toBitmap(): Bitmap {
    val yBuffer = planes[0].buffer
    val uBuffer = planes[1].buffer
    val vBuffer = planes[2].buffer

    val ySize = yBuffer.remaining()
    val uSize = uBuffer.remaining()
    val vSize = vBuffer.remaining()

    val nv21 = ByteArray(ySize + uSize + vSize)
    yBuffer.get(nv21, 0, ySize)
    vBuffer.get(nv21, ySize, vSize)
    uBuffer.get(nv21, ySize + vSize, uSize)

    val yuvImage = YuvImage(nv21, ImageFormat.NV21, width, height, null)
    val out = ByteArrayOutputStream()
    yuvImage.compressToJpeg(Rect(0, 0, width, height), 100, out)
    val imageBytes = out.toByteArray()

    return BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
}

fun saveBitmapToInternalStorage(context: Context, bitmap: Bitmap) {
    val framesDir = File(context.filesDir, "frames")
    if (!framesDir.exists()) {
        framesDir.mkdirs()
    }

    val file = File(framesDir, "frame_${System.currentTimeMillis()}.jpg")
    FileOutputStream(file).use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out)
    }

    Toast.makeText(context, "Saved to ${file.absolutePath}", Toast.LENGTH_SHORT).show()

    Log.d("CameraXImageProcessingFilePath", file.absolutePath)
}
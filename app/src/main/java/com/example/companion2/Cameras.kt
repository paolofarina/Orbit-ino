package com.example.companion2

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.math.max
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// What the cameras need to know, and who they tell about what they see. Everything here except
// `resting` and `dozing` (asked on the camera's thread) is called on the main thread.
interface CameraHost {
    fun resting(): Boolean             // look for faces less often (dozing, or the phone is warm)
    fun dozing(): Boolean
    fun present(awayFor: Long)         // someone is in view, after this many ms with nobody around
    fun cameBack()                     // someone came back while it was asleep: time to wake up
    fun gesture(gesture: String)       // a hand gesture it recognized
    fun covered()                      // a hand over the camera: "quiet!"
}

// Orbit's sight: the front camera (faces, gestures, movement, photos when asked) and, for a
// moment at a time, the back camera (your computer screen). Pictures stay on the phone unless a
// photo was asked for.
class Cameras(
    private val activity: ComponentActivity,
    private val settings: Settings,
    private val tracker: FaceTracker,
    private val sleep: Sleep,
    private val gestures: Gestures,
    private val people: People,
    private val host: CameraHost
) {
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val peopleExecutor = Executors.newSingleThreadExecutor()
    private var cameraProvider: ProcessCameraProvider? = null
    // Covering the camera with a hand (the quick "quiet!"): how bright it usually is, and
    // how many frames in a row it's been dark
    private var usualBrightness = 0f
    private var darkFrames = 0
    private var lastCovered = 0L
    private var lastGestureCheck = 0L
    private var lastPeopleCheck = 0L
    @Volatile private var lastFaceCheck = 0L
    // A tiny picture of the last camera frame, to notice movement
    private var lastGrid: IntArray? = null
    // Set when Gemini asks to look: the next camera frame becomes a photo and goes here
    @Volatile private var photoWanted: ((ByteArray?) -> Unit)? = null
    @Volatile private var photoSize = 768f  // longest side; bigger for reading a screen
    // Real photos from the front camera, for "what am I holding?" and "what's on my desk?" (the
    // face-tracking frames are only 640×480: too small to see things properly)
    @Volatile private var frontCapture: ImageCapture? = null
    private var cameraRotation: Int? = null  // which way up the screen was when the front camera started
    // The back camera, switched on for a moment to look at the computer screen
    private var backCapture: ImageCapture? = null
    @Volatile private var backUsedAt = 0L

    // Privacy sleep: every camera off
    fun stop() {
        cameraProvider?.unbindAll()
    }

    // The cameras learn which way up the screen is when they start, so once the screen has turned
    // over they start again (unless the back camera is busy; it restarts the front camera itself
    // when it's done)
    fun restartIfTurned() {
        @Suppress("DEPRECATION")
        val rotation = activity.windowManager.defaultDisplay.rotation
        val started = cameraRotation
        if (started != null && started != rotation && backCapture == null) {
            cameraRotation = null
            start()
        }
    }

    // The app is closing
    fun close() {
        // (on the camera's thread, so it can't close in the middle of a look)
        cameraExecutor.execute { if (faceDetector.isInitialized()) faceDetector.value.close() }
        cameraExecutor.shutdown()
        peopleExecutor.shutdown()
    }

    // One face detector for as long as the app runs: the camera restarts often (the screen turns,
    // it wakes up, the back camera was used), and each new detector would keep its memory
    private val faceDetector = lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)  // smiles
                .build()
        )
    }

    // Turns on the front camera and sends each frame to the face detector
    fun start() {
        val providerFuture = ProcessCameraProvider.getInstance(activity)
        providerFuture.addListener({
            val provider = providerFuture.get()
            cameraProvider = provider
            backCapture = null  // the front camera replaces it (unbindAll below)
            frontCapture = null
            cameraRotation = null
            if (sleep.privacy) return@addListener
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(cameraExecutor) { frame -> findFace(frame, faceDetector.value) }

            provider.unbindAll()
            // Face tracking plus real photos when asked; if this phone can't do both at once,
            // just face tracking (looks then use a face-tracking frame)
            @Suppress("DEPRECATION")
            cameraRotation = activity.windowManager.defaultDisplay.rotation
            frontCapture = try {
                @Suppress("DEPRECATION")
                val rotation = activity.windowManager.defaultDisplay.rotation
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setTargetRotation(rotation)
                    .build()
                provider.bindToLifecycle(activity, CameraSelector.DEFAULT_FRONT_CAMERA, analysis, capture)
                capture
            } catch (e: Exception) {
                Log.w("Orbit", "Front camera can't take photos while tracking; using frames", e)
                provider.unbindAll()
                provider.bindToLifecycle(activity, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
                null
            }
        }, ContextCompat.getMainExecutor(activity))
    }

    // Finds the biggest face in a camera frame and records where it is
    @OptIn(ExperimentalGetImage::class)
    private fun findFace(frame: ImageProxy, detector: FaceDetector) {
        val image = frame.image
        photoWanted?.let { deliver ->
            photoWanted = null
            deliver(if (image != null) takePhoto(frame) else null)
        }
        // Only as often as it helps right now (keeps the phone cool): see faceCheckGap
        val now = System.currentTimeMillis()
        val gap = faceCheckGap(sleep.asleep, host.resting(), tracker.seesFace(), settings.neckOn)
        if (image == null || now - lastFaceCheck < gap) {
            frame.close()
            return
        }
        lastFaceCheck = now
        val rotation = frame.imageInfo.rotationDegrees
        val sideways = rotation == 90 || rotation == 270
        val width = (if (sideways) frame.height else frame.width).toFloat()
        val height = (if (sideways) frame.width else frame.height).toFloat()

        // Nobody in view: notice anything moving, so the eyes can glance at it
        if (!sleep.asleep) checkCovered(frame)
        if (settings.habits && !sleep.asleep && !tracker.seesFace() && !host.dozing()) noticeMovement(frame) else lastGrid = null

        // An upright picture for hand gestures (3 times a second, while someone's
        // there: a hand may hide the face for a moment) and recognizing faces (once a second, only
        // while it needs to), made only when one of them wants it
        val gestureDue = settings.gesturesOn && gestures.ready && !sleep.asleep &&
            now - tracker.lastAround < 5000 && now - lastGestureCheck > 330
        val peopleDue = settings.peopleOn && !sleep.asleep && now - lastPeopleCheck > 1000 && people.wantsLook(now)
        val picture = if (gestureDue || peopleDue) uprightPicture(frame) else null
        if (gestureDue && picture != null) {
            lastGestureCheck = now
            gestures.check(picture)?.let { gesture -> activity.runOnUiThread { host.gesture(gesture) } }
        }

        detector.process(InputImage.fromMediaImage(image, rotation))
            .addOnSuccessListener { faces ->
                val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                // Asleep: wake when you come back (a face after none for 20 seconds), but not
                // while you're still sitting there after putting it to sleep
                if (sleep.asleep) {
                    if (face != null && sleep.sawFace(System.currentTimeMillis())) host.cameBack()
                    return@addOnSuccessListener
                }
                if (face != null && peopleDue && picture != null) {
                    lastPeopleCheck = System.currentTimeMillis()
                    // The picture was shrunk; shrink the face's box to match
                    val k = picture.width / width
                    val box = face.boundingBox
                    val scaled = android.graphics.Rect(
                        (box.left * k).toInt(), (box.top * k).toInt(), (box.right * k).toInt(), (box.bottom * k).toInt()
                    )
                    peopleExecutor.execute { people.look(picture, scaled) }
                }
                if (face != null) {
                    tracker.smile = face.smilingProbability ?: 0f
                    tracker.size = face.boundingBox.width().toFloat() / width
                    val cx = face.boundingBox.exactCenterX() / width   // 0..1 across the image
                    val cy = face.boundingBox.exactCenterY() / height  // 0..1 down the image
                    val awayFor = System.currentTimeMillis() - tracker.lastAround
                    val flip = if (settings.flipX) -1f else 1f
                    val x = (1f - 2f * cx) * flip
                    val y = 2f * cy - 1f
                    tracker.update(x * settings.gainX, y * settings.gainY, x, y)

                    host.present(awayFor)
                }
            }
            .addOnCompleteListener { frame.close() }
    }

    // Compares a tiny 24 × 18 sample of this camera frame with the last one. If a small part
    // of the picture changed (not the whole thing, which is just the light changing), it
    // records where, the right way up and in the same directions as the eyes use.
    private fun noticeMovement(frame: ImageProxy) {
        val plane = frame.planes[0]
        val buffer = plane.buffer
        val cols = 24
        val rows = 18
        val grid = IntArray(cols * rows)
        for (r in 0 until rows) for (c in 0 until cols) {
            val x = ((c + 0.5f) * frame.width / cols).toInt()
            val y = ((r + 0.5f) * frame.height / rows).toInt()
            var sum = 0
            for (dy in 0..1) for (dx in 0..1) {
                sum += buffer.get((y + dy * 2) * plane.rowStride + (x + dx * 2) * plane.pixelStride).toInt() and 0xFF
            }
            grid[r * cols + c] = sum / 4
        }
        val previous = lastGrid
        lastGrid = grid
        if (previous == null) return
        var count = 0
        var sumX = 0f
        var sumY = 0f
        for (i in grid.indices) {
            if (kotlin.math.abs(grid[i] - previous[i]) > 30) {  // a real change, not camera noise
                count++
                sumX += (i % cols + 0.5f) / cols
                sumY += (i / cols + 0.5f) / rows
            }
        }
        if (count < 6 || count > grid.size * 0.35f) return
        val u = sumX / count
        val v = sumY / count
        // The camera's picture is sideways; turn the spot the right way up
        val (cx, cy) = when (frame.imageInfo.rotationDegrees) {
            90 -> (1f - v) to u
            180 -> (1f - u) to (1f - v)
            270 -> v to (1f - u)
            else -> u to v
        }
        val flip = if (settings.flipX) -1f else 1f
        tracker.moved((1f - 2f * cx) * flip, 2f * cy - 1f)
    }

    // A hand over the camera (it suddenly goes dark): the quick "quiet!"
    private fun checkCovered(frame: ImageProxy) {
        val plane = frame.planes[0]
        val buffer = plane.buffer
        var sum = 0
        for (r in 0 until 6) for (c in 0 until 8) {
            val x = ((c + 0.5f) * frame.width / 8).toInt()
            val y = ((r + 0.5f) * frame.height / 6).toInt()
            sum += buffer.get(y * plane.rowStride + x * plane.pixelStride).toInt() and 0xFF
        }
        val brightness = sum / 48f
        if (brightness > 30f) {
            usualBrightness += (brightness - usualBrightness) * 0.1f
            darkFrames = 0
            return
        }
        // Suddenly very dark in a lit room (not the lights going off slowly at night)
        if (brightness < 12f && usualBrightness > 45f) darkFrames++ else darkFrames = 0
        val now = System.currentTimeMillis()
        if (darkFrames == 2 && now - lastCovered > 3000) {
            lastCovered = now
            activity.runOnUiThread { host.covered() }
        }
    }

    // A camera frame as an upright picture, shrunk to at most 640 pixels across (quick to check)
    private fun uprightPicture(frame: ImageProxy): Bitmap? = try {
        val picture = frame.toBitmap()
        val turn = Matrix().apply { postRotate(frame.imageInfo.rotationDegrees.toFloat()) }
        val shrink = 640f / max(picture.width, picture.height)
        if (shrink < 1f) turn.postScale(shrink, shrink)
        Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, turn, true)
    } catch (e: Exception) {
        null
    }

    // One photo from the front camera for Gemini to look at: a real photo if it can, otherwise
    // the next face-tracking frame. `deliver` gets it (or null) exactly once, within 5 seconds.
    fun lookPhoto(maxSide: Float, deliver: (ByteArray?) -> Unit) {
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        val once: (ByteArray?) -> Unit = { if (done.compareAndSet(false, true)) deliver(it) }
        activity.lifecycleScope.launch {
            delay(5000)
            if (photoWanted === once) photoWanted = null
            once(null)
        }
        // A face-tracking frame (the old way, and the backup)
        fun fromFrame() {
            photoSize = maxSide
            photoWanted = once
        }
        val capture = frontCapture
        if (capture == null) {
            fromFrame()
            return
        }
        try {
            capture.takePicture(cameraExecutor, object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val jpeg = try {
                        shrinkJpeg(image, maxSide)
                    } finally {
                        image.close()
                    }
                    if (jpeg != null) once(jpeg) else fromFrame()
                }

                override fun onError(e: ImageCaptureException) {
                    Log.w("Orbit", "Front camera photo failed; using a frame", e)
                    fromFrame()
                }
            })
        } catch (e: Exception) {
            Log.w("Orbit", "Front camera photo failed; using a frame", e)
            fromFrame()
        }
    }

    // ---- The back camera, for your computer screen ----
    // The front camera (above the eyes) is for you: faces, gestures, "what am I holding?". The
    // back camera looks the other way, so while Orbit faces you it points toward the screen
    // behind or beside it. It's on only for a moment while Orbit looks at the screen (face
    // tracking pauses), then the front camera comes straight back.
    private fun hasBackCamera() = try {
        cameraProvider?.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) == true
    } catch (e: Exception) {
        false
    }

    // One photo from the back camera, longest side `maxSide` (null if it can't)
    fun snapBack(maxSide: Float, deliver: (ByteArray?) -> Unit) = activity.runOnUiThread {
        val provider = cameraProvider
        if (provider == null || sleep.privacy || !hasBackCamera()) {
            deliver(null)
            return@runOnUiThread
        }
        val capture = backCapture ?: try {
            @Suppress("DEPRECATION")
            val rotation = activity.windowManager.defaultDisplay.rotation
            ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setTargetRotation(rotation)
                .build()
                .also {
                    provider.unbindAll()
                    frontCapture = null
                    provider.bindToLifecycle(activity, CameraSelector.DEFAULT_BACK_CAMERA, it)
                    backCapture = it
                }
        } catch (e: Exception) {
            Log.e("Orbit", "Couldn't switch to the back camera", e)
            start()
            deliver(null)
            return@runOnUiThread
        }
        backUsedAt = System.currentTimeMillis()
        capture.takePicture(cameraExecutor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val jpeg = try {
                    shrinkJpeg(image, maxSide)
                } finally {
                    image.close()
                }
                deliver(jpeg)
                backDone()
            }

            override fun onError(e: ImageCaptureException) {
                Log.w("Orbit", "Back camera photo failed", e)
                deliver(null)
                backDone()
            }
        })
    }

    // Back to the front camera once no more screen photos follow (a search takes several)
    private fun backDone() {
        val at = System.currentTimeMillis()
        backUsedAt = at
        activity.lifecycleScope.launch {
            delay(3000)
            if (backUsedAt == at && backCapture != null) start()
        }
    }

    // A full-size camera JPEG, made smaller and turned the right way up
    private fun shrinkJpeg(image: ImageProxy, maxSide: Float): ByteArray? = try {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        val turn = Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }
        val shrink = maxSide / max(picture.width, picture.height)
        if (shrink < 1f) turn.postScale(shrink, shrink)
        val upright = Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, turn, true)
        ByteArrayOutputStream().use { out ->
            upright.compress(Bitmap.CompressFormat.JPEG, 85, out)
            out.toByteArray()
        }
    } catch (e: Exception) {
        Log.e("Orbit", "Couldn't make the screen photo", e)
        null
    }

    // Turns a camera frame into a small JPEG photo, the right way up
    private fun takePhoto(frame: ImageProxy): ByteArray? = try {
        val picture = frame.toBitmap()
        val turn = Matrix().apply { postRotate(frame.imageInfo.rotationDegrees.toFloat()) }
        val shrink = photoSize / max(picture.width, picture.height)
        if (shrink < 1f) turn.postScale(shrink, shrink)
        val upright = Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, turn, true)
        ByteArrayOutputStream().use { out ->
            upright.compress(Bitmap.CompressFormat.JPEG, 80, out)
            out.toByteArray()
        }
    } catch (e: Exception) {
        Log.e("Orbit", "Couldn't take a photo", e)
        null
    }
}

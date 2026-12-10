package com.philipthamm.crimp360

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.io.ByteArrayInputStream

@SuppressLint("SetJavaScriptEnabled")
internal class BoardView(context: Context) : WebView(context) {
    private var ready = false
    private var active = true
    private var lastPosition = Position.SHORT
    private var lastExercise: Exercise? = null
    private var lastAutoRotate = false
    private var lastWorkout = false
    private var lastDemonstration = false
    private var lastLoopAdjustment = false
    private var lastHanging = false
    private var lastReducedMotion = false
    private var demonstration = 0
    private var workoutInset = 0f
    private var pose = JSONObject().put("deep", false)

    init {
        contentDescription = "Interactive Captain Fingerfood 180° hangboard. Drag to rotate and pinch to zoom."
        setBackgroundColor(BG)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.setSupportMultipleWindows(false)
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val url = request.url
                if (url.scheme == "https" && url.host == "crimp360.invalid" && url.port == -1) {
                    val file = url.pathSegments.singleOrNull()
                    val type = when (file) {
                        "index.html" -> "text/html"
                        "viewer.js" -> "application/javascript"
                        "captain-fingerwood-180.glb" -> "model/gltf-binary"
                        else -> null
                    }
                    if (type != null) {
                        return WebResourceResponse(type, if (file == "captain-fingerwood-180.glb") null else "UTF-8",
                            context.assets.open("board/$file"))
                    }
                }
                return WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(),
                    ByteArrayInputStream(ByteArray(0)))
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (url != MODEL_URL) return
                ready = true
                applyWorkoutInset()
                applyPose()
                applyActivity()
            }
        }
        loadUrl(MODEL_URL)
    }

    fun show(
        position: Position, exercise: Exercise? = null, autoRotate: Boolean = false, workout: Boolean = false,
        demonstrate: Boolean = false,
        loopAdjustment: Boolean = false, hanging: Boolean = false,
    ) {
        val reducedMotion = !ValueAnimator.areAnimatorsEnabled()
        if (lastPosition == position && lastExercise == exercise &&
            lastAutoRotate == autoRotate && lastWorkout == workout && lastDemonstration == demonstrate &&
            lastLoopAdjustment == loopAdjustment && lastHanging == hanging && lastReducedMotion == reducedMotion) return
        if (demonstrate && (!lastDemonstration || lastPosition != position)) demonstration++
        lastPosition = position
        lastExercise = exercise
        lastAutoRotate = autoRotate
        lastWorkout = workout
        lastDemonstration = demonstrate
        lastLoopAdjustment = loopAdjustment
        lastHanging = hanging
        lastReducedMotion = reducedMotion
        val next = JSONObject().put("deep", position == Position.DEEP)
            .put("autoRotate", autoRotate).put("workout", workout).put("demonstration", demonstration)
            .put("loopAdjustment", loopAdjustment).put("hanging", hanging).put("reducedMotion", reducedMotion)
        val grip = exercise?.takeIf { it.issue() == null }?.grip
        if (grip != null) {
            next.put("grip", JSONObject()
                .put("x", grip.xMillimeters / 1000.0).put("inset", grip.inset))
        }
        pose = next
        applyPose()
    }

    fun setActive(active: Boolean) {
        if (this.active == active) return
        this.active = active
        applyActivity()
    }

    fun setWorkoutInset(fraction: Float) {
        if (workoutInset == fraction) return
        workoutInset = fraction
        applyWorkoutInset()
    }

    private fun applyWorkoutInset() {
        if (ready) evaluateJavascript("window.setWorkoutBoardInset?.($workoutInset)", null)
    }

    private fun applyActivity() {
        if (!ready) return
        if (active) onResume()
        evaluateJavascript("window.setBoardViewerActive?.($active)", null)
        if (!active) onPause()
    }

    private fun applyPose() {
        if (ready) evaluateJavascript("window.setBoardPose?.($pose)", null)
    }

    private companion object {
        const val MODEL_URL = "https://crimp360.invalid/index.html"
    }
}

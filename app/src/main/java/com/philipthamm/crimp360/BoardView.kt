package com.philipthamm.crimp360

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

@SuppressLint("SetJavaScriptEnabled")
internal class BoardView(context: Context) : WebView(context) {
    private var ready = false
    private var active = true
    private var playHomeIntro = false
    private var lastPosition = Position.SHORT
    private var lastExercise: Exercise? = null
    private var lastHome = false
    private var lastWorkout = false
    private var lastLoopAdjustment = false
    private var lastHanging = false
    private var lastPreviewPhase: String? = null
    private var lastReducedMotion = false
    private var workoutInset = 0f
    private var pose = JSONObject().put("deep", false)

    init {
        contentDescription = "Interactive hangboard. Drag to rotate and pinch to zoom."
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
                        "training-board.glb", "grip-block.glb" -> "model/gltf-binary"
                        else -> null
                    }
                    if (type != null) {
                        return WebResourceResponse(type, if (type == "model/gltf-binary") null else "UTF-8",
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
        position: Position, exercise: Exercise? = null, home: Boolean = false, workout: Boolean = false,
        loopAdjustment: Boolean = false, hanging: Boolean = false, previewPhase: String? = null,
    ) {
        val reducedMotion = !ValueAnimator.areAnimatorsEnabled()
        if (lastPosition == position && lastExercise == exercise &&
            lastHome == home && lastWorkout == workout &&
            lastLoopAdjustment == loopAdjustment && lastHanging == hanging &&
            lastPreviewPhase == previewPhase && lastReducedMotion == reducedMotion) return
        lastPosition = position
        lastExercise = exercise
        lastHome = home
        lastWorkout = workout
        lastLoopAdjustment = loopAdjustment
        lastHanging = hanging
        lastPreviewPhase = previewPhase
        lastReducedMotion = reducedMotion
        contentDescription = "Interactive ${position.board.label}. Drag to rotate and pinch to zoom."
        val next = JSONObject().put("deep", position == Position.DEEP)
            .put("blockPose", position.blockPose)
            .put("home", home).put("workout", workout)
            .put("loopAdjustment", loopAdjustment).put("hanging", hanging).put("reducedMotion", reducedMotion)
            .put("previewPhase", previewPhase)
        exercise?.takeIf { it.issue() == null }?.grip?.let { next.put("grip", gripPose(it)) }
        if (home) {
            next.put("grips", JSONArray(Grip.selectable(BoardType.TRAINING).map {
                gripPose(it).put("deep", it.position == Position.DEEP)
            }))
        }
        pose = next
        applyPose()
    }

    private fun gripPose(grip: Grip) = JSONObject()
        .put("x", grip.xMillimeters / 1000.0).put("label", grip.title)

    fun setActive(active: Boolean, playHomeIntro: Boolean = false) {
        if (this.active == active && !playHomeIntro) return
        this.active = active
        this.playHomeIntro = active && playHomeIntro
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
        evaluateJavascript("window.setBoardViewerActive?.($active, $playHomeIntro)", null)
        playHomeIntro = false
        if (!active) onPause()
    }

    private fun applyPose() {
        if (ready) evaluateJavascript("window.setBoardPose?.($pose)", null)
    }

    private companion object {
        const val MODEL_URL = "https://crimp360.invalid/index.html"
    }
}

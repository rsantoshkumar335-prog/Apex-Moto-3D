package com.example.engine

import android.annotation.SuppressLint
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("ClickableViewAccessibility")
@Composable
fun RaceSurfaceView(
    renderer: RaceRenderer,
    modifier: Modifier = Modifier,
    enableOrbitDrag: Boolean = false
) {
    val context = LocalContext.current
    val glView = remember {
        GLSurfaceView(context).apply {
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            if (enableOrbitDrag) {
                var lastX = 0f
                setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            lastX = event.x
                            renderer.garageAutoSpin = false
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = event.x - lastX
                            lastX = event.x
                            renderer.garageOrbitYawDeg += dx * 0.45f
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            renderer.garageAutoSpin = true
                            true
                        }
                        else -> false
                    }
                }
            }
        }
    }

    DisposableEffect(glView) {
        glView.onResume()
        onDispose {
            glView.onPause()
        }
    }

    AndroidView(
        factory = { glView },
        modifier = modifier
    )
}

package com.riz.player

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.PlayerView

class PlayerActivity : AppCompatActivity() {
    private lateinit var player: ExoPlayer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())

        val uri = intent.data
        if (uri == null) {
            Toast.makeText(this, "File video tidak ditemukan", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val extractorsFactory = DefaultExtractorsFactory().apply {
            setConstantBitrateSeekingEnabled(true)
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(this, extractorsFactory)

        val codecSelector = MediaCodecSelector { mimeType, requiresSecure, requiresTunneling ->
            val decoders = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, requiresSecure, requiresTunneling).toMutableList()
            val swDecoders = MediaCodecUtil.getDecoderInfos(mimeType, false, false)
                .filter { it.name.startsWith("c2.android.") || it.name.startsWith("OMX.google.") }
            for (sw in swDecoders) {
                if (decoders.none { it.name == sw.name }) {
                    decoders.add(sw)
                }
            }
            decoders
        }

        val renderersFactory = DefaultRenderersFactory(this)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setMediaCodecSelector(codecSelector)

        player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        val view = PlayerView(this).also { it.player = player }
        val hud = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 18f
            setPadding(52, 24, 52, 24)
            apply3DGlass(48f, 24f)
            visibility = View.GONE
        }

        val hideHud = Runnable { hud.visibility = View.GONE }
        fun flash(text: String, autoHide: Boolean = true) {
            hud.text = text
            hud.visibility = View.VISIBLE
            hud.removeCallbacks(hideHud)
            if (autoHide) hud.postDelayed(hideHud, 700)
        }

        val rotateBtn = TextView(this).apply {
            text = "⤢"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            apply3DGlass(36f, 16f)
            setOnClickListener {
                val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                requestedOrientation = if (isLandscape) {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
                flash(if (isLandscape) "Portrait" else "Landscape")
            }
        }

        view.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { visibility ->
            rotateBtn.visibility = visibility
        })

        setContentView(FrameLayout(this).apply {
            addView(view)
            addView(hud, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = 120 })
            addView(rotateBtn, FrameLayout.LayoutParams(110, 110, Gravity.TOP or Gravity.END).apply {
                topMargin = 72
                marginEnd = 48
            })
        })

        val audio = getSystemService(AudioManager::class.java)
        val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        var volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
        var brightness = 0.5f

        val gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (view.isControllerFullyVisible) view.hideController() else view.showController()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                val forward = e.x >= view.width / 2
                player.seekTo((player.currentPosition + if (forward) 10_000 else -10_000).coerceAtLeast(0))
                flash(if (forward) "+10s" else "-10s")
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                player.setPlaybackSpeed(2f)
                flash("2x >>", autoHide = false)
            }

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                val delta = dy / view.height
                if ((e1?.x ?: 0f) < view.width / 2) {
                    volume = (volume + delta * maxVolume).coerceIn(0f, maxVolume.toFloat())
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume.toInt(), 0)
                    flash("Volume ${(volume * 100 / maxVolume).toInt()}%")
                } else {
                    brightness = (brightness + delta).coerceIn(0.01f, 1f)
                    window.attributes = window.attributes.also { it.screenBrightness = brightness }
                    flash("Brightness ${(brightness * 100).toInt()}%")
                }
                return true
            }
        })

        view.setOnTouchListener { _, e ->
            gestures.onTouchEvent(e)
            if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) {
                if (player.playbackParameters.speed != 1f) {
                    player.setPlaybackSpeed(1f)
                    hud.visibility = View.GONE
                }
            }
            true
        }

        player.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    if (videoSize.width > videoSize.height) {
                        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val cause = error.cause?.message ?: error.message
                Toast.makeText(this@PlayerActivity, "Codec error: $cause", Toast.LENGTH_LONG).show()
            }
        })

        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        player.play()
    }

    override fun onStop() {
        player.pause()
        super.onStop()
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }
}

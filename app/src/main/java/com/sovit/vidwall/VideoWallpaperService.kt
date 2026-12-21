package com.sovit.vidwall

import android.content.SharedPreferences
import android.media.MediaPlayer
import android.service.wallpaper.WallpaperService
import android.view.Surface
import android.view.SurfaceHolder
import java.io.File

/** 저장된 동영상을 홈 화면 라이브 배경으로 반복 재생하는 월페이퍼 서비스. */
class VideoWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = VideoEngine()

    private inner class VideoEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {
        private var player: MediaPlayer? = null
        private var visible = false
        private var surface: Surface? = null
        private val prefs = getSharedPreferences(VideoRepo.PREFS, MODE_PRIVATE)

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            prefs.registerOnSharedPreferenceChangeListener(this)
        }

        override fun onDestroy() {
            prefs.unregisterOnSharedPreferenceChangeListener(this)
            releasePlayer()
            super.onDestroy()
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            surface = holder.surface
            startPlayer()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            surface = holder.surface
            startPlayer()
            // 화면 크기/비율(회전·폴더블 펼침)이 바뀌어도 가운데 기준 꽉 채움 유지
            try {
                player?.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING)
            } catch (_: Throwable) {
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            releasePlayer()
            surface = null
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            if (visible) startPlayer() else pausePlayer()
        }

        override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
            if (key == VideoRepo.KEY_CURRENT) restart()
        }

        private fun currentFile(): File? {
            val p = prefs.getString(VideoRepo.KEY_CURRENT, null) ?: return null
            val f = File(p)
            return if (f.exists() && f.length() > 0) f else null
        }

        /**
         * 재생 시작.
         * - 플레이어가 없으면 새로 만든다(준비 → start).
         * - 플레이어가 이미 있으면(일시정지 상태) 이어서 재생만 한다.
         * 기존 구현은 pause 뒤 visible=true가 되어도 player != null 이라 재개하지 않아
         * 홈 화면에 첫 프레임에서 멈춘 정지 화면처럼 보였다.
         */
        private fun startPlayer() {
            if (!visible) return
            val existing = player
            if (existing != null) {
                try {
                    if (!existing.isPlaying) existing.start()
                    return
                } catch (_: Throwable) {
                    releasePlayer()
                }
            }
            val s = surface ?: return
            if (!s.isValid) return
            val f = currentFile() ?: return
            try {
                val mp = MediaPlayer()
                mp.setSurface(s)
                mp.setDataSource(f.absolutePath)
                mp.setLooping(true)
                mp.setVolume(0f, 0f)
                mp.prepare()
                try {
                    mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING)
                } catch (_: Throwable) {}
                mp.start()
                player = mp
            } catch (t: Throwable) {
                try { player?.release() } catch (_: Throwable) {}
                player = null
            }
        }

        private fun pausePlayer() {
            try { player?.pause() } catch (_: Throwable) {}
        }

        private fun releasePlayer() {
            try { player?.release() } catch (_: Throwable) {}
            player = null
        }

        private fun restart() {
            releasePlayer()
            if (visible) startPlayer()
        }
    }
}

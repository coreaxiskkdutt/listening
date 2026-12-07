package com.kitsumed.shizucallrecorder

import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kitsumed.shizucallrecorder.core.Constants
import com.kitsumed.shizucallrecorder.core.RecordingsRepository
import com.kitsumed.shizucallrecorder.core.ShizukuController
import com.kitsumed.shizucallrecorder.databinding.ActivityMainBinding
import com.kitsumed.shizucallrecorder.ui.RecordingsAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: RecordingsAdapter

    private var player: MediaPlayer? = null
    private var playingPath: String? = null
    private var refreshJob: Job? = null
    private val handler = Handler(Looper.getMainLooper())
    private val progressRunnable = object : Runnable {
        override fun run() {
            val current = player
            val path = playingPath
            if (current != null && path != null && current.isPlaying) {
                adapter.setProgress(path, current.currentPosition / 1000)
                handler.postDelayed(this, 500L)
            }
        }
    }

    private val fallbackPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) ShizukuController.startMonitor()
        refreshList()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = RecordingsAdapter(
            onPlayToggle = { togglePlayback(it) },
            onSeek = { item, progress ->
                val path = item.file.absolutePath
                if (playingPath == path) {
                    player?.seekTo(progress * 1000)
                    adapter.setProgress(path, progress)
                }
            },
            onShare = { share(it) },
            onDelete = { confirmDelete(it) }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter

        binding.masterSwitch.isChecked = ShizukuController.isMasterEnabled()
        binding.masterSwitch.setOnCheckedChangeListener { _, enabled ->
            ShizukuController.setMasterEnabled(enabled)
        }
        binding.statusCard.setOnClickListener {
            if (ShizukuController.status.value != ShizukuController.Status.ACTIVE) {
                ShizukuController.retry()
            }
        }

        observeState()

        // Always request the normal runtime set: mic fallback must work even when
        // Shizuku is installed but the user declines its permission.
        val missing = Constants.fallbackPermissions().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) fallbackPermissions.launch(missing.toTypedArray())
    }

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { ShizukuController.status.collect { renderStatus() } }
                launch { ShizukuController.isRecording.collect { renderStatus() } }
                launch { ShizukuController.captureMode.collect { renderStatus() } }
                launch { RecordingsRepository.version.collect { refreshList() } }
            }
        }
    }

    private fun renderStatus() {
        val status = ShizukuController.status.value
        val recording = ShizukuController.isRecording.value
        val micMode = ShizukuController.captureMode.value == ShizukuController.CaptureMode.MIC
        val color: Int
        val primary: String
        val secondary: String

        when (status) {
            ShizukuController.Status.ACTIVE -> {
                color = ContextCompat.getColor(this, R.color.status_green)
                if (recording) {
                    primary = getString(
                        if (micMode) R.string.status_recording_mic else R.string.status_recording_active
                    )
                    secondary = primary
                } else {
                    primary = getString(R.string.status_active)
                    secondary = getString(
                        if (micMode) R.string.status_hint_mic else R.string.status_hint_active
                    )
                }
            }

            ShizukuController.Status.REQUESTING -> {
                color = ContextCompat.getColor(this, R.color.status_amber)
                primary = getString(R.string.status_requesting)
                secondary = getString(R.string.status_hint_active)
            }

            ShizukuController.Status.DISCONNECTED -> {
                color = ContextCompat.getColor(this, R.color.status_red)
                primary = getString(R.string.status_disconnected)
                secondary = getString(R.string.status_hint_disconnected)
            }
        }

        binding.statusDot.backgroundTintList =
            android.content.res.ColorStateList.valueOf(color)
        binding.statusText.text = primary
        binding.statusHint.text = secondary
    }

    private fun refreshList() {
        refreshJob?.cancel()
        refreshJob = lifecycleScope.launch {
            // Listing reads every file's duration; keep it off the main thread.
            val list = withContext(Dispatchers.IO) { RecordingsRepository.list() }
            if (isDestroyed) return@launch
            adapter.submit(list)
            binding.emptyView.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun togglePlayback(item: RecordingsRepository.Recording) {
        val path = item.file.absolutePath
        val current = player
        if (playingPath == path && current != null) {
            if (current.isPlaying) {
                current.pause()
                adapter.setProgress(path, current.currentPosition / 1000)
                handler.removeCallbacks(progressRunnable)
                adapter.setPlaying(path, false)
            } else {
                current.start()
                adapter.setPlaying(path, true)
                handler.removeCallbacks(progressRunnable)
                handler.post(progressRunnable)
            }
            return
        }

        releasePlayer()
        return try {
            val mediaPlayer = MediaPlayer()
            mediaPlayer.setDataSource(path)
            mediaPlayer.prepare()
            mediaPlayer.setOnCompletionListener { releasePlayer() }
            mediaPlayer.start()
            player = mediaPlayer
            playingPath = path
            adapter.setProgress(path, 0)
            adapter.setPlaying(path, true)
            handler.removeCallbacks(progressRunnable)
            handler.post(progressRunnable)
            Unit
        } catch (t: Throwable) {
            Log.e(TAG, "Playback failed", t)
            releasePlayer()
        }
    }

    private fun releasePlayer() {
        handler.removeCallbacks(progressRunnable)
        player?.release()
        player = null
        playingPath = null
        adapter.setPlaying(null, false)
    }

    private fun share(item: RecordingsRepository.Recording) {
        val uri = FileProvider.getUriForFile(
            this,
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            item.file
        )
        val mime = when (item.file.extension.lowercase()) {
            "m4a", "mp4", "aac" -> "audio/mp4"
            "ogg", "opus" -> "audio/ogg"
            else -> "audio/wav"
        }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(sendIntent, getString(R.string.share)))
    }

    private fun confirmDelete(item: RecordingsRepository.Recording) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete_title)
            .setMessage(getString(R.string.delete_message, item.label))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                if (playingPath == item.file.absolutePath) releasePlayer()
                RecordingsRepository.delete(this, item.file)
                refreshList()
            }
            .show()
    }

    override fun onResume() {
        super.onResume()
        ShizukuController.onActivityResume(this)
        refreshList()
    }

    override fun onPause() {
        ShizukuController.onActivityPause(this)
        super.onPause()
    }

    override fun onDestroy() {
        releasePlayer()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "ShizuRecorder.UI"
    }
}

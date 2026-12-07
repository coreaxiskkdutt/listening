package com.kitsumed.shizucallrecorder.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.SeekBar
import androidx.recyclerview.widget.RecyclerView
import com.kitsumed.shizucallrecorder.R
import com.kitsumed.shizucallrecorder.core.RecordingsRepository
import com.kitsumed.shizucallrecorder.databinding.ItemRecordingBinding

class RecordingsAdapter(
    private val onPlayToggle: (RecordingsRepository.Recording) -> Unit,
    private val onSeek: (RecordingsRepository.Recording, Int) -> Unit,
    private val onShare: (RecordingsRepository.Recording) -> Unit,
    private val onDelete: (RecordingsRepository.Recording) -> Unit
) : RecyclerView.Adapter<RecordingsAdapter.ViewHolder>() {

    private var items: List<RecordingsRepository.Recording> = emptyList()
    private var playingPath: String? = null
    private var isPlaying = false
    private val progressByPath = mutableMapOf<String, Int>()

    fun submit(list: List<RecordingsRepository.Recording>) {
        items = list
        progressByPath.keys.retainAll(list.map { it.file.absolutePath }.toSet())
        notifyDataSetChanged()
    }

    fun setPlaying(path: String?, playing: Boolean) {
        playingPath = path
        isPlaying = playing
        notifyDataSetChanged()
    }

    fun setProgress(path: String, progressSeconds: Int) {
        progressByPath[path] = progressSeconds
        val index = items.indexOfFirst { it.file.absolutePath == path }
        if (index >= 0) notifyItemChanged(index, ProgressPayload(progressSeconds))
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemRecordingBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        val isCurrent = item.file.absolutePath == playingPath

        holder.binding.titleText.text = item.label
        holder.binding.metaText.text = holder.itemView.context.getString(
            R.string.recording_meta,
            RecordingsRepository.formatDate(item.timestampMillis),
            RecordingsRepository.formatTime(item.timestampMillis),
            RecordingsRepository.formatDuration(item.durationMillis)
        )
        holder.binding.playButton.setImageResource(
            if (isCurrent && isPlaying) R.drawable.ic_pause else R.drawable.ic_play
        )
        holder.binding.seekBar.max = maxOf(1, (item.durationMillis / 1000).toInt())
        holder.binding.seekBar.progress = progressByPath[item.file.absolutePath] ?: 0

        holder.binding.playButton.setOnClickListener { onPlayToggle(item) }
        holder.binding.shareButton.setOnClickListener { onShare(item) }
        holder.binding.deleteButton.setOnClickListener { onDelete(item) }
        holder.binding.seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) onSeek(item, progress)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        val payload = payloads.firstOrNull() as? ProgressPayload
        if (payload != null) {
            holder.binding.seekBar.progress = payload.progressSeconds
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    override fun getItemCount(): Int = items.size

    class ViewHolder(val binding: ItemRecordingBinding) : RecyclerView.ViewHolder(binding.root)

    private data class ProgressPayload(val progressSeconds: Int)
}

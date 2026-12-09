package com.github.pandeiro.tempore.genre

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.eddyizm.tempus.databinding.ItemShuffleAllBinding

/**
 * One-row header for the genre album page (spec §9.3): "Shuffle all" plus the
 * album count. Fork-owned, compiled into the app module from tempore/src.
 */
class ShuffleAllHeaderAdapter(
    private val onClick: Runnable,
) : RecyclerView.Adapter<ShuffleAllHeaderAdapter.ViewHolder>() {

    private var subtitle: String = ""

    fun setSubtitle(text: String) {
        if (subtitle == text) return
        subtitle = text
        notifyItemChanged(0)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(ItemShuffleAllBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(subtitle, onClick)
    }

    override fun getItemCount(): Int = 1

    class ViewHolder(private val item: ItemShuffleAllBinding) : RecyclerView.ViewHolder(item.root) {
        fun bind(subtitle: String, onClick: Runnable) {
            item.shuffleSubtitle.text = subtitle
            item.shuffleSubtitle.visibility = if (subtitle.isEmpty()) View.GONE else View.VISIBLE
            item.root.setOnClickListener { onClick.run() }
        }
    }
}

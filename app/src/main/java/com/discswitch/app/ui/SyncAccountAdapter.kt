package com.discswitch.app.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.discswitch.app.R
import com.discswitch.app.data.DiscordAccount
import com.discswitch.app.databinding.ItemSyncAccountBinding
import com.discswitch.app.web.AccountChannelStatus
import com.discswitch.app.web.ChannelReadiness

data class SyncAccountRow(
    val account: DiscordAccount,
    val status: AccountChannelStatus,
    val isSelected: Boolean
)

class SyncAccountAdapter(
    private val onSwitchChannelClick: (DiscordAccount) -> Unit,
    private val onToggleSelected: (DiscordAccount, Boolean) -> Unit
) : RecyclerView.Adapter<SyncAccountAdapter.SyncViewHolder>() {

    private var rows: List<SyncAccountRow> = emptyList()

    fun submitList(newRows: List<SyncAccountRow>) {
        rows = newRows
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SyncViewHolder {
        val binding = ItemSyncAccountBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return SyncViewHolder(binding)
    }

    override fun onBindViewHolder(holder: SyncViewHolder, position: Int) {
        holder.bind(rows[position])
    }

    override fun getItemCount(): Int = rows.size

    inner class SyncViewHolder(
        private val binding: ItemSyncAccountBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(row: SyncAccountRow) {
            val context = binding.root.context
            val account = row.account
            val status = row.status

            binding.tvSyncAccountName.text = account.name
            binding.tvSyncAvatarInitials.text = account.initials()

            val avatarColor = runCatching { Color.parseColor(account.colorHex) }
                .getOrDefault(Color.parseColor("#5865F2"))
            binding.tvSyncAvatarInitials.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(avatarColor)
            }

            val (badgeText, badgeTextColor, badgeBgColor) = when (status.readiness) {
                ChannelReadiness.READY -> Triple(
                    context.getString(R.string.sync_status_ready),
                    Color.parseColor("#57F287"),
                    Color.parseColor("#2457F287")
                )
                ChannelReadiness.LOADING -> Triple(
                    context.getString(R.string.sync_status_loading),
                    Color.parseColor("#FAA61A"),
                    Color.parseColor("#26FAA61A")
                )
                ChannelReadiness.NOT_CREATED -> Triple(
                    context.getString(R.string.sync_status_not_created),
                    Color.parseColor("#B5BAC1"),
                    Color.parseColor("#26B5BAC1")
                )
                ChannelReadiness.NO_CHANNEL_OR_LOGIN -> Triple(
                    context.getString(R.string.sync_status_no_channel),
                    Color.parseColor("#ED4245"),
                    Color.parseColor("#26ED4245")
                )
            }

            binding.tvSyncStatusBadge.text = badgeText
            binding.tvSyncStatusBadge.setTextColor(badgeTextColor)
            binding.tvSyncStatusBadge.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12f * context.resources.displayMetrics.density
                setColor(badgeBgColor)
            }

            val channelText = when {
                status.channelLabel.isNotBlank() -> context.getString(
                    R.string.sync_channel_current,
                    status.channelLabel
                )
                status.readiness == ChannelReadiness.READY ->
                    context.getString(R.string.sync_channel_ready_unknown)
                status.readiness == ChannelReadiness.NO_CHANNEL_OR_LOGIN ->
                    context.getString(R.string.sync_channel_tap_to_pick)
                else -> context.getString(R.string.sync_channel_waiting_load)
            }
            binding.tvSyncChannelName.text = channelText

            binding.cbSyncSelected.setOnCheckedChangeListener(null)
            binding.cbSyncSelected.isChecked = row.isSelected
            binding.cbSyncSelected.setOnCheckedChangeListener { _, isChecked ->
                onToggleSelected(account, isChecked)
            }

            binding.root.setOnClickListener {
                onSwitchChannelClick(account)
            }
        }
    }
}

package com.discswitch.app.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.discswitch.app.data.DiscordAccount
import com.discswitch.app.databinding.ItemAccountBinding

class AccountAdapter(
    private val onSelect: (DiscordAccount) -> Unit,
    private val onMoreOptions: (DiscordAccount, View) -> Unit
) : RecyclerView.Adapter<AccountAdapter.AccountViewHolder>() {

    private var accounts: List<DiscordAccount> = emptyList()
    private var activeAccountId: String? = null

    fun submitList(newAccounts: List<DiscordAccount>, activeId: String) {
        accounts = newAccounts
        activeAccountId = activeId
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AccountViewHolder {
        val binding = ItemAccountBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return AccountViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AccountViewHolder, position: Int) {
        holder.bind(accounts[position], accounts[position].id == activeAccountId)
    }

    override fun getItemCount(): Int = accounts.size

    inner class AccountViewHolder(
        private val binding: ItemAccountBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(account: DiscordAccount, isActive: Boolean) {
            binding.tvAccountName.text = account.name
            binding.tvAvatarInitials.text = account.initials()

            val badgeColor = runCatching { Color.parseColor(account.colorHex) }
                .getOrDefault(Color.parseColor("#5865F2"))
            val avatarBg = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(badgeColor)
            }
            binding.tvAvatarInitials.background = avatarBg

            binding.tvActiveBadge.visibility = if (isActive) View.VISIBLE else View.GONE
            binding.root.isSelected = isActive

            binding.root.setOnClickListener { onSelect(account) }
            binding.btnAccountMore.setOnClickListener { onMoreOptions(account, it) }
        }
    }
}

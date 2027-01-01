package com.discswitch.app.data

import org.json.JSONObject
import java.util.UUID

/**
 * Represents an isolated Discord account container backed by a dedicated WebView Profile.
 */
data class DiscordAccount(
    val id: String = UUID.randomUUID().toString().replace("-", "").take(12),
    val name: String,
    val profileName: String = "disc_profile_$id",
    val colorHex: String = DEFAULT_COLORS.first(),
    val createdAt: Long = System.currentTimeMillis()
) {
    fun initials(): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return "D"
        return trimmed.take(2).uppercase()
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("profileName", profileName)
        put("colorHex", colorHex)
        put("createdAt", createdAt)
    }

    companion object {
        val DEFAULT_COLORS = listOf(
            "#5865F2", // Discord Blurple
            "#57F287", // Discord Green
            "#FEE75C", // Discord Yellow
            "#EB459E", // Discord Fuchsia
            "#ED4245", // Discord Red
            "#3BA55C", // Emerald
            "#FAA61A", // Amber
            "#00AFF4"  // Cyan
        )

        fun fromJson(obj: JSONObject): DiscordAccount {
            val id = obj.getString("id")
            return DiscordAccount(
                id = id,
                name = obj.optString("name", "帳號"),
                profileName = obj.optString("profileName", "disc_profile_$id"),
                colorHex = obj.optString("colorHex", DEFAULT_COLORS.first()),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
        }
    }
}

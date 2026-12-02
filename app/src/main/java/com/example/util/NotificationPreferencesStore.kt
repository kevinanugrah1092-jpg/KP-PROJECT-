package com.example.util

import android.content.Context
import com.example.model.NotificationPreferences
import com.example.model.NotificationType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object NotificationPreferencesStore {

    private const val PREFS_NAME = "kp_notification_prefs"
    private const val KEY_NEW_MOVIE = "notif_new_movie"
    private const val KEY_COMMENT_REPLY = "notif_comment_reply"
    private const val KEY_CHAT_MESSAGE = "notif_chat_message"
    private const val KEY_TRANSFER_STATUS = "notif_transfer_status"

    private val _preferences = MutableStateFlow(NotificationPreferences())
    val preferences: StateFlow<NotificationPreferences> = _preferences.asStateFlow()

    @Volatile
    private var loaded = false

    fun load(context: Context): NotificationPreferences {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = NotificationPreferences(
            enableNewMovie = prefs.getBoolean(KEY_NEW_MOVIE, true),
            enableCommentReply = prefs.getBoolean(KEY_COMMENT_REPLY, true),
            enableChatMessage = prefs.getBoolean(KEY_CHAT_MESSAGE, true),
            enableTransferStatus = prefs.getBoolean(KEY_TRANSFER_STATUS, true)
        )
        _preferences.value = current
        loaded = true
        return current
    }

    fun update(context: Context, updated: NotificationPreferences) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_NEW_MOVIE, updated.enableNewMovie)
            .putBoolean(KEY_COMMENT_REPLY, updated.enableCommentReply)
            .putBoolean(KEY_CHAT_MESSAGE, updated.enableChatMessage)
            .putBoolean(KEY_TRANSFER_STATUS, updated.enableTransferStatus)
            .apply()
        _preferences.value = updated
        loaded = true
    }

    fun shouldNotifyForType(context: Context, type: String): Boolean {
        val current = if (loaded) _preferences.value else load(context)
        return isTypeEnabled(current, type)
    }

    fun shouldNotifyTransfer(context: Context): Boolean {
        val current = if (loaded) _preferences.value else load(context)
        return current.enableTransferStatus
    }

    fun isTypeEnabled(prefs: NotificationPreferences, type: String): Boolean {
        return when (type) {
            NotificationType.NEW_MOVIE -> prefs.enableNewMovie
            NotificationType.COMMENT_REPLY -> prefs.enableCommentReply
            NotificationType.CHAT_MESSAGE -> prefs.enableChatMessage
            else -> true
        }
    }
}

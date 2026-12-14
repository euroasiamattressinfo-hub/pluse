package com.example.ui.viewmodel

import com.example.data.model.ChatThread

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class MainTab {
    FEED, PEOPLE, CHAT, PROFILE
}

sealed interface AppDestination {
    data object Tabs : AppDestination
    data class ChatThreadView(val chat: ChatThread) : AppDestination
    data class UserProfileView(val userId: String) : AppDestination
}

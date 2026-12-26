package com.example.data.model

// Additional UI/session models kept separate to avoid touching existing serialized DTOs.
data class AuthSessionState(
    val isSignedIn: Boolean = false,
    val userId: String? = null,
    val email: String? = null,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
)

data class EdgeDraftOutcome(
    val draftText: String,
    val memoriesReferenced: Int,
    val source: String,
)

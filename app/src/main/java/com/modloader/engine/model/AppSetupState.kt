package com.modloader.engine.model

data class AppSetupState(
    val setupComplete: Boolean,
    val activeProfileId: String?
)
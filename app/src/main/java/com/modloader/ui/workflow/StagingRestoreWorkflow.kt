package com.modloader.ui.workflow

import com.modloader.engine.model.AppSetupState
import com.modloader.engine.model.GameProfile
import com.modloader.engine.profile.ProfileRepository

internal interface StagingRestoreRepository {
    fun loadProfiles(): List<GameProfile>
    fun saveProfiles(profiles: List<GameProfile>)
    fun loadSetupState(): AppSetupState
    fun saveSetupState(state: AppSetupState)
}

internal class StagingRestoreRepositoryAdapter(
    private val repository: ProfileRepository
) : StagingRestoreRepository {
    override fun loadProfiles(): List<GameProfile> = repository.loadProfiles()
    override fun saveProfiles(profiles: List<GameProfile>) = repository.saveProfiles(profiles)
    override fun loadSetupState(): AppSetupState = repository.loadSetupState()
    override fun saveSetupState(state: AppSetupState) = repository.saveSetupState(state)
}

internal data class StagingRestoreResult(
    val profiles: List<GameProfile>,
    val restoredProfiles: List<GameProfile>,
    val activeProfileId: String?,
    val setupComplete: Boolean,
    val messages: List<String>
)

/**
 * Merges profiles discovered inside a staging folder into the saved profile
 * list, then makes sure setup is complete and an active profile is selected.
 *
 * Existing entries win; a discovered profile only fills blank fields so a
 * restored folder never overwrites a newer local choice.
 */
internal class StagingRestoreWorkflow {
    fun restore(
        repository: StagingRestoreRepository,
        discovered: List<GameProfile>
    ): StagingRestoreResult {
        val existing = repository.loadProfiles()
        val merged = existing.toMutableList()
        val restored = mutableListOf<GameProfile>()

        for (candidate in discovered) {
            val index = merged.indexOfFirst { it.profileId == candidate.profileId }
            if (index == -1) {
                merged += candidate
                restored += candidate
                continue
            }

            val current = merged[index]
            val filled = current.copy(
                targetDataPath = current.targetDataPath.ifBlank { candidate.targetDataPath },
                targetRootPath = current.targetRootPath.ifBlank { candidate.targetRootPath },
                realDeployEnabled = current.realDeployEnabled || candidate.realDeployEnabled,
                lastDeployedAtMillis = current.lastDeployedAtMillis
                    ?: candidate.lastDeployedAtMillis
            )
            if (filled != current) {
                merged[index] = filled
                restored += filled
            }
        }

        if (restored.isNotEmpty()) {
            repository.saveProfiles(merged)
        }

        val setup = repository.loadSetupState()
        val activeId = pickActiveProfileId(setup, merged)
        val resolvedSetup = if (
            merged.isNotEmpty() &&
            (!setup.setupComplete || setup.activeProfileId != activeId)
        ) {
            AppSetupState(setupComplete = true, activeProfileId = activeId)
                .also(repository::saveSetupState)
        } else {
            setup
        }

        val alreadyPresent = discovered.size - restored.size
        val messages = buildList {
            restored.forEach { profile ->
                val deployment = profile.lastDeployedAtMillis
                    ?.let { "last deployed ${formatTimestamp(it)}" }
                    ?: "no deployment recorded"
                add("Restored ${profile.gameDisplayName} profile ${profile.profileId} ($deployment).")
            }
            if (alreadyPresent > 0) {
                add("Found $alreadyPresent existing profile(s) in the storage folder.")
            }
        }

        return StagingRestoreResult(
            profiles = merged,
            restoredProfiles = restored,
            activeProfileId = resolvedSetup.activeProfileId,
            setupComplete = resolvedSetup.setupComplete,
            messages = messages
        )
    }

    private fun pickActiveProfileId(
        setup: AppSetupState,
        profiles: List<GameProfile>
    ): String? {
        if (profiles.isEmpty()) return null
        val current = setup.activeProfileId
        if (current != null && profiles.any { it.profileId == current }) return current
        return profiles.maxByOrNull { it.lastDeployedAtMillis ?: 0L }?.profileId
            ?: profiles.first().profileId
    }

    private fun formatTimestamp(millis: Long): String =
        java.text.DateFormat.getDateTimeInstance(
            java.text.DateFormat.MEDIUM,
            java.text.DateFormat.SHORT
        ).format(java.util.Date(millis))
}
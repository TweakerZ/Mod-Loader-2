package com.modloader.engine.profile

import com.modloader.engine.deploy.journal.DeploymentJournalRecord
import com.modloader.engine.deploy.journal.DeploymentJournalRepository
import com.modloader.engine.game.GamePlatforms
import com.modloader.engine.model.GameProfile
import org.json.JSONArray
import java.io.File

/** A profile found on disk in the staging folder, with its last deployment. */
data class DiscoveredStagingProfile(
    val profile: GameProfile,
    val lastDeployment: DeploymentJournalRecord?
)

/**
 * Finds profiles that already exist inside a staging folder so they can be
 * restored after the folder is chosen.
 *
 * A profile lives in two directories under the staging root:
 * `<root>/profiles/<profileId>/mods` (the mod library) and
 * `<root>/state/profiles/<profileId>` (its state, including the game folder
 * config and the deployment journal). The profile id encodes the game id, e.g.
 * `oblivion_1730000000000`.
 */
class StagingProfileScanner {

    fun scan(root: File): List<DiscoveredStagingProfile> {
        val keys = linkedSetOf<String>()
        listProfileDirs(File(root, "state/profiles")).forEach { keys += it }
        listProfileDirs(File(root, "profiles")).forEach { keys += it }

        return keys
            .mapNotNull { key -> discover(root, key) }
            .sortedWith(
                compareByDescending<DiscoveredStagingProfile> {
                    it.lastDeployment?.completedAtEpochMillis
                        ?: it.lastDeployment?.startedAtEpochMillis
                        ?: 0L
                }.thenBy { it.profile.profileId }
            )
    }

    private fun listProfileDirs(directory: File): List<String> =
        directory.listFiles()
            ?.filter { it.isDirectory }
            ?.map { it.name }
            ?.filter { it.isNotBlank() }
            .orEmpty()

    private fun discover(root: File, key: String): DiscoveredStagingProfile? {
        val gameId = gameIdFor(key) ?: return null
        val stateDir = File(root, "state/profiles/$key")
        val config = readGameConfig(stateDir, gameId)
        val journal = readJournal(stateDir, gameId)

        val profile = GameProfile(
            profileId = key,
            profileName = "${GamePlatforms.displayName(gameId)} Profile",
            gameId = gameId,
            gameDisplayName = GamePlatforms.displayName(gameId),
            targetDataPath = config?.targetDataPath.orEmpty(),
            realDeployEnabled = config?.realDeployEnabled ?: false,
            targetRootPath = config?.targetRootPath.orEmpty(),
            dataPathReselectionRequired = false,
            rootPathReselectionRequired = false,
            iniPresetId = null,
            lastDeployedAtMillis = journal?.completedAtEpochMillis
                ?: journal?.startedAtEpochMillis
        )
        return DiscoveredStagingProfile(profile = profile, lastDeployment = journal)
    }

    /** The profile id is `<gameId>_<millis>`, and ids like `fallout_3` contain `_`. */
    private fun gameIdFor(profileId: String): String? =
        GamePlatforms.ids.firstOrNull { gameId ->
            profileId == gameId || profileId.startsWith("${gameId}_")
        }

    private fun readGameConfig(stateDir: File, gameId: String): StoredGameConfig? {
        val file = File(stateDir, "game_deployment_configs.json")
        if (!file.isFile) return null
        return runCatching {
            val array = JSONArray(file.readText())
            (0 until array.length())
                .map { array.getJSONObject(it) }
                .firstOrNull { it.optString("gameId") == gameId }
                ?.let { obj ->
                    StoredGameConfig(
                        targetDataPath = obj.optString("targetDataPath").trim(),
                        targetRootPath = obj.optString("targetRootPath").trim(),
                        realDeployEnabled = obj.optBoolean("realDeployEnabled", false)
                    )
                }
        }.getOrNull()
    }

    private fun readJournal(stateDir: File, gameId: String): DeploymentJournalRecord? {
        val file = File(stateDir, "deployment_journal_${gameId}.json")
        if (!file.isFile) return null
        return runCatching { DeploymentJournalRepository(file).load() }.getOrNull()
    }

    private data class StoredGameConfig(
        val targetDataPath: String,
        val targetRootPath: String,
        val realDeployEnabled: Boolean
    )
}

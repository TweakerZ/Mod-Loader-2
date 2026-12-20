package com.modloader.engine.deploy

import com.modloader.engine.data.CriticalMetadataFile
import org.json.JSONObject
import java.io.File

/**
 * Snapshot of the deployment manifests before the most recent deploy-like
 * operation. Undo reapplies these records so the target returns to the state
 * recorded before that operation.
 */
data class DeploymentUndoSnapshot(
    val schemaVersion: Int = 1,
    val gameId: String,
    val profileId: String,
    val capturedAtEpochMillis: Long,
    val dataManifestText: String?,
    val rootManifestText: String?
)

class DeploymentUndoRepository(private val file: File) {
    private val metadataFile = CriticalMetadataFile(file)

    fun load(): DeploymentUndoSnapshot? {
        val text = metadataFile.read() ?: return null
        return try {
            decode(text)
        } catch (_: Exception) {
            null
        }
    }

    fun save(snapshot: DeploymentUndoSnapshot) {
        metadataFile.replace(toJson(snapshot).toString(2))
    }

    fun clear() {
        if (file.exists()) file.delete()
    }

    internal fun decode(text: String): DeploymentUndoSnapshot {
        val json = JSONObject(text)
        val version = json.optInt("schemaVersion", 1)
        require(version == 1) { "Unsupported deployment undo snapshot version: $version" }
        return DeploymentUndoSnapshot(
            schemaVersion = version,
            gameId = json.getString("gameId"),
            profileId = json.getString("profileId"),
            capturedAtEpochMillis = json.getLong("capturedAtEpochMillis"),
            dataManifestText = json.nullableString("dataManifestText"),
            rootManifestText = json.nullableString("rootManifestText")
        )
    }

    private fun toJson(snapshot: DeploymentUndoSnapshot): JSONObject = JSONObject().apply {
        put("schemaVersion", snapshot.schemaVersion)
        put("gameId", snapshot.gameId)
        put("profileId", snapshot.profileId)
        put("capturedAtEpochMillis", snapshot.capturedAtEpochMillis)
        put("dataManifestText", snapshot.dataManifestText ?: JSONObject.NULL)
        put("rootManifestText", snapshot.rootManifestText ?: JSONObject.NULL)
    }

    private fun JSONObject.nullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).takeIf { it.isNotBlank() }
    }
}

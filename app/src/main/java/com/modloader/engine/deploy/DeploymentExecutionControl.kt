package com.modloader.engine.deploy

import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/** Progress at a safe per-file boundary during a deployment or undo. */
data class DeploymentProgress(
    val phase: String,
    val completedOperations: Int,
    val totalOperations: Int,
    val currentPath: String? = null
) {
    val fraction: Float
        get() = if (totalOperations <= 0) 0f else {
            completedOperations.toFloat() / totalOperations.toFloat()
        }

    fun toTitleText(): String = buildString {
        append(phase)
        if (totalOperations > 0) append(" ($completedOperations/$totalOperations)")
    }

    fun toStatusText(): String = buildString {
        append(toTitleText())
        currentPath?.let { path -> append(": $path") }
    }
}

class DeploymentCancelledException(
    val completedOperations: Int,
    val totalOperations: Int
) : IOException(
    "Deployment cancelled after $completedOperations of $totalOperations operations. " +
        "Use Retry Deploy or Undo Last Deploy to finish recovery."
)

/**
 * Shared cancellation flag between the UI and the background deploy job.
 * Cancellation is only observed at safe per-file boundaries.
 */
class DeploymentCancellationController {
    private val cancelled = AtomicBoolean(false)

    fun reset() {
        cancelled.set(false)
    }

    fun cancel() {
        cancelled.set(true)
    }

    fun isCancelled(): Boolean = cancelled.get()
}

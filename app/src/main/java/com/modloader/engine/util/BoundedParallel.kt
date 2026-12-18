package com.modloader.engine.util

import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Bounded, deterministic parallel map for independent local file work. Results
 * preserve input order and failures are rethrown in input order.
 */
internal object BoundedParallel {
    private const val MAX_WORKERS = 4

    private val workerCount: Int = Runtime.getRuntime()
        .availableProcessors()
        .coerceIn(1, MAX_WORKERS)

    private val executor: ExecutorService by lazy {
        Executors.newFixedThreadPool(workerCount) { runnable ->
            Thread(runnable, "ml2-io-worker").apply { isDaemon = true }
        }
    }

    fun <T, R> map(items: List<T>, transform: (T) -> R): List<R> {
        if (items.isEmpty()) return emptyList()
        if (items.size == 1) return listOf(transform(items.single()))

        val futures = items.map { item ->
            executor.submit(Callable { transform(item) })
        }

        val results = ArrayList<R>(items.size)
        try {
            for (future in futures) {
                results.add(future.get())
            }
        } catch (failure: ExecutionException) {
            futures.forEach { it.cancel(true) }
            val cause = failure.cause ?: failure
            throw when (cause) {
                is RuntimeException -> cause
                is Error -> cause
                else -> RuntimeException(cause)
            }
        } catch (failure: InterruptedException) {
            futures.forEach { it.cancel(true) }
            Thread.currentThread().interrupt()
            throw RuntimeException("Parallel work interrupted", failure)
        }
        return results
    }
}

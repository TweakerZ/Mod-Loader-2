package com.loot.android

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * Hands `CURRENT_GAME` broadcasts from [LoaderGameReceiver] to the running
 * screen. Buffered while the app is in the background, delivered on start.
 */
object LoaderGameBus {

    private val _games = MutableSharedFlow<LoaderGame>(extraBufferCapacity = 4)
    val games: SharedFlow<LoaderGame> = _games

    fun publish(game: LoaderGame) {
        _games.tryEmit(game)
    }
}
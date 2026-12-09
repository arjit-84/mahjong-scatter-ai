package com.tiexs.mahjongv5

/**
 * Shared game observation models for TIEXS Universal.
 * These models describe what the screen reader has observed;
 * they do not infer or predict hidden game outcomes.
 */
enum class GameSpeed {
    SLOW, NORMAL, TURBO, UNKNOWN
}

enum class PlayMode {
    AUTO, MANUAL, UNKNOWN
}

data class SymbolPosition(
    val symbolId: String,
    val reel: Int,
    val row: Int
) {
    init {
        require(symbolId.isNotBlank())
        require(reel >= 0)
        require(row >= 0)
    }
}

data class GameRoundObservation(
    val gameId: String,
    val sessionId: String,
    val roundNumber: Long,
    val observedAtEpochMillis: Long,
    val speed: GameSpeed,
    val playMode: PlayMode,
    val symbols: List<SymbolPosition>
) {
    init {
        require(gameId.isNotBlank())
        require(sessionId.isNotBlank())
        require(roundNumber > 0)
        require(observedAtEpochMillis > 0)
    }
}

data class SymbolCount(
    val symbolId: String,
    val occurrences: Int
)

data class PositionCount(
    val symbolId: String,
    val reel: Int,
    val row: Int,
    val occurrences: Int
)

data class SessionSummary(
    val gameId: String,
    val sessionId: String,
    val totalRounds: Int,
    val symbolCounts: List<SymbolCount>,
    val positionCounts: List<PositionCount>,
    val roundsBySpeed: Map<GameSpeed, Int>,
    val roundsByMode: Map<PlayMode, Int>
)

/**
 * In-memory session collector. Persistence and automatic round detection
 * will be added in a later stage after screen recognition is validated.
 */
class UniversalGameSession(
    val gameId: String,
    val sessionId: String
) {
    private val rounds = mutableListOf<GameRoundObservation>()

    init {
        require(gameId.isNotBlank())
        require(sessionId.isNotBlank())
    }

    @Synchronized
    fun record(observation: GameRoundObservation): Boolean {
        if (observation.gameId != gameId || observation.sessionId != sessionId) {
            return false
        }
        if (rounds.any { it.roundNumber == observation.roundNumber }) {
            return false
        }
        rounds.add(observation)
        rounds.sortBy { it.roundNumber }
        return true
    }

    @Synchronized
    fun summary(): SessionSummary {
        val symbolCounts = rounds
            .flatMap { it.symbols }
            .groupingBy { it.symbolId }
            .eachCount()
            .map { SymbolCount(it.key, it.value) }
            .sortedByDescending { it.occurrences }

        val positionCounts = rounds
            .flatMap { it.symbols }
            .groupingBy { Triple(it.symbolId, it.reel, it.row) }
            .eachCount()
            .map {
                PositionCount(it.key.first, it.key.second, it.key.third, it.value)
            }
            .sortedWith(
                compareBy<PositionCount> { it.reel }
                    .thenBy { it.row }
                    .thenByDescending { it.occurrences }
            )

        return SessionSummary(
            gameId = gameId,
            sessionId = sessionId,
            totalRounds = rounds.size,
            symbolCounts = symbolCounts,
            positionCounts = positionCounts,
            roundsBySpeed = GameSpeed.values().associateWith { speed ->
                rounds.count { it.speed == speed }
            },
            roundsByMode = PlayMode.values().associateWith { mode ->
                rounds.count { it.playMode == mode }
            }
        )
    }

    @Synchronized
    fun clearSession() {
        rounds.clear()
    }
}

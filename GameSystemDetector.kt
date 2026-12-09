package com.tiexs.mahjongv5

/**
 * Conservative classification core for TIEXS Universal.
 * Screen observations alone cannot prove that a game uses RNG.
 */
enum class GameMechanism {
    RNG, NON_RNG, HYBRID, INSUFFICIENT_DATA
}

enum class EvidenceBasis {
    DEVELOPER_DOCUMENTATION,
    OFFICIAL_GAME_RULES,
    CONTROLLED_STATISTICAL_TEST,
    SCREEN_OBSERVATION
}

data class MechanismEvidence(
    val mechanism: GameMechanism,
    val basis: EvidenceBasis,
    val confidence: Float,
    val note: String = ""
) {
    init {
        require(confidence in 0f..1f) { "Confidence must be between 0 and 1" }
        require(mechanism != GameMechanism.INSUFFICIENT_DATA) {
            "Insufficient data is a detector result, not an evidence claim"
        }
    }
}

data class GameProfile(
    val id: String,
    val displayName: String,
    val category: String = "Unknown"
)

data class GameSystemAssessment(
    val profile: GameProfile,
    val mechanism: GameMechanism,
    val confidence: Float,
    val evidenceCount: Int,
    val explanation: String
)

class GameSystemDetector(
    private val minimumEvidenceCount: Int = 2,
    private val minimumConfidence: Float = 0.75f
) {
    init {
        require(minimumEvidenceCount >= 1)
        require(minimumConfidence in 0f..1f)
    }

    fun assess(
        profile: GameProfile,
        evidence: List<MechanismEvidence>
    ): GameSystemAssessment {
        // OCR and visual observations alone cannot establish a game's mechanism.
        val qualified = evidence.filter {
            it.basis != EvidenceBasis.SCREEN_OBSERVATION &&
                it.confidence >= minimumConfidence
        }

        if (qualified.isEmpty()) {
            return insufficient(
                profile,
                evidence.size,
                "Belum cukup bukti yang dapat diverifikasi. Pengamatan layar saja tidak membuktikan RNG atau non-RNG."
            )
        }

        val grouped = qualified.groupBy { it.mechanism }
        val ranked = grouped.entries.map { entry ->
            val average = entry.value.map { it.confidence }.average().toFloat()
            Triple(entry.key, entry.value.size, average)
        }.sortedWith(
            compareByDescending<Triple<GameMechanism, Int, Float>> { it.second }
                .thenByDescending { it.third }
        )

        val top = ranked.first()
        val conflicting = ranked.size > 1
        if (conflicting || top.second < minimumEvidenceCount) {
            return insufficient(
                profile,
                evidence.size,
                if (conflicting) {
                    "Bukti yang tersedia saling bertentangan. Perlu pemeriksaan lebih lanjut."
                } else {
                    "Bukti terverifikasi belum mencapai jumlah minimum."
                }
            )
        }

        return GameSystemAssessment(
            profile = profile,
            mechanism = top.first,
            confidence = top.third.coerceIn(0f, 1f),
            evidenceCount = top.second,
            explanation = "Klasifikasi sementara berdasarkan " + top.second +
                " bukti non-visual. Tetap perlu validasi."
        )
    }

    private fun insufficient(
        profile: GameProfile,
        count: Int,
        message: String
    ) = GameSystemAssessment(
        profile = profile,
        mechanism = GameMechanism.INSUFFICIENT_DATA,
        confidence = 0f,
        evidenceCount = count,
        explanation = message
    )
}

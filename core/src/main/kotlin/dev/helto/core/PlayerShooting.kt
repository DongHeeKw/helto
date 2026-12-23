package dev.helto.core

class PlayerShooting internal constructor(
    val number: Int,
    val stats: ShotStats,
    val rank: Int?,
    val reason: String?,
) {
    val version = 1
}

private const val MIN_FGA = 5

internal fun shootingRanks(active: List<Shot>): List<PlayerShooting> {
    val stats = active.filter { it.playerNumber != null }.groupBy { requireNotNull(it.playerNumber) }
        .mapValues { ShotStats(it.value) }
    val eligible = stats.filterValues { it.fieldGoals.attempts >= MIN_FGA }
    return stats.map { (number, player) ->
        val reason = when {
            player.fieldGoals.attempts < MIN_FGA -> "Needs $MIN_FGA field goal attempts"
            eligible.size < 2 -> "Needs a second eligible player"
            else -> null
        }
        // Compare twice the eFG numerators by cross multiplication to preserve exact ties.
        fun ShotStats.fieldPoints() = 2L * fieldGoals.makes + threes.makes
        val rank = if (reason != null) null else 1 + eligible.values.count { other ->
            other.fieldPoints() * player.fieldGoals.attempts > player.fieldPoints() * other.fieldGoals.attempts
        }
        PlayerShooting(number, player, rank, reason)
    }.sortedWith(compareBy({ it.rank ?: Int.MAX_VALUE }, { it.number }))
}

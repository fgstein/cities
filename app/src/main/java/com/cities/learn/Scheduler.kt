package com.cities.learn

import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Progression d'une ville. Les jours sont des « epoch days » locaux (LocalDate.toEpochDay()).
 * L'algorithme est volontairement à la journée : une ville n'est jamais reproposée le jour même.
 */
@Serializable
data class CityProgress(
    val seen: Int = 0,
    val correct: Int = 0,
    val wrong: Int = 0,
    /** Réponses justes consécutives. */
    val streak: Int = 0,
    /** Intervalle courant avant la prochaine révision, en jours. */
    val intervalDays: Int = 0,
    val dueDay: Long = 0,
    val lastDay: Long = Long.MIN_VALUE,
    val lastCorrect: Boolean = false,
)

enum class Status { NEW, TO_REVIEW, LEARNING, MASTERED }

/**
 * Répétition espacée simplifiée (inspirée de SM-2 / Anki, cf. miscellanea), au jour près.
 *
 *  - Ville trouvée du premier coup : maîtrisée d'emblée, revue dans [FIRST_TRY_DAYS] jours.
 *  - Ville ratée : « à réviser », reproposée dès le lendemain (jamais le jour même).
 *  - Ville retrouvée après une erreur : revue dans [AFTER_LAPSE_DAYS] jours, puis l'intervalle
 *    est multiplié par [EASE] à chaque réussite. Elle redevient maîtrisée dès que l'intervalle
 *    atteint [MASTERED_DAYS] jours (soit deux réussites, sur deux jours différents).
 *  - Une ville maîtrisée qui est ratée repart à zéro (à réviser).
 */
object Scheduler {
    const val FIRST_TRY_DAYS = 7
    const val AFTER_LAPSE_DAYS = 3
    const val MASTERED_DAYS = 7
    const val EASE = 2.5
    const val MAX_DAYS = 365

    fun status(p: CityProgress?): Status = when {
        p == null || p.seen == 0 -> Status.NEW
        !p.lastCorrect -> Status.TO_REVIEW
        p.intervalDays >= MASTERED_DAYS -> Status.MASTERED
        else -> Status.LEARNING
    }

    fun answer(p: CityProgress?, correct: Boolean, today: Long): CityProgress {
        val cur = p ?: CityProgress()
        val interval = when {
            !correct -> 1
            cur.seen == 0 -> FIRST_TRY_DAYS
            !cur.lastCorrect -> AFTER_LAPSE_DAYS
            else -> min(MAX_DAYS, max(cur.intervalDays + 1, (cur.intervalDays * EASE).roundToInt()))
        }
        return cur.copy(
            seen = cur.seen + 1,
            correct = cur.correct + if (correct) 1 else 0,
            wrong = cur.wrong + if (correct) 0 else 1,
            streak = if (correct) cur.streak + 1 else 0,
            intervalDays = interval,
            dueDay = today + interval,
            lastDay = today,
            lastCorrect = correct,
        )
    }

    /**
     * Choisit la prochaine ville parmi [codes] (triés par population décroissante).
     *  1. les villes dues (à réviser d'abord, puis par échéance et par rang) ;
     *  2. sinon la plus peuplée jamais proposée ;
     *  3. sinon, de l'avance sur les révisions (échéance la plus proche).
     * Une ville déjà vue aujourd'hui, ou [exclude], n'est jamais choisie. Renvoie null s'il n'y a plus rien.
     */
    fun next(codes: List<String>, progress: Map<String, CityProgress>, today: Long, exclude: String? = null): String? {
        var bestDue: String? = null
        var bestDueKey: Pair<Int, Long>? = null
        var firstNew: String? = null
        var bestAhead: String? = null
        var bestAheadDue = Long.MAX_VALUE
        for (code in codes) {
            if (code == exclude) continue
            val p = progress[code]
            if (p == null || p.seen == 0) {
                if (firstNew == null) firstNew = code
                continue
            }
            if (p.lastDay == today) continue
            if (p.dueDay <= today) {
                val key = (if (p.lastCorrect) 1 else 0) to p.dueDay
                if (bestDueKey == null || compareValues(key.first, bestDueKey.first).let { it < 0 || (it == 0 && key.second < bestDueKey.second) }) {
                    bestDue = code; bestDueKey = key
                }
            } else if (p.dueDay < bestAheadDue) {
                bestAhead = code; bestAheadDue = p.dueDay
            }
        }
        return bestDue ?: firstNew ?: bestAhead
    }

    /** Nombre de villes dues aujourd'hui (hors villes déjà vues aujourd'hui). */
    fun dueCount(progress: Map<String, CityProgress>, today: Long): Int =
        progress.values.count { it.seen > 0 && it.dueDay <= today && it.lastDay != today }
}

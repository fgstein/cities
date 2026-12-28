package com.cities.learn

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Progression d'un lieu : maîtrisé ou non.
 *  - Réponse juste : maîtrisé, il n'est plus proposé.
 *  - Réponse fausse : non maîtrisé et mis de côté ([aside]) jusqu'à la remise en jeu.
 */
@Serializable
data class CityProgress(
    val seen: Int = 0,
    val correct: Int = 0,
    val wrong: Int = 0,
    /** Dernière réponse : jour local (LocalDate.toEpochDay()) et instant en ms (0 dans les anciennes sauvegardes). */
    val lastDay: Long = Long.MIN_VALUE,
    val lastAt: Long = 0,
    /** Enregistré sous « lastCorrect », comme avant : dans les anciennes sauvegardes, dernière réponse juste = maîtrisé. */
    @SerialName("lastCorrect") val mastered: Boolean = false,
    val aside: Boolean = false,
) {
    /** Peut être proposé. */
    val playable: Boolean get() = !mastered && !aside

    fun answered(isCorrect: Boolean, today: Long, now: Long) = copy(
        seen = seen + 1,
        correct = correct + if (isCorrect) 1 else 0,
        wrong = wrong + if (isCorrect) 0 else 1,
        lastDay = today, lastAt = now, mastered = isCorrect, aside = !isCorrect,
    )

    /** Changement à la main, depuis la liste : ne compte pas comme une vue. */
    fun marked(on: Boolean) = copy(mastered = on, aside = false)
}

/** Prochain lieu parmi [codes] (par importance) : d'abord ceux déjà vus, puis les nouveaux. [last] seulement s'il ne reste que lui. */
fun nextCode(codes: List<String>, progress: Map<String, CityProgress>, last: String? = null): String? {
    val (seen, fresh) = codes.filter { progress[it]?.playable ?: true }.partition { (progress[it]?.seen ?: 0) > 0 }
    val order = seen + fresh
    return order.firstOrNull { it != last } ?: order.firstOrNull()
}

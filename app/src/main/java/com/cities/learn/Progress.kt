package com.cities.learn

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Marque posée à la main sur un lieu, indépendante des réponses ; conservée par la réinitialisation, sauf demande contraire. */
enum class Mark(val label: String) {
    /** Trop simple : compte toujours comme connu, n'est plus demandé. */
    ALWAYS("Toujours connu"),
    /** Trop dur ou sans intérêt : ni demandé, ni affiché, ni compté. */
    EXCLUDED("Écarté"),
}

/**
 * Progression d'un lieu : connu ou non selon la dernière réponse, sauf [mark].
 *  - Réponse juste : connu, il n'est plus proposé.
 *  - Réponse fausse : non connu, et en attente ([missed]) jusqu'à la remise en jeu.
 */
@Serializable
data class CityProgress(
    val seen: Int = 0,
    val correct: Int = 0,
    val wrong: Int = 0,
    /** Dernière réponse : jour local (LocalDate.toEpochDay()) et instant en ms (0 dans les anciennes sauvegardes). */
    val lastDay: Long = Long.MIN_VALUE,
    val lastAt: Long = 0,
    /** Enregistré sous « lastCorrect », comme avant : dans les anciennes sauvegardes, dernière réponse juste = connu. */
    @SerialName("lastCorrect") val mastered: Boolean = false,
    @SerialName("aside") val missed: Boolean = false,
    val mark: Mark? = null,
) {
    val excluded: Boolean get() = mark == Mark.EXCLUDED
    val known: Boolean get() = mark == Mark.ALWAYS || (mark == null && mastered)
    /** Raté, en attente de la remise en jeu. */
    val waiting: Boolean get() = mark == null && missed
    /** Peut être proposé. */
    val playable: Boolean get() = mark == null && !mastered && !missed

    fun answered(isCorrect: Boolean, today: Long, now: Long) = copy(
        seen = seen + 1,
        correct = correct + if (isCorrect) 1 else 0,
        wrong = wrong + if (isCorrect) 0 else 1,
        lastDay = today, lastAt = now, mastered = isCorrect, missed = !isCorrect,
    )

    /** Changement à la main, depuis la liste : ne compte pas comme une vue. */
    fun withKnown(on: Boolean) = copy(mastered = on, missed = false)
}

/** Prochain lieu parmi [codes] (par importance) : d'abord ceux déjà vus, puis les nouveaux. [last] seulement s'il ne reste que lui. */
fun nextCode(codes: List<String>, progress: Map<String, CityProgress>, last: String? = null): String? {
    val (seen, fresh) = codes.filter { progress[it]?.playable ?: true }.partition { (progress[it]?.seen ?: 0) > 0 }
    val order = seen + fresh
    return order.firstOrNull { it != last } ?: order.firstOrNull()
}

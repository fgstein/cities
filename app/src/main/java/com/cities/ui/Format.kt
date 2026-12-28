package com.cities.ui

import java.text.NumberFormat
import java.util.Locale

private val fr = Locale.FRANCE

fun formatInt(n: Int): String = NumberFormat.getIntegerInstance(fr).format(n).replace(' ', ' ')

fun formatKm(km: Double): String = when {
    km < 1.0 -> "${(km * 1000).toInt() / 10 * 10} m"
    km < 10.0 -> String.format(fr, "%.1f km", km)
    else -> "${km.toInt()} km"
}

/** Minuscules sans accents, pour la recherche. */
fun normalize(s: String): String =
    java.text.Normalizer.normalize(s.lowercase(fr), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace('-', ' ').replace('’', '\'')

/** Libellé du bouton de remise en jeu des [n] lieux ratés. */
fun putBackLabel(n: Int): String = if (n == 1) "Remettre en jeu le raté" else "Remettre en jeu les ${formatInt(n)} ratés"

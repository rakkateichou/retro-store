package com.santiifm.milou.store.stage3d.kit

import com.santiifm.milou.store.stage3d.KitFormat
import java.time.Year
import java.util.Locale

/** The writing on the slip inside a case. Its owner and choice of words stay with this copy. */
internal class CaseNotes(
    private val format: KitFormat,
    facts: BackFacts?,
    private val variant: Int,
    currentYear: Int = Year.now().value,
) {
    // A port may carry the original game's year. Only date a note after both this edition's
    // release and the hardware launch, and only in a year that has already finished.
    private val launch = when (format.key) {
        "PCE" -> 1987
        "PCECD" -> 1988
        "SCD" -> 1991
        "PS1", "SAT" -> 1994
        "DC" -> 1998
        "PS2" -> 2000
        "PC-FD" -> 1981
        "PC" -> 2003 // Steam launched in 2003.
        "GC" -> 2001
        "PSP", "NDS" -> 2004
        "WII" -> 2006
        "3DS", "VITA" -> 2011
        "NSW" -> 2017
        else -> null
    }
    val year = facts?.year?.takeIf { launch != null && it >= launch && it < currentYear }
        ?.let { it + 1 + variant % 3 }?.takeIf { it < currentYear }
    private val genre = facts?.genre.orEmpty().lowercase(Locale.ROOT)
    private val racing = "racing" in genre || "driving" in genre
    private val arcade = "shooter" in genre || "pinball" in genre
    private val gameReminder = reminder(facts?.title)

    private val platformReminder: String get() = when (format.key) {
        "NSW" -> "bring the dock\non Friday"
        "NDS", "3DS" -> "spare stylus\nin the pouch"
        "PSP", "VITA" -> "charge it before\nthe train ride"
        "PS1", "PS2", "GC", "DC" -> "memory card\nin the drawer"
        "WII" -> "spare batteries\nby the TV"
        "PC-FD" -> "slide the tab\\nbefore copying"
        "PC" -> "save a copy of\nmy keybinds"
        else -> "bring this to\ngame night"
    }

    val sticky: String get() = gameReminder ?: when (variant % 12) {
        0 -> year?.let { "finished it!\nJune $it" } ?: "finished it!\nwhat a weekend"
        1 -> "please return\nto the case!"
        2 -> when {
            racing -> "one more lap\nbefore dinner"
            "puzzle" in genre -> "figured it out\non the bus!"
            "role-playing" in genre -> "drew a map\nin my notebook"
            else -> "my turn\nafter lunch"
        }
        3 -> "give this\nback Sam!"
        4, 9 -> platformReminder
        5 -> "birthday gift\nfrom Dad"
        6 -> year?.let { "lent to Robin\nsummer '${it.toString().takeLast(2)}" }
            ?: "lent to Robin\nback by Sunday"
        7 -> "best game\never"
        8 -> "found at the\nSunday market"
        10 -> "kept the box\njust for the art"
        else -> "Friday night\nat Jamie's"
    }

    val checklist: List<String> get() = when {
        racing -> listOf("lap notes", "brake earlier", "hug the inside", "try again Friday")
        "puzzle" in genre -> listOf("ideas to try", "draw it first", "try the corners", "ask Kim!")
        "role-playing" in genre -> listOf("next session", "check the map", "talk to everyone", "take notes")
        variant % 2 == 0 -> listOf("weekend bag", "game in case", "snacks for two", "back by Sunday")
        else -> listOf("loan list", "Sam - returned", "Kim - returned", "Robin's turn")
    }

    val scoreHeading: String get() = when {
        racing -> "BEST LAPS"
        arcade -> "HIGH SCORES"
        else -> "PLAY TIME"
    }
    val points: Boolean get() = arcade && !racing
    val laps: Boolean get() = racing

    companion object {
        /** A few copies have a handwritten reminder specific to their game. */
        fun reminder(title: String?) = when (title?.lowercase(Locale.ROOT)) {
            "harvest moon: a wonderful life" -> "water the crops\nbefore town"
            "the simpsons: hit & run", "the simpsons: hit and run" -> "left the car\nat the Kwik-E-Mart"
            "undertale" -> "save the last\nslice of pie"
            "animal crossing" -> "check the shop\nafter breakfast"
            "paper mario: the thousand-year door" -> "swap badges\nbefore the boss!"
            else -> null
        }
    }
}

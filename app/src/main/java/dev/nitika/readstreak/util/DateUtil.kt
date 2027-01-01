package dev.nitika.readstreak.util

import java.time.LocalDate

object DateUtil {
    fun todayString(): String = LocalDate.now().toString()
    fun yesterdayString(): String = LocalDate.now().minusDays(1).toString()
}
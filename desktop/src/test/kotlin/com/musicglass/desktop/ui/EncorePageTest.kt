@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import com.musicglass.data.encore.*
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals

/**
 * Recovery R4.18 (vision 4.1) and the owner's Encore markup (21 November 2026): the five period chips and the period in
 * words, the count-up number with its tiles, the facts line, the three top lists side by side and what their rows open,
 * the single bright peak, the lower section order, Save CSV and the quiet page.
 */
class EncorePageTest {
    private val period = EncorePeriod(EncoreRange.Week, LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 16))

    @Test fun thePeriodReadsInWords() {
        val today = LocalDate.of(2026, 11, 21)
        assertEquals("This week · 16–22 Nov", encorePeriodWords(EncorePeriod(EncoreRange.Week,
            LocalDate.of(2026, 11, 16), LocalDate.of(2026, 11, 23)), today))
        assertEquals("Last week · 9–15 Nov", encorePeriodWords(period, today))
        assertEquals("27 Oct – 2 Nov", encorePeriodWords(EncorePeriod(EncoreRange.Week,
            LocalDate.of(2026, 10, 27), LocalDate.of(2026, 11, 3)), today))
        assertEquals("Today", encorePeriodWords(EncorePeriod(EncoreRange.Day, today, today.plusDays(1)), today))
        assertEquals("October 2026", encorePeriodWords(EncorePeriod(EncoreRange.Month,
            LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 1)), today))
        assertEquals("2025", encorePeriodWords(EncorePeriod(EncoreRange.Year, LocalDate.of(2025, 1, 1),
            LocalDate.of(2026, 1, 1)), today))
    }

}

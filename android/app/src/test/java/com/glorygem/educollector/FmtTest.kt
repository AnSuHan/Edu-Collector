package com.glorygem.educollector

import com.glorygem.educollector.data.parseIso
import com.glorygem.educollector.ui.Fmt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FmtTest {
    private fun ms(iso: String) = parseIso(iso)!!

    @Test
    fun formatsInKst() {
        // 11:00Z = 20:00 KST
        assertEquals("12/12(토) 20:00", Fmt.dateTime(ms("2026-12-12T11:00:00.000Z")))
        assertEquals("20:00", Fmt.time(ms("2026-12-12T11:00:00Z")))
        assertNull(Fmt.dateTime(null))
    }

    @Test
    fun dDayUsesKstCalendarDays() {
        val now = ms("2026-12-12T14:00:00Z") // 12/12 23:00 KST
        assertEquals("오늘", Fmt.dDay(ms("2026-12-12T14:30:00Z"), now))
        assertEquals("D-1", Fmt.dDay(ms("2026-12-12T15:30:00Z"), now)) // 12/13 00:30 KST
        assertEquals("마감", Fmt.dDay(ms("2026-12-12T13:00:00Z"), now))
    }
}

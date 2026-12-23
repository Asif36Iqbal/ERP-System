package com.erp.hr;

import java.time.DayOfWeek;
import java.time.LocalDate;

public final class WorkDays {
    private WorkDays() {
    }

    /** Number of days from Monday to Friday in the period, both ends included; 0 when the period is empty. */
    public static int between(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) return 0;
        return (int) from.datesUntil(to.plusDays(1))
                .filter(d -> d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY).count();
    }

    public static LocalDate later(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    public static LocalDate earlier(LocalDate a, LocalDate b) {
        return b == null || a.isBefore(b) ? a : b;
    }
}

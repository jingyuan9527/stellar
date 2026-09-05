package com.stellar.weekly.util;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.WeekFields;

/**
 * ISO 周工具：周标识与周起始日计算（ISO 定义周一为一周之始）。
 * <p>周标识采用 week-based-year，避免跨年周（如 2027-01-01 属于 2026-W53）被归错年。
 */
public final class WeekKeys {

    private static final WeekFields ISO = WeekFields.ISO;

    private WeekKeys() {
    }

    /** ISO 周标识，如 2026-W36。 */
    public static String of(LocalDate date) {
        int year = date.get(ISO.weekBasedYear());
        int week = date.get(ISO.weekOfWeekBasedYear());
        return String.format("%04d-W%02d", year, week);
    }

    /** 该日期所在 ISO 周的周一。 */
    public static LocalDate weekStart(LocalDate date) {
        return date.with(DayOfWeek.MONDAY);
    }
}

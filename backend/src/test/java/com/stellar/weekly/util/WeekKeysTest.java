package com.stellar.weekly.util;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link WeekKeys} 单测：ISO 周标识与周起始日（含跨年周边界）。
 */
class WeekKeysTest {

    @Test
    void 常规周_标识与周一() {
        // 2026-09-05 是周六，属于 2026-W36
        LocalDate saturday = LocalDate.of(2026, 9, 5);
        assertEquals("2026-W36", WeekKeys.of(saturday));
        assertEquals(LocalDate.of(2026, 8, 31), WeekKeys.weekStart(saturday));
    }

    @Test
    void 周一本身_周起始即当天() {
        LocalDate monday = LocalDate.of(2026, 8, 31);
        assertEquals(monday, WeekKeys.weekStart(monday));
        assertEquals("2026-W36", WeekKeys.of(monday));
    }

    @Test
    void 跨年周_归属前一年的最后一周() {
        // 2027-01-01（周五）属于 2026 年的 W53，而非 2027-W01
        LocalDate newYear = LocalDate.of(2027, 1, 1);
        assertEquals("2026-W53", WeekKeys.of(newYear));
        assertEquals(LocalDate.of(2026, 12, 28), WeekKeys.weekStart(newYear));
    }
}

package com.classroombooking.domain.model;

import java.time.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;
import static com.classroombooking.domain.model.RecurrenceRule.Frequency.*;

class RecurrenceRuleTest {
    private java.util.List<RecurrenceRule.Occurrence> expand(RecurrenceRule.Frequency frequency, int count, String start) {
        var time = OffsetDateTime.parse(start);
        return new RecurrenceRule(frequency, count, "Europe/Stockholm").expand(time, time.plusHours(1));
    }

    @Test void dailyAndWeeklyPreserveLocalTimeAcrossDst() {
        var daily = expand(DAILY, 3, "2027-03-27T09:00:00+01:00");
        assertEquals(ZoneOffset.ofHours(2), daily.get(1).startsAt().getOffset());
        assertEquals(9, daily.get(1).startsAt().getHour());
        assertEquals(Duration.ofHours(1), Duration.between(daily.get(1).startsAt(), daily.get(1).endsAt()));
        var weekly = expand(WEEKLY, 2, "2027-03-27T09:00:00+01:00");
        assertEquals(LocalDate.of(2027, 4, 3), weekly.get(1).startsAt().toLocalDate());
    }

    @Test void monthlySkipsMissingDatesAndHandlesLeapYears() {
        var months = expand(MONTHLY, 3, "2027-01-31T09:00:00+01:00");
        assertEquals(3, months.get(1).startsAt().getMonthValue());
        assertEquals(5, months.get(2).startsAt().getMonthValue());
        assertEquals(29, expand(MONTHLY, 2, "2028-01-29T09:00:00+01:00").get(1).startsAt().getDayOfMonth());
    }

    @Test @Timeout(value = 5, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void january31WithOneOccurrenceReturnsTheOriginalBooking() {
        var start = OffsetDateTime.parse("2027-01-31T09:00:00Z");
        var occurrences = new RecurrenceRule(MONTHLY, 1, "UTC").expand(start, start.plusHours(1));
        assertEquals(java.util.List.of(new RecurrenceRule.Occurrence(start, start.plusHours(1))), occurrences);
    }

    @Test @Timeout(value = 5, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void maximumMonthlySeriesSkipsMoreThanTwelveMonthsAndStillCompletes() {
        var start = OffsetDateTime.parse("2027-01-31T09:00:00Z");
        var occurrences = new RecurrenceRule(MONTHLY, 366, "UTC").expand(start, start.plusHours(1));
        assertEquals(366, occurrences.size());
        assertEquals(OffsetDateTime.parse("2079-03-31T09:00:00Z"), occurrences.getLast().startsAt());
        assertTrue(occurrences.stream().allMatch(o -> o.startsAt().getDayOfMonth() == 31));
        for (int i = 1; i < occurrences.size(); i++) {
            assertTrue(occurrences.get(i).startsAt().isAfter(occurrences.get(i - 1).startsAt()));
        }
    }

    @Test void rejectsInvalidRulesAndTimes() {
        assertThrows(IllegalArgumentException.class, () -> new RecurrenceRule(null, 1, "UTC"));
        for (int count : new int[]{0, -1, 367}) {
            assertThrows(IllegalArgumentException.class, () -> new RecurrenceRule(DAILY, count, "UTC"));
        }
        assertThrows(IllegalArgumentException.class, () -> new RecurrenceRule(DAILY, 1, null));
        assertThrows(IllegalArgumentException.class, () -> new RecurrenceRule(DAILY, 1, "invalid"));
        var rule = new RecurrenceRule(DAILY, 2, "UTC");
        var time = OffsetDateTime.parse("2027-01-01T10:00:00Z");
        assertThrows(IllegalArgumentException.class, () -> rule.expand(time, time));
        assertThrows(IllegalArgumentException.class, () -> rule.expand(null, time));
        assertThrows(IllegalArgumentException.class, () -> rule.expand(time, null));
        assertThrows(IllegalArgumentException.class, () -> rule.expand(time, time.plusDays(2)));
        assertThrows(IllegalArgumentException.class, () -> expand(DAILY, 2, "2027-03-27T02:30:00+01:00"));
        assertEquals(366, new RecurrenceRule(DAILY, 366, "UTC").expand(time, time.plusHours(1)).size());
    }

    @Test void ambiguousTimeUsesSuppliedOffset() {
        var occurrences = expand(DAILY, 1, "2027-10-31T02:30:00+01:00");
        assertEquals(ZoneOffset.ofHours(1), occurrences.getFirst().startsAt().getOffset());
    }
}

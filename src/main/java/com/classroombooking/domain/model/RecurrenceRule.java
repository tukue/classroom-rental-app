package com.classroombooking.domain.model;

import java.time.*;
import java.util.ArrayList;
import java.util.List;

/** Bounded calendar recurrence. Missing monthly dates are skipped; DST gaps are rejected. */
public record RecurrenceRule(Frequency frequency, int count, String timeZone) {
    public enum Frequency { DAILY, WEEKLY, MONTHLY }
    public RecurrenceRule {
        if (frequency == null || count < 1 || count > 366 || timeZone == null) {
            throw new IllegalArgumentException("Frequency, count between 1 and 366, and timeZone are required.");
        }
        try { ZoneId.of(timeZone); }
        catch (DateTimeException invalid) { throw new IllegalArgumentException("Invalid timeZone."); }
    }

    public record Occurrence(OffsetDateTime startsAt, OffsetDateTime endsAt) { }

    public List<Occurrence> expand(OffsetDateTime start, OffsetDateTime end) {
        if (start == null || end == null || !start.isBefore(end)) {
            throw new IllegalArgumentException("Booking start must be before its end.");
        }
        ZoneId zone = ZoneId.of(timeZone);
        LocalDateTime first = start.atZoneSameInstant(zone).toLocalDateTime();
        Duration duration = Duration.between(start.toInstant(), end.toInstant());
        List<Occurrence> result = new ArrayList<>();
        // A valid day exists in at least one of every two consecutive months.
        int maxSteps = frequency == Frequency.MONTHLY ? count * 2 : count;
        for (int step = 0; result.size() < count; step++) {
            if (step >= maxSteps) {
                throw new IllegalArgumentException("Could not expand all occurrences within the calendar limit.");
            }
            LocalDateTime local = switch (frequency) {
                case DAILY -> first.plusDays(step);
                case WEEKLY -> first.plusWeeks(step);
                case MONTHLY -> first.plusMonths(step);
            };
            if (frequency == Frequency.MONTHLY && local.getDayOfMonth() != first.getDayOfMonth()) continue;
            var offsets = zone.getRules().getValidOffsets(local);
            if (offsets.isEmpty()) throw new IllegalArgumentException("An occurrence falls in a daylight-saving gap.");
            // Preserve the supplied offset for the first occurrence; prefer it during a DST overlap.
            ZoneOffset preferred = offsets.contains(start.getOffset()) ? start.getOffset() : offsets.getFirst();
            OffsetDateTime begins = local.atOffset(preferred);
            OffsetDateTime ends = begins.toInstant().plus(duration).atZone(zone).toOffsetDateTime();
            if (!result.isEmpty() && result.getLast().endsAt().isAfter(begins)) {
                throw new IllegalArgumentException("Recurring occurrences must not overlap each other.");
            }
            result.add(new Occurrence(begins, ends));
        }
        return List.copyOf(result);
    }
}

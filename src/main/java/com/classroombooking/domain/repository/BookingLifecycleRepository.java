package com.classroombooking.domain.repository;

import com.classroombooking.domain.model.BookingRevision;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Atomic lifecycle writes; each successful write also records a history snapshot. */
public interface BookingLifecycleRepository {
    BookingRevision get(UUID id);
    List<BookingRevision> history(UUID id);
    BookingRevision cancel(UUID id, long version, String actor);
    BookingRevision reschedule(UUID id, long version, UUID classroomId,
                               OffsetDateTime startsAt, OffsetDateTime endsAt, String actor);
}

package com.classroombooking.domain.repository;

import com.classroombooking.domain.model.BookingSeries;
import java.util.UUID;

public interface BookingSeriesRepository {
    void save(BookingSeries series);
    BookingSeries get(UUID id);
}

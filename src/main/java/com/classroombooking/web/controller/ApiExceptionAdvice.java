package com.classroombooking.web.controller;

import com.classroombooking.application.booking.BookingDuplicateException;
import com.classroombooking.application.equipment.EquipmentNotRegisteredException;
import com.classroombooking.web.dto.Dtos.ErrorResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps domain/application exceptions to HTTP status codes. */
@RestControllerAdvice
public class ApiExceptionAdvice {

    @ExceptionHandler({IllegalArgumentException.class, EquipmentNotRegisteredException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse badRequest(RuntimeException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(BookingDuplicateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse conflict(BookingDuplicateException exception) {
        return new ErrorResponse(exception.getMessage());
    }
}

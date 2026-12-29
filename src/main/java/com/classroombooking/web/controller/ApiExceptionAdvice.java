package com.classroombooking.web.controller;

import com.classroombooking.application.booking.BookingDuplicateException;
import com.classroombooking.application.booking.BookingStateConflictException;
import com.classroombooking.application.classroom.ClassroomNotFoundException;
import com.classroombooking.application.classroom.ClassroomInUseException;
import com.classroombooking.application.equipment.EquipmentNotRegisteredException;
import com.classroombooking.application.persistence.PersistenceException;
import com.classroombooking.application.persistence.ConcurrentUpdateException;
import com.classroombooking.web.dto.Dtos.ErrorResponse;
import com.classroombooking.web.security.AccountAlreadyExistsException;
import com.classroombooking.web.security.AccountNotFoundException;
import java.time.format.DateTimeParseException;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps domain/application exceptions to HTTP status codes. */
@RestControllerAdvice
public class ApiExceptionAdvice {

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionAdvice.class);

    @ExceptionHandler({IllegalArgumentException.class, EquipmentNotRegisteredException.class,
            DateTimeParseException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse badRequest(RuntimeException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse invalidBody(MethodArgumentNotValidException exception) {
        String message = exception.getBindingResult().getAllErrors().stream()
                .map(error -> error.getDefaultMessage())
                .distinct()
                .sorted()
                .collect(Collectors.joining(" "));
        return new ErrorResponse(message);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse unreadableBody(HttpMessageNotReadableException exception) {
        return new ErrorResponse("Request body must be valid JSON with correctly typed fields.");
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse missingParameter(MissingServletRequestParameterException exception) {
        return new ErrorResponse(exception.getParameterName() + " is required.");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse invalidParameter(MethodArgumentTypeMismatchException exception) {
        return new ErrorResponse(exception.getName() + " has an invalid value.");
    }

    @ExceptionHandler(com.classroombooking.application.equipment.EquipmentAlreadyExistsException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse equipmentConflict(com.classroombooking.application.equipment.EquipmentAlreadyExistsException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(BookingDuplicateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse conflict(BookingDuplicateException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(BookingStateConflictException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse bookingStateConflict(BookingStateConflictException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(ConcurrentUpdateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse concurrentUpdate(ConcurrentUpdateException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(AccountAlreadyExistsException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse accountConflict(AccountAlreadyExistsException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(AccountNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse accountNotFound(AccountNotFoundException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(com.classroombooking.application.booking.BookingNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse bookingNotFound(com.classroombooking.application.booking.BookingNotFoundException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(ClassroomNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse classroomNotFound(ClassroomNotFoundException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(ClassroomInUseException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse classroomInUse(ClassroomInUseException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(PersistenceException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ErrorResponse serverError(PersistenceException exception) {
        LOG.error("API persistence operation failed", exception);
        return new ErrorResponse("Unable to complete the request. Please try again later.");
    }
}

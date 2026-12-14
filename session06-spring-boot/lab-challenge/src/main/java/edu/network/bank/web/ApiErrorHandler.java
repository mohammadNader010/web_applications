package edu.network.bank.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * One place that maps exceptions to HTTP status codes, for ALL controllers.
 *
 * TODO (Task 3): add three handlers, in the same style as badRequest():
 *   AccountNotFoundException       -> 404
 *   InsufficientFundsException     -> 409
 *   ConcurrencyFailureException    -> 409  (two transfers changed the same account at once, Lab 03)
 * ProblemDetail = RFC 9457 error body, sent as Content-Type: application/problem+json
 *   {"type":"about:blank","title":"Not Found","status":404,"detail":"...","instance":"/transfers"}
 */
@RestControllerAdvice
public class ApiErrorHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail badRequest(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /** @Valid failed: list every field that broke a rule. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail invalid(MethodArgumentNotValidException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "request body is not valid");
        p.setProperty("errors", e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage())
                .toList());
        return p;
    }

    /** Body is not JSON, or the JSON does not fit the record. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail unreadable(HttpMessageNotReadableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "request body is not readable JSON");
    }
}

package com.example.backend.common.api;

import com.example.backend.auth.application.InvalidRefreshTokenException;
import com.example.backend.common.application.ApplicationException;
import com.example.backend.common.application.InvalidCredentialsException;
import com.example.backend.common.application.InvalidOperationException;
import com.example.backend.common.application.ResourceConflictException;
import com.example.backend.common.application.ResourceNotFoundException;
import java.net.URI;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {
  @ExceptionHandler(ApplicationException.class)
  ResponseEntity<ProblemDetail> handleApplicationException(ApplicationException exception) {
    HttpStatus status = statusFor(exception);
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, exception.getMessage());
    problem.setTitle(exception.title());
    problem.setType(
        URI.create(
            "https://api.example.com/problems/"
                + exception.code().toLowerCase(Locale.ROOT).replace('_', '-')));
    problem.setProperty("code", exception.code());
    return ResponseEntity.status(status).body(problem);
  }

  @ExceptionHandler(InvalidRefreshTokenException.class)
  ResponseEntity<ProblemDetail> handleInvalidRefreshToken(InvalidRefreshTokenException exception) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.UNAUTHORIZED,
            "The refresh token is invalid or the session is no longer active. Sign in again.");
    problem.setTitle("Refresh session is no longer active");
    problem.setType(URI.create("https://api.example.com/problems/invalid-refresh-token"));
    problem.setProperty("code", "INVALID_REFRESH_TOKEN");
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(problem);
  }

  private HttpStatus statusFor(ApplicationException exception) {
    if (exception instanceof InvalidOperationException) return HttpStatus.BAD_REQUEST;
    if (exception instanceof ResourceNotFoundException) return HttpStatus.NOT_FOUND;
    if (exception instanceof ResourceConflictException) return HttpStatus.CONFLICT;
    if (exception instanceof InvalidCredentialsException) return HttpStatus.UNAUTHORIZED;
    throw new IllegalStateException(
        "Unhandled application exception type: " + exception.getClass());
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException exception) {
    Map<String, String> errors =
        exception.getBindingResult().getFieldErrors().stream()
            .collect(
                Collectors.toMap(
                    error -> error.getField(),
                    error ->
                        error.getDefaultMessage() == null
                            ? "Invalid value"
                            : error.getDefaultMessage(),
                    (first, ignored) -> first));
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "One or more fields are invalid.");
    problem.setTitle("Validation failed");
    problem.setType(URI.create("https://api.example.com/problems/validation-failed"));
    problem.setProperty("code", "VALIDATION_FAILED");
    problem.setProperty("errors", errors);
    return ResponseEntity.badRequest().body(problem);
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<ProblemDetail> handleDataConflict(DataIntegrityViolationException exception) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.CONFLICT, "The request conflicts with existing data.");
    problem.setTitle("Data conflict");
    problem.setType(URI.create("https://api.example.com/problems/data-conflict"));
    problem.setProperty("code", "DATA_CONFLICT");
    return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
  }
}

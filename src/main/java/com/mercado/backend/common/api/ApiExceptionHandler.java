package com.mercado.backend.common.api;

import com.mercado.backend.auth.application.InvalidRefreshTokenException;
import com.mercado.backend.common.application.ApplicationException;
import com.mercado.backend.common.application.InvalidCredentialsException;
import com.mercado.backend.common.application.InvalidOperationException;
import com.mercado.backend.common.application.MailDeliveryException;
import com.mercado.backend.common.application.ResourceConflictException;
import com.mercado.backend.common.application.ResourceNotFoundException;
import com.mercado.backend.common.application.ServiceUnavailableException;
import com.mercado.backend.common.application.TooManyRequestsException;
import java.net.URI;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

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
    if (exception instanceof TooManyRequestsException) return HttpStatus.TOO_MANY_REQUESTS;
    if (exception instanceof MailDeliveryException) return HttpStatus.SERVICE_UNAVAILABLE;
    if (exception instanceof ServiceUnavailableException) return HttpStatus.SERVICE_UNAVAILABLE;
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

  @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
  ResponseEntity<ProblemDetail> handleConcurrentModification(
      ObjectOptimisticLockingFailureException exception) {
    return problem(
        HttpStatus.CONFLICT,
        "CONCURRENT_MODIFICATION",
        "Concurrent modification",
        "The resource changed during the request. Reload it and try again.");
  }

  @ExceptionHandler({
    HttpMessageNotReadableException.class,
    MethodArgumentTypeMismatchException.class,
    MissingServletRequestParameterException.class
  })
  ResponseEntity<ProblemDetail> handleMalformedRequest(Exception exception) {
    return problem(
        HttpStatus.BAD_REQUEST,
        "MALFORMED_REQUEST",
        "Malformed request",
        "The request body or parameters could not be read.");
  }

  private static ResponseEntity<ProblemDetail> problem(
      HttpStatus status, String code, String title, String detail) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    problem.setType(
        URI.create(
            "https://api.example.com/problems/" + code.toLowerCase(Locale.ROOT).replace('_', '-')));
    problem.setProperty("code", code);
    return ResponseEntity.status(status).body(problem);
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

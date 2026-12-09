package com.spiedopos.platform;

import com.spiedopos.identity.application.AccessDenied;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
public class ApiExceptionHandler {
  @ExceptionHandler(com.spiedopos.platform.api.BusinessException.class)
  ResponseEntity<ApiProblem> business(
      com.spiedopos.platform.api.BusinessException ex, HttpServletRequest req) {
    int status =
        switch (ex.kind()) {
          case INVALID -> 400;
          case MISSING -> 404;
          case CONFLICT -> 409;
          case FORBIDDEN -> 403;
        };
    return problem(status, ex.getMessage(), req);
  }

  @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
  ResponseEntity<ApiProblem> integrity(Exception ex, HttpServletRequest req) {
    return problem(
        409,
        "Ese código ya existe o los datos ya cambiaron. Revisa el registro antes de guardar.",
        req);
  }

  @ExceptionHandler(org.springframework.dao.DataAccessException.class)
  ResponseEntity<ApiProblem> database(
      org.springframework.dao.DataAccessException ex, HttpServletRequest req) {
    for (Throwable t = ex; t != null; t = t.getCause())
      if (t instanceof java.sql.SQLException sql
          && java.util.Set.of("P0001", "40001", "40P01").contains(sql.getSQLState()))
        return problem(
            409,
            "No se confirmó la operación. Revisa saldo disponible, turno abierto y permisos; comprueba la operación antes de reintentar.",
            req);
    return failure(ex, req);
  }

  @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
  ResponseEntity<ApiProblem> upload(Exception ex, HttpServletRequest req) {
    return problem(413, "La foto supera el límite de 5 MB. Elige una imagen más pequeña.", req);
  }

  @ExceptionHandler(AccessDenied.class)
  ResponseEntity<ApiProblem> denied(AccessDenied ex, HttpServletRequest req) {
    return problem(403, ex.getMessage(), req);
  }

  @ExceptionHandler({
    MethodArgumentNotValidException.class,
    HttpMessageNotReadableException.class,
    org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
    org.springframework.web.bind.MissingServletRequestParameterException.class,
    org.springframework.web.multipart.support.MissingServletRequestPartException.class,
    IllegalArgumentException.class
  })
  ResponseEntity<ApiProblem> invalid(Exception ex, HttpServletRequest req) {
    return problem(400, "Revisa los datos e inténtalo de nuevo.", req);
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ApiProblem> failure(Exception ex, HttpServletRequest req) {
    LoggerFactory.getLogger(getClass())
        .error("Fallo de solicitud {} ({})", req.getRequestURI(), ex.getClass().getSimpleName());
    return problem(
        500, "No pudimos completar la solicitud. Inténtalo de nuevo en un momento.", req);
  }

  @ExceptionHandler({
    org.springframework.web.servlet.resource.NoResourceFoundException.class,
    org.springframework.web.servlet.NoHandlerFoundException.class
  })
  ResponseEntity<ApiProblem> missing(Exception ex, HttpServletRequest req) {
    return problem(404, "Esta opción ya no está disponible. Vuelve al inicio.", req);
  }

  private ResponseEntity<ApiProblem> problem(int status, String detail, HttpServletRequest req) {
    return ResponseEntity.status(status).body(ApiProblem.of(status, detail, req.getRequestURI()));
  }
}

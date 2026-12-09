package com.spiedopos.platform;

import java.time.Instant;

public record ApiProblem(
    String title, int status, String detail, String instance, Instant timestamp) {
  public static ApiProblem of(int status, String detail, String path) {
    return new ApiProblem("No se pudo completar la solicitud", status, detail, path, Instant.now());
  }
}

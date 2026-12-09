package com.spiedopos.identity.infrastructure.web;

import com.spiedopos.identity.application.AccountSecurityService;
import com.spiedopos.identity.domain.AccountSecurity.*;
import jakarta.servlet.http.*;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

@RestController
public class AccountSecurityController {
  private final AccountSecurityService service;

  public AccountSecurityController(AccountSecurityService service) {
    this.service = service;
  }

  @ModelAttribute
  void noCache(HttpServletResponse response) {
    response.setHeader("Cache-Control", "no-store");
  }

  @GetMapping("/api/v1/account/security")
  public Profile profile(@AuthenticationPrincipal(expression = "id") Long user) {
    return service.profile(user);
  }

  @PostMapping("/api/v1/account/password")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void password(
      @AuthenticationPrincipal(expression = "id") Long user,
      @RequestBody PasswordChange input,
      HttpServletRequest request) {
    service.changePassword(user, input);
    logout(request);
  }

  @PostMapping("/api/v1/account/email/request")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public Requested email(
      @AuthenticationPrincipal(expression = "id") Long user, @RequestBody VerifyRequest input) {
    return service.requestVerification(user, input);
  }

  @PostMapping("/api/v1/account/email/confirm")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void verify(
      @AuthenticationPrincipal(expression = "id") Long user,
      @RequestBody ConfirmCode input,
      HttpServletRequest request) {
    service.verifyEmail(user, input);
    logout(request);
  }

  @GetMapping("/api/v1/auth/recovery/status")
  public Map<String, Boolean> status() {
    return Map.of("enabled", service.mailReady());
  }

  @PostMapping("/api/v1/auth/recovery/request")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public Requested request(@RequestBody RecoveryRequest input, HttpServletRequest request) {
    return service.requestRecovery(input, request.getRemoteAddr());
  }

  @PostMapping("/api/v1/auth/recovery/reset")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void reset(@RequestBody ResetRequest input, HttpServletRequest request) {
    service.reset(input, request.getRemoteAddr());
    logout(request);
  }

  private void logout(HttpServletRequest request) {
    var session = request.getSession(false);
    if (session != null) session.invalidate();
    SecurityContextHolder.clearContext();
  }
}

package com.spiedopos.identity.infrastructure.web;

import com.spiedopos.identity.application.UserManagementService;
import com.spiedopos.identity.domain.UserManagement.*;
import com.spiedopos.platform.api.Values;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/users")
public class UserManagementController {
  private final IdentitySessions sessions;
  private final UserManagementService users;

  public UserManagementController(IdentitySessions sessions, UserManagementService users) {
    this.sessions = sessions;
    this.users = users;
  }

  private long branch(long actorId, HttpSession session) {
    return sessions.requireSelected(actorId, session).id();
  }

  @GetMapping("/options")
  public Options options(
      @AuthenticationPrincipal(expression = "id") Long actor, HttpSession session) {
    return users.options(actor, branch(actor, session));
  }

  @GetMapping
  public Page list(
      @AuthenticationPrincipal(expression = "id") Long actor,
      HttpSession session,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(defaultValue = "false") boolean includeInactive) {
    return users.list(actor, branch(actor, session), q, page, size, includeInactive);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void remove(
      @PathVariable String id,
      @RequestParam String revision,
      @AuthenticationPrincipal(expression = "id") Long actor,
      HttpSession session) {
    users.remove(actor, branch(actor, session), Values.id(id), revision);
  }

  @GetMapping("/{id}")
  public User get(
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long actor,
      HttpSession session) {
    return users.get(actor, branch(actor, session), Values.id(id));
  }

  @PostMapping
  public ResponseEntity<User> create(
      @AuthenticationPrincipal(expression = "id") Long actor,
      HttpSession session,
      @RequestBody CreateInput input) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(users.create(actor, branch(actor, session), input));
  }

  @PutMapping("/{id}")
  public User update(
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long actor,
      HttpSession session,
      @RequestBody ProfileInput input) {
    return users.update(actor, branch(actor, session), Values.id(id), input);
  }

  @PostMapping("/{id}/password")
  public User password(
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long actor,
      HttpSession session,
      @RequestBody PasswordInput input) {
    return users.resetPassword(actor, branch(actor, session), Values.id(id), input);
  }
}

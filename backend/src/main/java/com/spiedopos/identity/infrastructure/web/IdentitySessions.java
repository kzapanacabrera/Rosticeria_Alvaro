package com.spiedopos.identity.infrastructure.web;

import com.spiedopos.identity.application.IdentityService;
import com.spiedopos.identity.domain.BranchAccess;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class IdentitySessions {
  private static final String BRANCH = "spiedo.branch";
  private final IdentityService identity;
  private final boolean demo;

  public IdentitySessions(IdentityService identity, @Value("${spiedo.demo:false}") boolean demo) {
    this.identity = identity;
    this.demo = demo;
  }

  public record UserView(long id, String fullName) {}

  public record SessionView(
      UserView user, List<BranchAccess> branches, BranchAccess activeBranch, boolean demo) {}

  public SessionView view(long userId, HttpSession session) {
    var user = identity.activeAccount(userId);
    var branches = identity.branches(userId);
    var selected = (Long) session.getAttribute(BRANCH);
    BranchAccess active =
        selected == null
            ? null
            : branches.stream().filter(b -> b.id() == selected).findFirst().orElse(null);
    if (active == null && branches.size() == 1) active = branches.getFirst();
    if (active == null) session.removeAttribute(BRANCH);
    else session.setAttribute(BRANCH, active.id());
    return new SessionView(new UserView(user.id(), user.fullName()), branches, active, demo);
  }

  public SessionView select(long userId, long branchId, HttpSession session) {
    identity.requireBranch(userId, branchId);
    session.setAttribute(BRANCH, branchId);
    return view(userId, session);
  }

  public BranchAccess requireSelected(long userId, HttpSession session) {
    var selected = (Long) session.getAttribute(BRANCH);
    if (selected == null)
      throw new com.spiedopos.identity.application.AccessDenied(
          "Elige una sucursal para continuar.");
    return identity.requireBranch(userId, selected);
  }
}

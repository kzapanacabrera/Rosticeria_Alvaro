package com.spiedopos.identity.infrastructure.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.spiedopos.identity.application.AccessDenied;
import com.spiedopos.identity.application.IdentityService;
import com.spiedopos.platform.ApiProblem;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class ActiveAccountFilter extends OncePerRequestFilter {
  private final IdentityService identity;
  private final ObjectMapper json;

  public ActiveAccountFilter(IdentityService identity, ObjectMapper json) {
    this.identity = identity;
    this.json = json;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    var authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication != null
        && authentication.getPrincipal() instanceof AccountPrincipal account) {
      try {
        if (identity.activeAccount(account.id()).accessVersion() != account.accessVersion())
          throw new AccessDenied("El acceso cambió.");
      } catch (AccessDenied ex) {
        SecurityContextHolder.clearContext();
        var session = request.getSession(false);
        if (session != null) session.invalidate();
        response.setStatus(401);
        response.setContentType("application/json;charset=UTF-8");
        json.writeValue(
            response.getOutputStream(),
            ApiProblem.of(401, "Tu sesión terminó. Vuelve a entrar.", request.getRequestURI()));
        return;
      }
    }
    chain.doFilter(request, response);
  }
}

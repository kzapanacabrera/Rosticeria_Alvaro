package com.spiedopos.identity.infrastructure.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.spiedopos.identity.application.IdentityService;
import com.spiedopos.identity.application.port.IdentityStore;
import com.spiedopos.identity.domain.Account;
import com.spiedopos.identity.infrastructure.web.IdentitySessions;
import com.spiedopos.platform.ApiProblem;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.*;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.web.cors.*;

@Configuration
public class SecurityConfig {
  @Bean
  PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder(12);
  }

  @Bean
  UserDetailsService userDetailsService(IdentityStore store) {
    return username -> {
      if (username == null || username.length() > 50)
        throw new UsernameNotFoundException("Acceso no válido");
      var account =
          store
              .findByUsername(username.trim())
              .filter(Account::active)
              .orElseThrow(() -> new UsernameNotFoundException("Acceso no válido"));
      if (store.branches(account.id()).isEmpty()) throw new DisabledException("Acceso no válido");
      return new AccountPrincipal(account);
    };
  }

  @Bean
  CorsConfigurationSource cors(@Value("${spiedo.security.allowed-origins}") String origins) {
    var config = new CorsConfiguration();
    config.setAllowedOrigins(Arrays.stream(origins.split(",")).map(String::trim).toList());
    config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
    config.setAllowedHeaders(List.of("Content-Type", "X-CSRF-TOKEN"));
    config.setAllowCredentials(true);
    var source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/**", config);
    return source;
  }

  @Bean
  SecurityFilterChain security(
      HttpSecurity http,
      ObjectMapper json,
      IdentityStore store,
      IdentityService identity,
      IdentitySessions sessions,
      @org.springframework.beans.factory.annotation.Qualifier("cors")
          CorsConfigurationSource corsSource)
      throws Exception {
    http.cors(c -> c.configurationSource(corsSource))
        .csrf(c -> c.csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
        .authorizeHttpRequests(
            a ->
                a.requestMatchers(
                        "/api/v1/auth/csrf",
                        "/api/v1/counter/**",
                        "/api/v1/auth/recovery/**",
                        "/api/v1/health")
                    .permitAll()
                    .requestMatchers(
                        "/",
                        "/index.html",
                        "/assets/**",
                        "/brand/**",
                        "/fonts/**",
                        "/favicon.ico",
                        "/favicon.svg",
                        "/entrar",
                        "/recuperar-contrasena",
                        "/mi-cuenta",
                        "/sucursal",
                        "/inicio",
                        "/cerrar-caja",
                        "/vendido",
                        "/resumen",
                        "/gastos/**",
                        "/ventas/**",
                        "/perdidas",
                        "/pagos",
                        "/pagos/correcciones",
                        "/ticket/**",
                        "/existencias/**",
                        "/inventario/**",
                        "/compras/**",
                        "/usuarios/**",
                        "/productos/**",
                        "/ingredientes/**",
                        "/menu",
                        "/negocio")
                    .permitAll()
                    .requestMatchers("/api/v1/auth/me", "/api/v1/auth/branch", "/api/v1/workspace")
                    .authenticated()
                    .requestMatchers(
                        "/api/v1/catalog/**",
                        "/api/v1/purchasing/**",
                        "/api/v1/ingredients/**",
                        "/api/v1/stock/**",
                        "/api/v1/cash/counter/**",
                        "/api/v1/reports/counter/**",
                        "/api/v1/reports/dashboard/**",
                        "/api/v1/expenses/**",
                        "/api/v1/sales/management/**",
                        "/api/v1/payments/administration/**",
                        "/api/v1/photos/**",
                        "/api/v1/admin/users/**",
                        "/api/v1/admin/business/**")
                    .authenticated()
                    .requestMatchers("/api/v1/account/**")
                    .authenticated()
                    .anyRequest()
                    .denyAll())
        .formLogin(
            f ->
                f.loginProcessingUrl("/api/v1/auth/login")
                    .successHandler(
                        (req, res, auth) -> {
                          var user = (AccountPrincipal) auth.getPrincipal();
                          store.recordLogin(user.id());
                          res.setContentType("application/json;charset=UTF-8");
                          json.writeValue(
                              res.getOutputStream(), sessions.view(user.id(), req.getSession()));
                        })
                    .failureHandler(
                        (req, res, error) -> {
                          res.setStatus(401);
                          res.setContentType("application/json;charset=UTF-8");
                          json.writeValue(
                              res.getOutputStream(),
                              ApiProblem.of(
                                  401,
                                  "No pudimos entrar. Revisa tu usuario y contraseña.",
                                  req.getRequestURI()));
                        })
                    .permitAll())
        .logout(
            l ->
                l.logoutUrl("/api/v1/auth/logout")
                    .invalidateHttpSession(true)
                    .deleteCookies("JSESSIONID")
                    .logoutSuccessHandler((req, res, auth) -> res.setStatus(204)))
        .requestCache(c -> c.disable())
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint(
                        (req, res, error) -> {
                          res.setStatus(401);
                          res.setContentType("application/json;charset=UTF-8");
                          json.writeValue(
                              res.getOutputStream(),
                              ApiProblem.of(
                                  401, "Vuelve a entrar para continuar.", req.getRequestURI()));
                        })
                    .accessDeniedHandler(
                        (req, res, error) -> {
                          res.setStatus(403);
                          res.setContentType("application/json;charset=UTF-8");
                          json.writeValue(
                              res.getOutputStream(),
                              ApiProblem.of(
                                  403,
                                  "No se pudo autorizar la solicitud. Actualiza la página y vuelve a intentarlo.",
                                  req.getRequestURI()));
                        }))
        .addFilterBefore(new ActiveAccountFilter(identity, json), AuthorizationFilter.class);
    return http.build();
  }
}

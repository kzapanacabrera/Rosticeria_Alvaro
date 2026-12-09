package com.spiedopos.identity.infrastructure.security;

import com.spiedopos.identity.domain.Account;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public final class AccountPrincipal implements UserDetails, CredentialsContainer {
  private final long id;
  private final String username;
  private String password;
  private final long accessVersion;

  public AccountPrincipal(Account account) {
    id = account.id();
    username = account.username();
    password = account.passwordHash();
    accessVersion = account.accessVersion();
  }

  public long accessVersion() {
    return accessVersion;
  }

  public long id() {
    return id;
  }

  public String getUsername() {
    return username;
  }

  public String getPassword() {
    return password;
  }

  public Collection<? extends GrantedAuthority> getAuthorities() {
    return List.of();
  }

  public void eraseCredentials() {
    password = null;
  }
}

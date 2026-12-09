package com.spiedopos.identity.infrastructure.persistence;

import jakarta.persistence.*;

@Entity
@Table(name = "usuarios")
public class UserEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "usuario", length = 50, nullable = false)
  private String username;

  @Column(name = "nombre_completo", length = 150, nullable = false)
  private String fullName;

  @Column(name = "clave_hash", columnDefinition = "text", nullable = false)
  private String passwordHash;

  @Column(nullable = false)
  private boolean activo;

  @Column(name = "version_acceso", nullable = false)
  private long accessVersion;

  public long getAccessVersion() {
    return accessVersion;
  }

  protected UserEntity() {}

  public Long getId() {
    return id;
  }

  public String getUsername() {
    return username;
  }

  public String getFullName() {
    return fullName;
  }

  public String getPasswordHash() {
    return passwordHash;
  }

  public boolean isActive() {
    return activo;
  }
}

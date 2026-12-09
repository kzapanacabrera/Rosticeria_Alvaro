package com.spiedopos.identity.infrastructure.web;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class BusinessSettingsStore {
  public record Settings(
      String businessName,
      String legalName,
      String taxId,
      String legalAddress,
      String branchName,
      String branchAddress,
      String phone,
      Instant companyVersion,
      Instant branchVersion) {}

  private final JdbcTemplate j;
  private final CurrentAccess access;

  public BusinessSettingsStore(JdbcTemplate j, CurrentAccess access) {
    this.j = j;
    this.access = access;
  }

  private void allowed(CurrentAccess.Scope s) {
    access.require(s.userId(), s.branchId(), "GESTIONAR_USUARIOS");
    access.requireSharedCatalog(s.userId());
  }

  public Settings read(CurrentAccess.Scope s) {
    allowed(s);
    return j.queryForObject(
        "SELECT e.nombre_comercial,e.razon_social,e.nit_ci,e.direccion_legal,s.nombre,s.direccion,s.telefono,e.updated_at,s.updated_at FROM sucursales s JOIN empresa e ON e.id=s.empresa_id WHERE s.id=?",
        (r, n) ->
            new Settings(
                r.getString(1),
                r.getString(2),
                r.getString(3),
                r.getString(4),
                r.getString(5),
                r.getString(6),
                r.getString(7),
                r.getTimestamp(8).toInstant(),
                r.getTimestamp(9).toInstant()),
        s.branchId());
  }

  @Transactional
  public Settings save(CurrentAccess.Scope s, Settings i) {
    allowed(s);
    if (i == null || i.companyVersion() == null || i.branchVersion() == null)
      throw BusinessException.invalid("Vuelve a abrir los datos del negocio.");
    String business = Values.text(i.businessName(), 150, "Nombre comercial"),
        legal = Values.text(i.legalName(), 150, "Nombre legal"),
        tax = Values.text(i.taxId(), 30, "NIT o CI"),
        legalAddress = Values.optional(i.legalAddress(), 250),
        name = Values.text(i.branchName(), 100, "Nombre del local"),
        address = Values.optional(i.branchAddress(), 250),
        phone = Values.optional(i.phone(), 30);
    j.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(s.userId()));
    if (j.update(
            "UPDATE empresa SET nombre_comercial=?,razon_social=?,nit_ci=?,direccion_legal=? WHERE id=(SELECT empresa_id FROM sucursales WHERE id=?) AND updated_at=?",
            business,
            legal,
            tax,
            legalAddress == null ? "" : legalAddress,
            s.branchId(),
            java.sql.Timestamp.from(i.companyVersion()))
        != 1) throw BusinessException.conflict();
    if (j.update(
            "UPDATE sucursales SET nombre=?,direccion=?,telefono=? WHERE id=? AND updated_at=?",
            name,
            address == null ? "" : address,
            phone,
            s.branchId(),
            java.sql.Timestamp.from(i.branchVersion()))
        != 1) throw BusinessException.conflict();
    return read(s);
  }
}

package com.spiedopos.inventory.infrastructure.stock;

import com.spiedopos.inventory.api.CounterConsumption;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CounterConsumptionAdapter implements CounterConsumption {
  private final JdbcTemplate jdbc;

  public CounterConsumptionAdapter(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional
  public void consume(long detailId, long actorId) {
    jdbc.queryForObject("SELECT fn_consumir_detalle(?,?)", Object.class, detailId, actorId);
  }
}

package com.spiedopos.analytics.domain.port.output;

import com.spiedopos.analytics.domain.model.SalesEventRecord;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface SalesEventStorePort {
    void append(SalesEventRecord record);
    List<SalesEventRecord> findByOrderId(UUID orderId);
    List<SalesEventRecord> findBetween(Instant from, Instant to);
    List<SalesEventRecord> findRecent(int limit);
}

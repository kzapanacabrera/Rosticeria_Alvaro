package com.spiedopos.inventory.domain.port.output;

import com.spiedopos.inventory.domain.model.InventoryItem;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InventoryRepositoryPort {
    InventoryItem save(InventoryItem item);
    Optional<InventoryItem> findById(UUID id);
    Optional<InventoryItem> findBySku(String sku);
    List<InventoryItem> findAll();
}

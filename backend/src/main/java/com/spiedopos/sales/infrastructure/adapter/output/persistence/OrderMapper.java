package com.spiedopos.sales.infrastructure.adapter.output.persistence;

import com.spiedopos.sales.domain.model.CustomerInfo;
import com.spiedopos.sales.domain.model.Order;
import com.spiedopos.sales.domain.model.OrderItem;
import com.spiedopos.shared.domain.Money;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class OrderMapper {

    public OrderJpaEntity toJpaEntity(Order domain) {
        OrderJpaEntity entity = new OrderJpaEntity();
        entity.setId(domain.getId());
        entity.setOrderNumber(domain.getOrderNumber());
        entity.setStatus(domain.getStatus());
        entity.setChannel(domain.getChannel());
        entity.setSubtotal(domain.getSubtotal().getAmount());
        entity.setDiscount(domain.getDiscount().getAmount());
        entity.setTax(domain.getTax().getAmount());
        entity.setTotal(domain.getTotal().getAmount());
        entity.setCustomerName(domain.getCustomerInfo().name());
        entity.setCustomerPhone(domain.getCustomerInfo().phone());
        entity.setCustomerTaxId(domain.getCustomerInfo().taxId());
        entity.setNotes(domain.getNotes());
        entity.setPaidAt(domain.getPaidAt());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setUpdatedAt(domain.getUpdatedAt());

        List<OrderItemJpaEntity> itemEntities = new ArrayList<>();
        for (OrderItem item : domain.getItems()) {
            OrderItemJpaEntity itemEntity = new OrderItemJpaEntity(
                    item.getId(),
                    entity,
                    item.getProductId(),
                    item.getProductName(),
                    item.getUnitPrice().getAmount(),
                    item.getQuantity(),
                    item.getSubtotal().getAmount(),
                    item.getNotes(),
                    domain.getCreatedAt()
            );
            itemEntities.add(itemEntity);
        }
        entity.setItems(itemEntities);
        return entity;
    }

    public Order toDomain(OrderJpaEntity entity) {
        List<OrderItem> items = entity.getItems().stream()
                .map(i -> new OrderItem(
                        i.getId(),
                        i.getProductId(),
                        i.getProductName(),
                        Money.of(i.getUnitPrice()),
                        i.getQuantity(),
                        i.getNotes()
                ))
                .toList();

        CustomerInfo customer = new CustomerInfo(
                entity.getCustomerName(),
                entity.getCustomerPhone(),
                entity.getCustomerTaxId()
        );

        return new Order(
                entity.getId(),
                entity.getOrderNumber(),
                entity.getStatus(),
                entity.getChannel(),
                items,
                Money.of(entity.getSubtotal()),
                Money.of(entity.getDiscount()),
                Money.of(entity.getTax()),
                Money.of(entity.getTotal()),
                customer,
                entity.getNotes(),
                entity.getPaidAt(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}

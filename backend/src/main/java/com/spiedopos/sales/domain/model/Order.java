package com.spiedopos.sales.domain.model;

import com.spiedopos.shared.domain.Money;
import com.spiedopos.shared.infrastructure.exception.InvalidStateTransitionException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Aggregate Root representing a rotisserie order.
 */
public class Order {

    private final UUID id;
    private final String orderNumber;
    private OrderStatus status;
    private final OrderChannel channel;
    private final List<OrderItem> items;
    private Money subtotal;
    private Money discount;
    private Money tax;
    private Money total;
    private CustomerInfo customerInfo;
    private String notes;
    private Instant paidAt;
    private final Instant createdAt;
    private Instant updatedAt;

    public Order(
            UUID id,
            String orderNumber,
            OrderStatus status,
            OrderChannel channel,
            List<OrderItem> items,
            Money subtotal,
            Money discount,
            Money tax,
            Money total,
            CustomerInfo customerInfo,
            String notes,
            Instant paidAt,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.id = id != null ? id : UUID.randomUUID();
        this.orderNumber = orderNumber;
        this.status = status != null ? status : OrderStatus.PENDING;
        this.channel = channel != null ? channel : OrderChannel.DINE_IN;
        this.items = items != null ? new ArrayList<>(items) : new ArrayList<>();
        this.subtotal = subtotal != null ? subtotal : Money.ZERO;
        this.discount = discount != null ? discount : Money.ZERO;
        this.tax = tax != null ? tax : Money.ZERO;
        this.total = total != null ? total : Money.ZERO;
        this.customerInfo = customerInfo != null ? customerInfo : CustomerInfo.anonymous();
        this.notes = notes;
        this.paidAt = paidAt;
        this.createdAt = createdAt != null ? createdAt : Instant.now();
        this.updatedAt = updatedAt != null ? updatedAt : Instant.now();
    }

    public static Order create(String orderNumber, OrderChannel channel, CustomerInfo customerInfo, String notes) {
        Order order = new Order(
                UUID.randomUUID(),
                orderNumber,
                OrderStatus.PENDING,
                channel,
                new ArrayList<>(),
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                customerInfo,
                notes,
                null,
                Instant.now(),
                Instant.now()
        );
        return order;
    }

    public void addItem(OrderItem item) {
        if (this.status != OrderStatus.PENDING) {
            throw new InvalidStateTransitionException("Cannot add items to an order with status: " + this.status);
        }
        this.items.add(item);
        calculateTotals();
        this.updatedAt = Instant.now();
    }

    public void removeItem(UUID itemId) {
        if (this.status != OrderStatus.PENDING) {
            throw new InvalidStateTransitionException("Cannot remove items from an order with status: " + this.status);
        }
        this.items.removeIf(item -> item.getId().equals(itemId));
        calculateTotals();
        this.updatedAt = Instant.now();
    }

    public void calculateTotals() {
        Money calculatedSubtotal = Money.ZERO;
        for (OrderItem item : items) {
            calculatedSubtotal = calculatedSubtotal.add(item.getSubtotal());
        }
        this.subtotal = calculatedSubtotal;
        // Total = Subtotal - Discount + Tax (configurable)
        Money netTotal = this.subtotal.subtract(this.discount).add(this.tax);
        this.total = netTotal.isNegative() ? Money.ZERO : netTotal;
    }

    public void applyDiscount(Money discountAmount) {
        if (discountAmount == null || discountAmount.isNegative()) {
            throw new IllegalArgumentException("Discount cannot be negative");
        }
        this.discount = discountAmount;
        calculateTotals();
        this.updatedAt = Instant.now();
    }

    public void markAsPaid() {
        if (this.status == OrderStatus.CANCELLED) {
            throw new InvalidStateTransitionException("Cannot pay a cancelled order");
        }
        this.paidAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public void transitionTo(OrderStatus newStatus) {
        if (this.status == newStatus) {
            return;
        }
        if (!this.status.canTransitionTo(newStatus)) {
            throw new InvalidStateTransitionException(
                    String.format("Invalid order transition from %s to %s", this.status, newStatus)
            );
        }
        this.status = newStatus;
        this.updatedAt = Instant.now();
    }

    public void cancel(String reason) {
        if (this.status == OrderStatus.DELIVERED) {
            throw new InvalidStateTransitionException("Cannot cancel an already delivered order");
        }
        this.status = OrderStatus.CANCELLED;
        this.notes = (this.notes != null ? this.notes + " | " : "") + "CANCELLED: " + reason;
        this.updatedAt = Instant.now();
    }

    // Getters
    public UUID getId() {
        return id;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public OrderChannel getChannel() {
        return channel;
    }

    public List<OrderItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    public Money getSubtotal() {
        return subtotal;
    }

    public Money getDiscount() {
        return discount;
    }

    public Money getTax() {
        return tax;
    }

    public Money getTotal() {
        return total;
    }

    public CustomerInfo getCustomerInfo() {
        return customerInfo;
    }

    public String getNotes() {
        return notes;
    }

    public Instant getPaidAt() {
        return paidAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

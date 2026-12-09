package com.spiedopos.sales.application.service;

import com.spiedopos.sales.application.dto.*;
import com.spiedopos.sales.application.port.input.CreateOrderUseCase;
import com.spiedopos.sales.application.port.input.GetOrderUseCase;
import com.spiedopos.sales.application.port.input.PayOrderUseCase;
import com.spiedopos.sales.application.port.input.UpdateOrderStatusUseCase;
import com.spiedopos.sales.domain.event.OrderCreatedEvent;
import com.spiedopos.sales.domain.event.OrderPaidEvent;
import com.spiedopos.sales.domain.event.OrderStatusChangedEvent;
import com.spiedopos.sales.domain.exception.OrderNotFoundException;
import com.spiedopos.sales.domain.model.*;
import com.spiedopos.sales.domain.port.output.OrderRepositoryPort;
import com.spiedopos.shared.domain.Money;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class OrderApplicationService implements
        CreateOrderUseCase,
        PayOrderUseCase,
        GetOrderUseCase,
        UpdateOrderStatusUseCase {

    private static final Logger log = LoggerFactory.getLogger(OrderApplicationService.class);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyMMdd");

    private final OrderRepositoryPort orderRepositoryPort;
    private final ApplicationEventPublisher eventPublisher;
    private final SimpMessagingTemplate messagingTemplate;

    public OrderApplicationService(
            OrderRepositoryPort orderRepositoryPort,
            ApplicationEventPublisher eventPublisher,
            SimpMessagingTemplate messagingTemplate
    ) {
        this.orderRepositoryPort = orderRepositoryPort;
        this.eventPublisher = eventPublisher;
        this.messagingTemplate = messagingTemplate;
    }

    @Override
    public OrderResponseDto execute(CreateOrderCommand command) {
        log.info("Creating new order for channel: {}", command.channel());

        long todayCount = orderRepositoryPort.countTodayOrders();
        String orderNumber = generateOrderNumber(todayCount + 1);

        CustomerInfo customerInfo = new CustomerInfo(
                command.customerName(),
                command.customerPhone(),
                command.customerTaxId()
        );

        Order order = Order.create(orderNumber, command.channel(), customerInfo, command.notes());

        for (CreateOrderItemCommand itemCmd : command.items()) {
            OrderItem item = OrderItem.create(
                    itemCmd.productId(),
                    itemCmd.productName(),
                    Money.of(itemCmd.unitPrice()),
                    itemCmd.quantity(),
                    itemCmd.notes()
            );
            order.addItem(item);
        }

        if (command.discount() != null) {
            order.applyDiscount(Money.of(command.discount()));
        }

        Order savedOrder = orderRepositoryPort.save(order);
        OrderResponseDto responseDto = OrderResponseDto.fromDomain(savedOrder);

        // Publish internal decoupled domain event
        eventPublisher.publishEvent(OrderCreatedEvent.from(savedOrder));

        // Send real-time notification to web clients via WebSocket STOMP
        messagingTemplate.convertAndSend("/topic/orders", responseDto);

        log.info("Order successfully created with id: {} and number: {}", savedOrder.getId(), savedOrder.getOrderNumber());
        return responseDto;
    }

    @Override
    public OrderResponseDto execute(UUID orderId) {
        log.info("Processing payment for order id: {}", orderId);
        Order order = orderRepositoryPort.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException(orderId));

        order.markAsPaid();
        Order savedOrder = orderRepositoryPort.save(order);
        OrderResponseDto responseDto = OrderResponseDto.fromDomain(savedOrder);

        // Publish internal domain event to trigger thermal printer, kardex, and analytics
        eventPublisher.publishEvent(OrderPaidEvent.from(savedOrder));

        messagingTemplate.convertAndSend("/topic/orders/paid", responseDto);
        log.info("Order {} marked as paid and event published", savedOrder.getOrderNumber());
        return responseDto;
    }

    @Override
    public OrderResponseDto execute(UUID orderId, UpdateOrderStatusCommand command) {
        log.info("Updating order {} to status: {}", orderId, command.newStatus());
        Order order = orderRepositoryPort.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException(orderId));

        OrderStatus previousStatus = order.getStatus();
        order.transitionTo(command.newStatus());

        Order savedOrder = orderRepositoryPort.save(order);
        OrderResponseDto responseDto = OrderResponseDto.fromDomain(savedOrder);

        eventPublisher.publishEvent(OrderStatusChangedEvent.of(
                savedOrder.getId(),
                savedOrder.getOrderNumber(),
                previousStatus,
                savedOrder.getStatus()
        ));

        messagingTemplate.convertAndSend("/topic/orders/status", responseDto);
        return responseDto;
    }

    @Override
    @Transactional(readOnly = true)
    public OrderResponseDto getById(UUID orderId) {
        return orderRepositoryPort.findById(orderId)
                .map(OrderResponseDto::fromDomain)
                .orElseThrow(() -> new OrderNotFoundException(orderId));
    }

    @Override
    @Transactional(readOnly = true)
    public OrderResponseDto getByOrderNumber(String orderNumber) {
        return orderRepositoryPort.findByOrderNumber(orderNumber)
                .map(OrderResponseDto::fromDomain)
                .orElseThrow(() -> new OrderNotFoundException(orderNumber));
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderResponseDto> getByStatus(OrderStatus status) {
        return orderRepositoryPort.findByStatus(status)
                .stream()
                .map(OrderResponseDto::fromDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderResponseDto> getRecentOrders(int limit) {
        return orderRepositoryPort.findAllRecent(limit)
                .stream()
                .map(OrderResponseDto::fromDomain)
                .toList();
    }

    private String generateOrderNumber(long sequence) {
        String datePart = LocalDate.now().format(DATE_FORMATTER);
        return String.format("SP-%s-%04d", datePart, sequence);
    }
}

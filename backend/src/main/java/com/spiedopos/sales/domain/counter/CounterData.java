package com.spiedopos.sales.domain.counter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

public final class CounterData {
  private CounterData() {}

  public record Branch(long id, String name, String businessName) {}

  public record Method(long id, String name, String group) {}

  public record PublicTurn(long id, Instant openedAt) {}

  public record Context(Branch branch, PublicTurn turn, List<Method> paymentMethods) {}

  public record Option(
      long id, String name, String exclusiveGroup, Long groupId, String groupName) {
    public Option(long id, String name, String exclusiveGroup) {
      this(id, name, exclusiveGroup, null, null);
    }
  }

  public record ChoiceGroup(long id, String name, int minimum, int maximum) {}

  public record Pricing(
      boolean variable,
      BigDecimal minimum,
      BigDecimal maximum,
      List<BigDecimal> quickPrices,
      long revision) {}

  public record Choices(boolean enabled, long revision, List<ChoiceGroup> groups) {}

  public record MenuProduct(
      long id,
      String name,
      String category,
      String imageUrl,
      BigDecimal price,
      boolean available,
      String unavailableReason,
      List<Option> options,
      Pricing pricing,
      Choices choices) {
    public MenuProduct(
        long id,
        String name,
        String category,
        String imageUrl,
        BigDecimal price,
        boolean available,
        String unavailableReason,
        List<Option> options) {
      this(id, name, category, imageUrl, price, available, unavailableReason, options, null, null);
    }

    public MenuProduct(
        long id,
        String name,
        String category,
        String imageUrl,
        BigDecimal price,
        boolean available,
        String unavailableReason) {
      this(id, name, category, imageUrl, price, available, unavailableReason, List.of());
    }
  }

  public record Menu(
      List<MenuProduct> items, int page, int size, long total, List<String> categories) {}

  public record LineInput(
      String productId,
      Integer quantity,
      String lineId,
      List<String> optionIds,
      String chosenPrice,
      String pricingRevision,
      String optionRevision,
      @com.fasterxml.jackson.annotation.JsonInclude(
              com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
          String inventoryRevision) {
    public LineInput(
        String productId,
        Integer quantity,
        String lineId,
        List<String> optionIds,
        String chosenPrice,
        String pricingRevision,
        String optionRevision) {
      this(
          productId,
          quantity,
          lineId,
          optionIds,
          chosenPrice,
          pricingRevision,
          optionRevision,
          null);
    }

    public LineInput(String productId, Integer quantity, String lineId, List<String> optionIds) {
      this(productId, quantity, lineId, optionIds, null, null, null);
    }

    public LineInput(String productId, Integer quantity) {
      this(productId, quantity, null, List.of());
    }
  }

  public record QuoteInput(String branchId, String modality, List<LineInput> lines) {}

  public record QuotedLine(
      long productId,
      String name,
      int quantity,
      BigDecimal unitPrice,
      BigDecimal total,
      Long recipeId,
      String lineId,
      List<Option> options,
      Long pricingRevision,
      Long optionRevision,
      @com.fasterxml.jackson.annotation.JsonInclude(
              com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
          String inventoryRevision) {
    public QuotedLine(
        long productId,
        String name,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal total,
        Long recipeId,
        String lineId,
        List<Option> options,
        Long pricingRevision,
        Long optionRevision) {
      this(
          productId,
          name,
          quantity,
          unitPrice,
          total,
          recipeId,
          lineId,
          options,
          pricingRevision,
          optionRevision,
          null);
    }

    public QuotedLine(
        long productId,
        String name,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal total,
        Long recipeId,
        String lineId,
        List<Option> options) {
      this(productId, name, quantity, unitPrice, total, recipeId, lineId, options, null, null);
    }

    public QuotedLine {
      lineId = lineId == null ? Long.toString(productId) : lineId;
      options = options == null ? List.of() : List.copyOf(options);
    }

    public QuotedLine(
        long productId,
        String name,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal total,
        Long recipeId) {
      this(productId, name, quantity, unitPrice, total, recipeId, null, List.of());
    }
  }

  public record Quote(List<QuotedLine> lines, BigDecimal total) {}

  public record SaleLine(
      String productId,
      Integer quantity,
      String unitPrice,
      String recipeId,
      String lineId,
      List<String> optionIds,
      String pricingRevision,
      String optionRevision,
      @com.fasterxml.jackson.annotation.JsonInclude(
              com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
          String inventoryRevision) {
    public SaleLine(
        String productId,
        Integer quantity,
        String unitPrice,
        String recipeId,
        String lineId,
        List<String> optionIds,
        String pricingRevision,
        String optionRevision) {
      this(
          productId,
          quantity,
          unitPrice,
          recipeId,
          lineId,
          optionIds,
          pricingRevision,
          optionRevision,
          null);
    }

    public SaleLine(
        String productId,
        Integer quantity,
        String unitPrice,
        String recipeId,
        String lineId,
        List<String> optionIds) {
      this(productId, quantity, unitPrice, recipeId, lineId, optionIds, null, null);
    }

    public SaleLine(String productId, Integer quantity, String unitPrice, String recipeId) {
      this(productId, quantity, unitPrice, recipeId, null, List.of());
    }
  }

  public record Allocation(String methodId, String amount, String received, String reference) {}

  public record ReceiptPayment(
      String method, String group, BigDecimal amount, BigDecimal received, BigDecimal change) {}

  public record Checkout(
      String operationId,
      String branchId,
      String turnId,
      String modality,
      List<SaleLine> lines,
      String paymentMethodId,
      String received,
      String reference,
      List<Allocation> payments) {
    public Checkout(
        String operationId,
        String branchId,
        String turnId,
        String modality,
        List<SaleLine> lines,
        String paymentMethodId,
        String received,
        String reference) {
      this(
          operationId,
          branchId,
          turnId,
          modality,
          lines,
          paymentMethodId,
          received,
          reference,
          null);
    }
  }

  public record OpenInput(String operationId, String opening) {}

  public record PrintInput(String requestId) {}

  public record Receipt(
      UUID operationId,
      long orderId,
      long branchId,
      String businessName,
      String branchName,
      String address,
      String number,
      Instant issuedAt,
      String modality,
      List<QuotedLine> lines,
      BigDecimal total,
      String paymentMethod,
      BigDecimal received,
      BigDecimal change,
      boolean copy,
      List<ReceiptPayment> payments,
      com.spiedopos.printing.api.TicketStyle style,
      Boolean hideOrderOptions) {
    public Receipt(
        UUID operationId,
        long orderId,
        long branchId,
        String businessName,
        String branchName,
        String address,
        String number,
        Instant issuedAt,
        String modality,
        List<QuotedLine> lines,
        BigDecimal total,
        String paymentMethod,
        BigDecimal received,
        BigDecimal change,
        boolean copy,
        List<ReceiptPayment> payments,
        com.spiedopos.printing.api.TicketStyle style) {
      this(
          operationId,
          orderId,
          branchId,
          businessName,
          branchName,
          address,
          number,
          issuedAt,
          modality,
          lines,
          total,
          paymentMethod,
          received,
          change,
          copy,
          payments,
          style,
          null);
    }

    public Receipt(
        UUID operationId,
        long orderId,
        long branchId,
        String businessName,
        String branchName,
        String address,
        String number,
        Instant issuedAt,
        String modality,
        List<QuotedLine> lines,
        BigDecimal total,
        String paymentMethod,
        BigDecimal received,
        BigDecimal change,
        boolean copy) {
      this(
          operationId,
          orderId,
          branchId,
          businessName,
          branchName,
          address,
          number,
          issuedAt,
          modality,
          lines,
          total,
          paymentMethod,
          received,
          change,
          copy,
          null,
          null);
    }

    public Receipt(
        UUID operationId,
        long orderId,
        long branchId,
        String businessName,
        String branchName,
        String address,
        String number,
        Instant issuedAt,
        String modality,
        List<QuotedLine> lines,
        BigDecimal total,
        String paymentMethod,
        BigDecimal received,
        BigDecimal change,
        boolean copy,
        List<ReceiptPayment> payments) {
      this(
          operationId,
          orderId,
          branchId,
          businessName,
          branchName,
          address,
          number,
          issuedAt,
          modality,
          lines,
          total,
          paymentMethod,
          received,
          change,
          copy,
          payments,
          null);
    }

    public Receipt {
      payments = payments == null ? List.of() : List.copyOf(payments);
    }
  }
}

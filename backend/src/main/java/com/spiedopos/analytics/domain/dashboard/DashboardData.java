package com.spiedopos.analytics.domain.dashboard;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class DashboardData {
  private DashboardData() {}

  public record MoneyFlow(
      BigDecimal sales,
      BigDecimal purchasesPaid,
      BigDecimal expensesPaid,
      BigDecimal advances,
      BigDecimal withdrawals,
      BigDecimal extraIncome,
      BigDecimal result) {}

  public record Totals(
      long orders,
      BigDecimal sales,
      BigDecimal refunds,
      BigDecimal netSales,
      BigDecimal collected,
      BigDecimal supplyCost,
      BigDecimal commissions,
      BigDecimal purchases,
      long purchaseCount,
      BigDecimal expenses,
      BigDecimal losses,
      long pendingCosts,
      long estimatedCommissions,
      BigDecimal grossProfit,
      BigDecimal result,
      BigDecimal averageTicket) {}

  public record Product(
      long id,
      String name,
      BigDecimal quantity,
      BigDecimal sales,
      BigDecimal cost,
      BigDecimal contribution) {}

  public record Day(String date, BigDecimal sales, BigDecimal purchases, BigDecimal expenses) {}

  public record Payment(String method, BigDecimal collected, BigDecimal refunded, BigDecimal net) {}

  public record ExpenseGroup(String category, BigDecimal total) {}

  public record Stock(
      long id, String name, String unit, BigDecimal available, BigDecimal minimum) {}

  public record Operations(long waitingOrdersNow, long lowStockCount, BigDecimal stockValueNow) {}

  public record CashClose(
      long id,
      Instant closedAt,
      String method,
      BigDecimal declared,
      BigDecimal expected,
      BigDecimal difference) {}

  public record Dashboard(
      String from,
      String to,
      String previousFrom,
      String previousTo,
      Instant generatedAt,
      Totals totals,
      Totals previous,
      List<Day> days,
      List<Product> bestSellers,
      List<Product> bestContributors,
      List<Payment> payments,
      List<ExpenseGroup> expenseGroups,
      Operations operations,
      List<Stock> lowStock,
      List<CashClose> closedCash,
      MoneyFlow moneyFlow,
      MoneyFlow previousMoneyFlow,
      List<Day> moneyDays) {}
}

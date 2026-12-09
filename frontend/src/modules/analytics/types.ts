export interface MoneyFlow {
  sales: string;
  purchasesPaid: string;
  expensesPaid: string;
  advances: string;
  withdrawals: string;
  extraIncome: string;
  result: string;
}
export interface Totals {
  orders: string;
  sales: string;
  refunds: string;
  netSales: string;
  collected: string;
  supplyCost: string;
  commissions: string;
  purchases: string;
  purchaseCount: string;
  expenses: string;
  losses: string;
  pendingCosts: string;
  estimatedCommissions: string;
  grossProfit: string | null;
  result: string | null;
  averageTicket: string;
}
export interface Product {
  id: string;
  name: string;
  quantity: string;
  sales: string;
  cost: string;
  contribution: string | null;
}
export interface Day {
  date: string;
  sales: string;
  purchases: string;
  expenses: string;
}
export interface Dashboard {
  moneyFlow?: MoneyFlow;
  previousMoneyFlow?: MoneyFlow;
  moneyDays?: Day[];
  from: string;
  to: string;
  previousFrom: string;
  previousTo: string;
  generatedAt: string;
  totals: Totals;
  previous: Totals;
  days: Day[];
  bestSellers: Product[];
  bestContributors: Product[];
  payments: {
    method: string;
    collected: string;
    refunded: string;
    net: string;
  }[];
  expenseGroups: { category: string; total: string }[];
  operations: {
    waitingOrdersNow: string;
    lowStockCount: string;
    stockValueNow: string | null;
  };
  lowStock: {
    id: string;
    name: string;
    unit: string;
    available: string;
    minimum: string;
  }[];
  closedCash: {
    id: string;
    closedAt: string;
    method: string;
    declared: string;
    expected: string;
    difference: string;
  }[];
}

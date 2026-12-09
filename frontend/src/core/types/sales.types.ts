export type OrderStatus =
  | 'PENDING'
  | 'IN_PREPARATION'
  | 'READY'
  | 'DELIVERED'
  | 'CANCELLED';

export type OrderChannel =
  | 'DINE_IN'
  | 'TAKEAWAY'
  | 'PEDIDOSYA'
  | 'PHONE';

export interface OrderItemResponse {
  id: string;
  productId: string;
  productName: string;
  unitPrice: number;
  quantity: number;
  subtotal: number;
  notes?: string;
}

export interface OrderResponse {
  id: string;
  orderNumber: string;
  status: OrderStatus;
  channel: OrderChannel;
  subtotal: number;
  discount: number;
  tax: number;
  total: number;
  customerName: string;
  customerPhone?: string;
  customerTaxId?: string;
  notes?: string;
  paidAt?: string;
  createdAt: string;
  updatedAt: string;
  items: OrderItemResponse[];
}

export interface CreateOrderItemCommand {
  productId: string;
  productName: string;
  unitPrice: number;
  quantity: number;
  notes?: string;
}

export interface CreateOrderCommand {
  channel: OrderChannel;
  customerName?: string;
  customerPhone?: string;
  customerTaxId?: string;
  notes?: string;
  discount?: number;
  items: CreateOrderItemCommand[];
}

export interface UpdateOrderStatusCommand {
  newStatus: OrderStatus;
  reason?: string;
}

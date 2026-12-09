export interface ReceiptItem {
  name: string;
  quantity: number;
  unitPrice: number;
  subtotal: number;
  notes?: string;
}

export interface ReceiptHeader {
  businessName: string;
  businessSubtitle: string;
  taxId: string;
  address: string;
  phone: string;
}

export interface OrderReceipt {
  header: ReceiptHeader;
  orderNumber: string;
  channel: string;
  customerName: string;
  customerTaxId: string;
  items: ReceiptItem[];
  subtotal: number;
  discount: number;
  total: number;
  issueTime: string;
  cashierName: string;
  footerMessage: string;
}

export interface PrinterStatus {
  reachable: boolean;
  protocol: string;
}

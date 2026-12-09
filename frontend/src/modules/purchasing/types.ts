export type PurchaseLineInput = {
  ingredientId: string;
  presentationId: string;
  quantity: string;
  factor: string;
} & (
  | { lineTotal: string; unitPrice?: never }
  | { unitPrice: string; lineTotal?: never }
);
export interface PurchaseInput {
  operationId: string;
  document: string | null;
  date: string;
  notes: string | null;
  lines: PurchaseLineInput[];
}
export interface ReceivedLine {
  id: string;
  ingredientId: string;
  name: string;
  unit: string;
  presentation: string;
  quantity: string;
  factor: string;
  baseQuantity: string;
  unitPrice: string;
  total: string;
  addsInventory?: boolean;
}
export interface PurchaseReceipt {
  id: string;
  branchId: string;
  document: string;
  date: string;
  receivedAt: string;
  notes: string | null;
  total: string;
  lines: ReceivedLine[];
}
export interface PurchasePage {
  items: Omit<PurchaseReceipt, "branchId" | "notes" | "lines">[];
  page: number;
  size: number;
  total: string;
}

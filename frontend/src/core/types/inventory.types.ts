export type MovementType =
  | 'PURCHASE'
  | 'SALE_CONSUMPTION'
  | 'WASTE_MERMA'
  | 'ADJUSTMENT';

export interface InventoryItem {
  id: string;
  sku: string;
  name: string;
  unitOfMeasure: string;
  currentStock: number;
  minimumStock: number;
  costPerUnit: number;
}

export interface RegisterMovementCommand {
  inventoryItemId: string;
  movementType: MovementType;
  quantity: number;
  reason?: string;
  referenceId?: string;
}

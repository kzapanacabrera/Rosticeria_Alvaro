export interface MenuProduct {
  id: string;
  name: string;
  category: string;
  imageUrl: string | null;
  price: string;
  available: boolean;
  unavailableReason: string | null;
  options?: ProductOption[];
  pricing?: Pricing;
  choices?: Choices;
}
export interface Pricing {
  variable: boolean;
  minimum: string | null;
  maximum: string | null;
  quickPrices: string[];
  revision: string;
}
export interface ChoiceGroup {
  id: string;
  name: string;
  minimum: number;
  maximum: number;
}
export interface Choices {
  enabled: boolean;
  revision: string;
  groups: ChoiceGroup[];
}
export interface ProductOption {
  id: string;
  name: string;
  exclusiveGroup: string | null;
  groupId?: string | null;
  groupName?: string | null;
}
export interface BasketLine {
  product: MenuProduct;
  count: number;
  lineId?: string;
  optionIds?: string[];
}
export const basketKey = (line: BasketLine) => line.lineId ?? line.product.id;
export type Modality = "SALON" | "PARA_LLEVAR";
export interface CounterBranch {
  id: string;
  name: string;
  businessName: string;
}
export interface CounterTurn {
  id: string;
  openedAt: string;
}
export interface PaymentMethod {
  id: string;
  name: string;
  group: string;
}
export interface CounterContext {
  branch: CounterBranch;
  turn: CounterTurn | null;
  paymentMethods: PaymentMethod[];
}
export interface CounterMenu {
  items: MenuProduct[];
  page: number;
  size: number;
  total: string;
  categories: string[];
}
export interface QuotedLine {
  productId: string;
  name: string;
  quantity: number;
  unitPrice: string;
  total: string;
  recipeId: string | null;
  lineId?: string;
  options?: ProductOption[];
  pricingRevision?: string;
  optionRevision?: string;
  inventoryRevision?: string;
}
export interface PaymentAllocation {
  methodId: string;
  amount: string;
  received: string;
  reference: string | null;
}
export interface Quote {
  lines: QuotedLine[];
  total: string;
}
export interface Checkout {
  operationId: string;
  branchId: string;
  turnId: string;
  modality: Modality;
  lines: {
    productId: string;
    quantity: number;
    unitPrice: string;
    recipeId: string | null;
    lineId?: string;
    optionIds?: string[];
    pricingRevision?: string;
    optionRevision?: string;
    inventoryRevision?: string;
  }[];
  paymentMethodId?: string;
  received?: string;
  reference?: string | null;
  payments?: PaymentAllocation[];
}
export interface Receipt {
  style?: import("../printing/TicketView").TicketStyle | null;
  operationId: string;
  orderId: string;
  branchId: string;
  businessName: string;
  branchName: string;
  address: string;
  number: string;
  issuedAt: string;
  modality: Modality;
  lines: QuotedLine[];
  total: string;
  paymentMethod: string;
  received: string;
  change: string;
  copy: boolean;
  hideOrderOptions?: boolean | null;
  payments?: {
    method: string;
    group: string;
    amount: string;
    received: string;
    change: string;
  }[];
}

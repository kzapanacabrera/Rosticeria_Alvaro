export interface Category {
  id: string;
  name: string;
}
export interface Product {
  id: string;
  code: string;
  name: string;
  description: string | null;
  categoryId: string;
  categoryName: string;
  imageUrl: string | null;
  active: boolean;
  configured: boolean;
  offered: boolean;
  price: string | null;
  variablePrice?: boolean;
  maximumPrice?: string | null;
  revision: string;
  priceRevision: string | null;
  recipeVersion: number | null;
  saleMode?: "RECETA" | "DIRECTA";
  directIngredientId?: string | null;
  directQuantity?: string | null;
  publishedRecipeId?: string | null;
}
export interface ProductInput {
  code: string;
  name: string;
  description: string;
  categoryId: string;
  active: boolean;
  revision: string | null;
}
export interface ProductPage {
  items: Product[];
  page: number;
  size: number;
  total: string;
  canManage: boolean;
  canPrice: boolean;
}
export interface Choice extends Category {
  symbol: string | null;
  decimals: boolean;
}
export interface Ingredient {
  id: string;
  code: string;
  name: string;
  description: string | null;
  categoryId: string;
  categoryName: string;
  unitId: string;
  unit: string;
  nature: string;
  active: boolean;
  imageUrl: string | null;
  revision: string;
  costPending: boolean;
  stockControl?: string;
}
export interface IngredientInput {
  code: string;
  name: string;
  description: string;
  categoryId: string;
  unitId: string;
  nature: string;
  active: boolean;
  revision: string | null;
  stockControl?: string;
}
export interface IngredientPage {
  items: Ingredient[];
  page: number;
  size: number;
  total: string;
}
export interface IngredientOptions {
  categories: Choice[];
  units: Choice[];
}
export interface RecipeLine {
  ingredientId: string;
  name: string;
  unit: string;
  nature: string;
  ingredientActive: boolean;
  quantity: string;
  waste: string;
  gross: string;
  modality: string;
  costPending: boolean;
  stockControl?: string;
}
export interface Recipe {
  id: string;
  version: number;
  state: "BORRADOR" | "PUBLICADA" | "RETIRADA";
  revision: string;
  description: string | null;
  lines: RecipeLine[];
}
export interface LineInput {
  ingredientId: string;
  quantity: string;
  waste: string;
  modality: string;
}

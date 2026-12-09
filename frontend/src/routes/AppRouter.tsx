import { CounterOrdersPage } from "../modules/counter/CounterOrdersPage";
import { MenuPage } from "../modules/printing/MenuPage";
import { PurchaseCorrectionPage } from "../modules/purchasing/PurchaseCorrectionPage";
import { PaymentCorrectionPage } from "../modules/payments/PaymentCorrectionPage";
import { CostConfirmationPage } from "../modules/inventory/CostConfirmationPage";
import { BrowserRouter, Navigate, Route, Routes } from "react-router-dom";
import { LoaderCircle } from "lucide-react";
import { AuthProvider, useAuth } from "../modules/identity/AuthProvider";
import { LoginPage } from "../modules/identity/LoginPage";
import { AccountPage } from "../modules/identity/security/AccountPage";
import { RecoveryPage } from "../modules/identity/security/RecoveryPage";
import { BranchPage } from "../modules/identity/BranchPage";
import { HomePage } from "../modules/identity/HomePage";
import { UsersLayout } from "../modules/identity/management/UsersLayout";
import { UsersPage } from "../modules/identity/management/UsersPage";
import { UserFormPage } from "../modules/identity/management/UserFormPage";
import { UserPasswordPage } from "../modules/identity/management/UserPasswordPage";
import { StockPage } from "../modules/inventory/StockPage";
import { InventoryHistoryPage } from "../modules/inventory/InventoryTools";
import { PurchaseLayout } from "../modules/purchasing/PurchaseLayout";
import {
  PurchasesPage,
  PurchaseDetailPage,
} from "../modules/purchasing/PurchasePages";
import { NewPurchasePage } from "../modules/purchasing/NewPurchasePage";
import { StockOpeningPage } from "../modules/inventory/StockOpeningPage";
import { CounterPage } from "../modules/counter/CounterPage";
import { TicketPage } from "../modules/counter/TicketPage";
import { CloseCashPage } from "../modules/counter/CloseCashPage";
import { SalesReportPage } from "../modules/counter/SalesReportPage";
import { DashboardPage } from "../modules/analytics/DashboardPage";
import { ExpensesPage } from "../modules/expenses/ExpensesPage";
import { BusinessSettingsPage } from "../modules/identity/BusinessSettingsPage";
import { ExpenseCorrectionPage } from "../modules/expenses/ExpenseCorrectionPage";
import { SaleManagementPage } from "../modules/counter/SaleManagementPage";
import { StockOperationsPage } from "../modules/inventory/StockOperationsPage";
import { AdministrativePaymentsPage } from "../modules/payments/AdministrativePaymentsPage";
import "../modules/payments/payments.css";
import {
  CatalogLayout,
  CategoriesPage,
  ProductsPage,
  ProductDetailPage,
  ProductFormPage,
  ProductPricePage,
  ProductPhotoPage,
  IngredientsPage,
  IngredientFormPage,
  IngredientPhotoPage,
  RecipePage,
  ProductOptionsPage,
  SaleSetupPage,
} from "../modules/catalog";

/**
 * Foundation routing tree for SpiedoPOS.
 * UI Views will be attached in subsequent phases as requested.
 */
function SessionRoutes() {
  const auth = useAuth();
  if (auth.loading)
    return (
      <main className="page-loading" role="status">
        <LoaderCircle className="spin" aria-hidden="true" /> Preparando tu
        acceso…
      </main>
    );
  return (
    <Routes>
      <Route path="/" element={<CounterPage />} />
      <Route path="/pedidos-del-dia" element={<CounterOrdersPage />} />
      <Route path="/ticket/:id" element={<TicketPage />} />
      <Route path="/cerrar-caja" element={<CloseCashPage />} />
      <Route path="/vendido" element={<SalesReportPage />} />
      <Route path="/resumen" element={<DashboardPage />} />
      <Route path="/gastos" element={<ExpensesPage />} />
      <Route path="/menu" element={<MenuPage />} />
      <Route path="/negocio" element={<BusinessSettingsPage />} />
      <Route path="/gastos/:id/corregir" element={<ExpenseCorrectionPage />} />
      <Route path="/ventas" element={<SaleManagementPage />} />
      <Route path="/ventas/:id" element={<SaleManagementPage />} />
      <Route path="/perdidas" element={<StockOperationsPage wasteOnly />} />
      <Route path="/inventario/costos" element={<CostConfirmationPage />} />
      <Route path="/inventario/movimiento" element={<StockOperationsPage />} />
      <Route path="/pagos/correcciones" element={<PaymentCorrectionPage />} />
      <Route
        path="/compras/:id/corregir"
        element={<PurchaseCorrectionPage />}
      />
      <Route path="/pagos" element={<AdministrativePaymentsPage />} />
      <Route path="/entrar" element={<LoginPage />} />
      <Route path="/mi-cuenta" element={<AccountPage />} />
      <Route path="/recuperar-contrasena" element={<RecoveryPage />} />
      <Route path="/sucursal" element={<BranchPage />} />
      <Route path="/inicio" element={<HomePage />} />
      <Route path="/existencias" element={<StockPage />} />
      <Route path="/inventario" element={<StockPage />} />
      <Route path="/inventario/:id/inicio" element={<StockOpeningPage />} />
      <Route
        path="/inventario/:id/presentaciones"
        element={<Navigate to="/inventario" replace />}
      />
      <Route
        path="/inventario/:id/movimientos"
        element={<InventoryHistoryPage />}
      />
      <Route element={<PurchaseLayout />}>
        <Route path="/compras" element={<PurchasesPage />} />
        <Route path="/compras/nueva" element={<NewPurchasePage />} />
        <Route path="/compras/:id" element={<PurchaseDetailPage />} />
      </Route>
      <Route path="/existencias/:id/inicio" element={<StockOpeningPage />} />
      <Route element={<UsersLayout />}>
        <Route path="/usuarios" element={<UsersPage />} />
        <Route path="/usuarios/nuevo" element={<UserFormPage />} />
        <Route path="/usuarios/:id/editar" element={<UserFormPage />} />
        <Route path="/usuarios/:id/contrasena" element={<UserPasswordPage />} />
      </Route>
      <Route element={<CatalogLayout />}>
        <Route path="/productos" element={<ProductsPage />} />
        <Route path="/productos/categorias" element={<CategoriesPage />} />
        <Route
          path="/ingredientes/categorias"
          element={<CategoriesPage ingredients />}
        />
        <Route path="/productos/nuevo" element={<ProductFormPage />} />
        <Route path="/productos/:id" element={<ProductDetailPage />} />
        <Route path="/productos/:id/editar" element={<ProductFormPage />} />
        <Route path="/productos/:id/precio" element={<ProductPricePage />} />
        <Route path="/productos/:id/foto" element={<ProductPhotoPage />} />
        <Route path="/productos/:id/receta" element={<RecipePage />} />
        <Route path="/productos/:id/inventario" element={<SaleSetupPage />} />
        <Route
          path="/productos/:id/opciones"
          element={<ProductOptionsPage />}
        />
        <Route path="/ingredientes" element={<IngredientsPage />} />
        <Route path="/ingredientes/nuevo" element={<IngredientFormPage />} />
        <Route path="/ingredientes/:id" element={<IngredientFormPage />} />
        <Route
          path="/ingredientes/:id/foto"
          element={<IngredientPhotoPage />}
        />
      </Route>
      <Route path="*" element={<Navigate replace to="/" />} />
    </Routes>
  );
}
export function AppRouter() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <SessionRoutes />
      </AuthProvider>
    </BrowserRouter>
  );
}

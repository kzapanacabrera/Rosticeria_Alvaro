package com.spiedopos;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.spiedopos.cash.api.CounterCash;
import com.spiedopos.cash.infrastructure.counter.CounterCashAdapter;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.identity.application.port.IdentityStore;
import com.spiedopos.inventory.domain.stock.StockData;
import com.spiedopos.inventory.infrastructure.stock.StockOpeningStore;
import com.spiedopos.platform.api.BusinessException;
import com.spiedopos.sales.application.counter.CounterCheckoutService;
import com.spiedopos.sales.domain.counter.CounterData.*;
import com.spiedopos.sales.infrastructure.counter.*;
import com.spiedopos.support.TestDatabase;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class CounterIntegrationTest {
  static final EmbeddedPostgres PG = TestDatabase.start();

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry r) {
    r.add("spiedo.recovery.mail-enabled", () -> false);
    r.add("spiedo.recovery.worker-enabled", () -> false);
    r.add("spring.datasource.url", () -> PG.getJdbcUrl("postgres", "postgres"));
    r.add("spring.datasource.username", () -> "postgres");
    r.add("spring.datasource.password", () -> "postgres");
  }

  @AfterAll
  static void stop() throws Exception {
    PG.close();
  }

  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired PasswordEncoder encoder;
  @Autowired StockOpeningStore stock;
  @Autowired CounterCash cash;
  @Autowired CounterCashAdapter cashAdapter;
  @Autowired CounterReadStore reads;
  @Autowired CounterCheckoutService sales;
  @Autowired CounterCheckoutAdapter operations;
  @Autowired IdentityStore identities;
  @Autowired com.spiedopos.catalog.infrastructure.ProductOptionsStore options;
  @Autowired com.spiedopos.purchasing.application.PurchaseService purchases;
  @Autowired com.spiedopos.purchasing.infrastructure.receiving.PurchaseAdapter purchaseStore;
  @Autowired com.spiedopos.analytics.infrastructure.dashboard.DashboardStore dashboard;
  @Autowired com.spiedopos.expenses.infrastructure.recording.ExpenseStore expenses;
  @Autowired com.spiedopos.identity.infrastructure.web.BusinessSettingsStore businessSettings;
  @Autowired SaleManagementStore saleManagement;
  @Autowired com.spiedopos.inventory.infrastructure.stock.StockOperationsStore stockOperations;
  @Autowired com.spiedopos.inventory.infrastructure.reference.IngredientStore ingredientReferences;
  @Autowired com.spiedopos.inventory.infrastructure.stock.CostConfirmationStore costConfirmations;

  @Autowired
  com.spiedopos.purchasing.infrastructure.receiving.PurchaseCorrectionStore purchaseCorrections;

  @Autowired
  com.spiedopos.payments.infrastructure.counter.PaymentCorrectionStore paymentCorrections;

  @Autowired
  com.spiedopos.payments.infrastructure.counter.AdministrativePaymentsStore administrativePayments;

  long branch, other, owner, cashier, cook, raw, cooked, potato, box, product, recipe, method, qr;
  String ownerName, cashierName, cookName, password, suffix;
  CurrentAccess.Scope scope;
  CounterCash.Turn turn;

  @BeforeEach
  void setup() {
    suffix = UUID.randomUUID().toString().substring(0, 8);
    password = UUID.randomUUID().toString();
    long company =
        jdbc.queryForObject(
            "INSERT INTO empresa(razon_social,nombre_comercial,nit_ci,direccion_legal) VALUES('Pruebas','Negocio de prueba',?,'Prueba') RETURNING id",
            Long.class,
            suffix);
    branch =
        jdbc.queryForObject(
            "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'A','Central','Prueba') RETURNING id",
            Long.class,
            company);
    other =
        jdbc.queryForObject(
            "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'B','Otra','Prueba') RETURNING id",
            Long.class,
            company);
    String hash = encoder.encode(password);
    ownerName = "duena-" + suffix;
    cashierName = "caja-" + suffix;
    cookName = "supervisor-" + suffix;
    owner = user(ownerName, hash, "ADMIN");
    cashier = user(cashierName, hash, "CAJERO");
    cook = user(cookName, hash, "GERENTE");
    jdbc.update(
        "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,s.id,r.id FROM sucursales s CROSS JOIN roles r WHERE r.codigo='ADMIN' ON CONFLICT DO NOTHING",
        owner);
    scope = new CurrentAccess.Scope(owner, branch, Set.of());
    long cat =
        jdbc.queryForObject(
            "INSERT INTO categorias_insumo(nombre) VALUES(?) RETURNING id",
            Long.class,
            "Ingredientes-" + suffix);
    long unit =
        jdbc.queryForObject("SELECT id FROM unidades_medida WHERE codigo='UNIDAD'", Long.class);
    long kg = jdbc.queryForObject("SELECT id FROM unidades_medida WHERE codigo='KG'", Long.class);
    raw = ingredient(cat, unit, "Crudo", "CRUDO");
    cooked = ingredient(cat, unit, "Cocido", "ELABORADO");
    potato = ingredient(cat, kg, "Papa", "CRUDO");
    box = ingredient(cat, unit, "Caja", "ENVASE");
    jdbc.update("INSERT INTO inventario_sucursal(sucursal_id,insumo_id) VALUES(?,?)", branch, raw);
    opening(cooked, "10", "40");
    opening(potato, "10", "4");
    opening(box, "20", "1");
    long pc =
        jdbc.queryForObject(
            "INSERT INTO categorias_producto(codigo,nombre) VALUES(?,?) RETURNING id",
            Long.class,
            "PC-" + suffix,
            "Pollos-" + suffix);
    product =
        jdbc.queryForObject(
            "INSERT INTO productos(categoria_id,codigo,nombre) VALUES(?,?,?) RETURNING id",
            Long.class,
            pc,
            "P-" + suffix,
            "Cuarto de pollo-" + suffix);
    jdbc.update(
        "INSERT INTO productos_sucursal(sucursal_id,producto_id,precio_venta) VALUES(?,?,25.10)",
        branch,
        product);
    recipe =
        jdbc.queryForObject(
            "INSERT INTO recetas(producto_id,version) VALUES(?,1) RETURNING id",
            Long.class,
            product);
    jdbc.update(
        "INSERT INTO recetas_escandallo(receta_id,insumo_id,cantidad_neta,aplica_modalidad) VALUES(?,?,0.25,'TODAS'),(?,?,0.18,'TODAS'),(?,?,1,'PARA_LLEVAR')",
        recipe,
        cooked,
        recipe,
        potato,
        recipe,
        box);
    jdbc.update("UPDATE recetas SET estado='PUBLICADA' WHERE id=?", recipe);
    turn = cash.open(branch, new BigDecimal("100.00"), UUID.randomUUID());
    method = jdbc.queryForObject("SELECT id FROM formas_pago WHERE codigo='EFECTIVO'", Long.class);
    qr = jdbc.queryForObject("SELECT id FROM formas_pago WHERE codigo='QR_SIMPLE'", Long.class);
  }

  long user(String name, String hash, String role) {
    long id =
        jdbc.queryForObject(
            "INSERT INTO usuarios(nombre_completo,usuario,clave_hash) VALUES(?,?,?) RETURNING id",
            Long.class,
            name,
            name,
            hash);
    jdbc.update(
        "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,?,id FROM roles WHERE codigo=?",
        id,
        branch,
        role);
    return id;
  }

  long ingredient(long cat, long unit, String name, String nature) {
    return jdbc.queryForObject(
        "INSERT INTO insumos(categoria_id,unidad_medida_id,codigo,nombre,naturaleza) VALUES(?,?,?,?,?) RETURNING id",
        Long.class,
        cat,
        unit,
        name + "-" + suffix,
        name,
        nature);
  }

  void opening(long ingredient, String quantity, String cost) {
    stock.opening(
        scope,
        new StockData.Opening(
            UUID.randomUUID().toString(),
            Long.toString(ingredient),
            quantity,
            cost,
            "Conteo de prueba"));
  }

  Checkout input(UUID key, int quantity, String received, String modality) {
    return new Checkout(
        key.toString(),
        Long.toString(branch),
        Long.toString(turn.id()),
        modality,
        List.of(new SaleLine(Long.toString(product), quantity, "25.10", Long.toString(recipe))),
        Long.toString(method),
        received,
        null);
  }

  BigDecimal balance(long ingredient) {
    return jdbc.queryForObject(
        "SELECT stock_actual FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=?",
        BigDecimal.class,
        branch,
        ingredient);
  }

  long orderCount() {
    return jdbc.queryForObject(
        "SELECT count(*) FROM ordenes WHERE sucursal_id=?", Long.class, branch);
  }

  record Session(MockHttpSession session, String token) {}

  Session anonymous() throws Exception {
    var result = mvc.perform(get("/api/v1/auth/csrf")).andReturn();
    return new Session(
        (MockHttpSession) result.getRequest().getSession(),
        json.readTree(result.getResponse().getContentAsString()).get("token").asText());
  }

  Session login(String name) throws Exception {
    var initial = anonymous();
    mvc.perform(
            post("/api/v1/auth/login")
                .session(initial.session())
                .header("X-CSRF-TOKEN", initial.token())
                .param("username", name)
                .param("password", password))
        .andExpect(status().isOk());
    var token = mvc.perform(get("/api/v1/auth/csrf").session(initial.session())).andReturn();
    var next =
        new Session(
            initial.session(),
            json.readTree(token.getResponse().getContentAsString()).get("token").asText());
    mvc.perform(
            post("/api/v1/auth/branch")
                .session(next.session())
                .header("X-CSRF-TOKEN", next.token())
                .contentType("application/json")
                .content(json.writeValueAsString(Map.of("branchId", Long.toString(branch)))))
        .andExpect(status().isOk());
    return next;
  }

  @Test
  void anonymousCanSellButRequiresCsrfAndReceivesOnlyPublicFields() throws Exception {
    var menu =
        mvc.perform(get("/api/v1/counter/" + branch + "/menu"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(menu).doesNotContain("costo", "clave_hash", "margen");
    assertThat(json.readTree(menu).get("items").get(0).get("available").asBoolean()).isTrue();
    var input = input(UUID.randomUUID(), 1, "50.00", "PARA_LLEVAR");
    mvc.perform(
            post("/api/v1/counter/checkout")
                .contentType("application/json")
                .content(json.writeValueAsString(input)))
        .andExpect(status().isForbidden());
    var anonymous = anonymous();
    var response =
        mvc.perform(
                post("/api/v1/counter/checkout")
                    .session(anonymous.session())
                    .header("X-CSRF-TOKEN", anonymous.token())
                    .contentType("application/json")
                    .content(json.writeValueAsString(input)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(json.readTree(response).get("orderId").isTextual()).isTrue();
    assertThat(json.readTree(response).get("change").asText()).isEqualTo("24.90");
    assertThat(balance(raw)).isZero();
    assertThat(balance(cooked)).isEqualByComparingTo("9.75");
    assertThat(balance(potato)).isEqualByComparingTo("9.82");
    assertThat(balance(box)).isEqualByComparingTo("19");
    assertThat(
            jdbc.queryForObject(
                "SELECT usuario_cajero_id FROM ordenes WHERE sucursal_id=?", Long.class, branch))
        .isEqualTo(turn.actorId());

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM trabajos_impresion WHERE sucursal_id=? AND destino='NAVEGADOR' AND estado='PENDIENTE'",
                Long.class,
                branch))
        .isEqualTo(1);
  }

  @Test
  void idempotencySurvivesClosedTurnAndRejectsChangedContent() {
    var key = UUID.randomUUID();
    var command = input(key, 1, "50.00", "PARA_LLEVAR");
    var first = sales.checkout(command);
    assertThat(sales.checkout(command).orderId()).isEqualTo(first.orderId());
    assertThatThrownBy(() -> sales.checkout(input(key, 2, "100.00", "PARA_LLEVAR")))
        .isInstanceOf(BusinessException.class);
    cashAdapter.close(
        new CurrentAccess.Scope(cashier, branch, Set.of()),
        turn.id(),
        new CounterCashAdapter.Counts("125.10", "0", "0", "0", null));
    assertThat(sales.checkout(command).orderId()).isEqualTo(first.orderId());
    assertThat(orderCount()).isEqualTo(1);
    assertThatThrownBy(() -> sales.checkout(input(UUID.randomUUID(), 1, "50.00", "SALON")))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  void concurrentSameOperationProducesOnePaymentAndOneConsumption() throws Exception {
    var command = input(UUID.randomUUID(), 1, "50.00", "PARA_LLEVAR");
    var results = parallel(() -> sales.checkout(command), () -> sales.checkout(command));
    assertThat(results.get(0)).isInstanceOf(Receipt.class);
    assertThat(results.get(1)).isInstanceOf(Receipt.class);
    assertThat(((Receipt) results.get(0)).orderId())
        .isEqualTo(((Receipt) results.get(1)).orderId());
    assertThat(orderCount()).isEqualTo(1);
    assertThat(balance(cooked)).isEqualByComparingTo("9.75");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM orden_pagos WHERE sucursal_id=?", Long.class, branch))
        .isEqualTo(1);
  }

  @Test
  void concurrentSalesCannotOversellStockAndRollbackTheLosingOrder() throws Exception {
    var results =
        parallel(
            () -> sales.checkout(input(UUID.randomUUID(), 40, "1500.00", "SALON")),
            () -> sales.checkout(input(UUID.randomUUID(), 40, "1500.00", "SALON")));
    assertThat(results.stream().filter(Receipt.class::isInstance).count()).isEqualTo(1);
    assertThat(orderCount()).isEqualTo(1);
    assertThat(balance(cooked)).isZero();
    assertThat(balance(box)).isEqualByComparingTo("20");
  }

  @Test
  void paymentFailureRollsBackStockOrderAndPrintJob() {
    String reference = "QR-" + UUID.randomUUID();
    var base = input(UUID.randomUUID(), 1, "25.10", "PARA_LLEVAR");
    sales.checkout(
        new Checkout(
            base.operationId(),
            base.branchId(),
            base.turnId(),
            base.modality(),
            base.lines(),
            Long.toString(qr),
            "25.10",
            reference));
    var second =
        new Checkout(
            UUID.randomUUID().toString(),
            base.branchId(),
            base.turnId(),
            base.modality(),
            base.lines(),
            Long.toString(qr),
            "25.10",
            reference);
    assertThatThrownBy(() -> sales.checkout(second)).isInstanceOf(RuntimeException.class);
    assertThat(orderCount()).isEqualTo(1);
    assertThat(balance(cooked)).isEqualByComparingTo("9.75");
    assertThat(balance(box)).isEqualByComparingTo("19");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM trabajos_impresion WHERE sucursal_id=?", Long.class, branch))
        .isEqualTo(1);
  }

  @Test
  void stalePriceAndInvalidDigitalPaymentDoNotCreateAnOrder() {
    var original = input(UUID.randomUUID(), 1, "50.00", "PARA_LLEVAR");
    jdbc.update(
        "UPDATE productos_sucursal SET precio_venta=26 WHERE sucursal_id=? AND producto_id=?",
        branch,
        product);
    assertThatThrownBy(() -> sales.checkout(original)).isInstanceOf(BusinessException.class);
    assertThat(orderCount()).isZero();
    assertThat(balance(cooked)).isEqualByComparingTo("10");
    jdbc.update(
        "UPDATE productos_sucursal SET precio_venta=25.10 WHERE sucursal_id=? AND producto_id=?",
        branch,
        product);
    assertThatThrownBy(
            () ->
                sales.checkout(
                    new Checkout(
                        original.operationId(),
                        original.branchId(),
                        original.turnId(),
                        original.modality(),
                        original.lines(),
                        Long.toString(qr),
                        "25.10",
                        null)))
        .isInstanceOf(BusinessException.class);
    assertThat(orderCount()).isZero();
  }

  @Test
  void blindClosureRequiresHumanLoginAndFreezesExpectedAmounts() throws Exception {
    sales.checkout(input(UUID.randomUUID(), 1, "50.00", "PARA_LLEVAR"));
    mvc.perform(get("/api/v1/cash/counter")).andExpect(status().isUnauthorized());
    var account = login(cashierName);
    var view =
        mvc.perform(get("/api/v1/cash/counter").session(account.session()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(view).doesNotContain("125.10", "100.00", "esperado", "expected", "sales", "total");
    var counts = new CounterCashAdapter.Counts("125.10", "0", "0", "0", "Conteo de prueba");
    mvc.perform(
            post("/api/v1/cash/counter/" + turn.id() + "/close")
                .session(account.session())
                .header("X-CSRF-TOKEN", account.token())
                .contentType("application/json")
                .content(json.writeValueAsString(counts)))
        .andExpect(status().isOk());
    assertThat(
            jdbc.queryForObject(
                "SELECT usuario_cerro_id FROM turnos_caja WHERE id=?", Long.class, turn.id()))
        .isEqualTo(cashier);
    assertThat(
            jdbc.queryForObject(
                "SELECT monto_esperado FROM arqueos_medios_pago WHERE turno_caja_id=? AND tipo_agrupacion='EFECTIVO'",
                BigDecimal.class,
                turn.id()))
        .isEqualByComparingTo("125.10");
    assertThat(
            cashAdapter
                .close(new CurrentAccess.Scope(cashier, branch, Set.of()), turn.id(), counts)
                .id())
        .isEqualTo(turn.id());
  }

  @Test
  void concurrentCloseAndSaleUseTheSameTurnLock() throws Exception {
    var results =
        parallel(
            () -> sales.checkout(input(UUID.randomUUID(), 1, "50.00", "PARA_LLEVAR")),
            () ->
                cashAdapter.close(
                    scope, turn.id(), new CounterCashAdapter.Counts("100", "0", "0", "0", null)));
    assertThat(results.get(1)).isInstanceOf(CounterCashAdapter.Closed.class);
    BigDecimal expected =
        jdbc.queryForObject(
            "SELECT monto_esperado FROM arqueos_medios_pago WHERE turno_caja_id=? AND tipo_agrupacion='EFECTIVO'",
            BigDecimal.class,
            turn.id());
    BigDecimal actual =
        jdbc.queryForObject(
            "SELECT monto_esperado FROM v_saldos_turno_medios WHERE turno_caja_id=? AND tipo_agrupacion='EFECTIVO'",
            BigDecimal.class,
            turn.id());
    assertThat(expected).isEqualByComparingTo(actual);
    assertThat(orderCount()).isBetween(0L, 1L);
  }

  @Test
  void printAttemptsKeepFrozenTicketAndNeverRepeatPayment() {
    var key = UUID.randomUUID();
    var first = sales.checkout(input(key, 1, "50.00", "PARA_LLEVAR"));
    jdbc.update("UPDATE productos SET nombre='Nombre nuevo' WHERE id=?", product);
    jdbc.update(
        "UPDATE productos_sucursal SET precio_venta=99 WHERE sucursal_id=? AND producto_id=?",
        branch,
        product);
    var printKey = UUID.randomUUID();
    assertThat(operations.requestPrint(key, printKey).copy()).isFalse();
    assertThat(operations.requestPrint(key, printKey).copy()).isFalse();
    var copy = operations.requestPrint(key, UUID.randomUUID());
    assertThat(copy.copy()).isTrue();
    assertThat(copy.lines()).isEqualTo(first.lines());
    assertThat(copy.total()).isEqualByComparingTo("25.10");
    assertThat(orderCount()).isEqualTo(1);
    assertThat(balance(cooked)).isEqualByComparingTo("9.75");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM trabajos_impresion WHERE sucursal_id=? AND estado='ENVIADO'",
                Long.class,
                branch))
        .isZero();
  }

  @Test
  void technicalAccountCannotLoginOrAppearInStaffAdministration() throws Exception {
    String username =
        jdbc.queryForObject(
            "SELECT usuario FROM usuarios WHERE id=?", String.class, turn.actorId());
    assertThat(identities.findByUsername(username)).isEmpty();
    var account = login(ownerName);
    var users =
        mvc.perform(get("/api/v1/admin/users").session(account.session()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(users).doesNotContain(username, "Mostrador sin identificación");
    mvc.perform(get("/api/v1/admin/users/" + turn.actorId()).session(account.session()))
        .andExpect(status().isNotFound());
  }

  @Test
  void publicPhotosAreLimitedToOfferedProductsAndHideIngredientPhotos() throws Exception {
    UUID image = UUID.randomUUID(), ingredientImage = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO catalogo_imagenes(id,contenido) VALUES(?,?),(?,?)",
        image,
        new byte[] {1},
        ingredientImage,
        new byte[] {2});
    jdbc.update("UPDATE productos SET imagen_url=? WHERE id=?", "/api/v1/photos/" + image, product);
    jdbc.update(
        "UPDATE insumos SET imagen_url=? WHERE id=?", "/api/v1/photos/" + ingredientImage, raw);
    mvc.perform(get("/api/v1/counter/" + branch + "/photos/" + image)).andExpect(status().isOk());
    mvc.perform(get("/api/v1/counter/" + other + "/photos/" + image))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/counter/" + branch + "/photos/" + ingredientImage))
        .andExpect(status().isNotFound());
    jdbc.update(
        "UPDATE productos_sucursal SET activo=false WHERE sucursal_id=? AND producto_id=?",
        branch,
        product);
    mvc.perform(get("/api/v1/counter/" + branch + "/photos/" + image))
        .andExpect(status().isNotFound());
  }

  @Test
  void malformedQuantitiesIdsAndForeignTurnAreRejectedBeforeWriting() throws Exception {
    var anonymous = anonymous();
    var command = input(UUID.randomUUID(), 1, "50.00", "PARA_LLEVAR");
    var payload = json.writeValueAsString(command);
    mvc.perform(
            post("/api/v1/counter/checkout")
                .session(anonymous.session())
                .header("X-CSRF-TOKEN", anonymous.token())
                .contentType("application/json")
                .content(payload.replace("\"quantity\":1", "\"quantity\":1.5")))
        .andExpect(status().isBadRequest());
    mvc.perform(
            post("/api/v1/counter/checkout")
                .session(anonymous.session())
                .header("X-CSRF-TOKEN", anonymous.token())
                .contentType("application/json")
                .content(
                    payload.replace(
                        "\"productId\":\"" + product + "\"", "\"productId\":" + product)))
        .andExpect(status().isBadRequest());
    var otherTurn = cash.open(other, BigDecimal.ZERO, UUID.randomUUID());
    assertThatThrownBy(
            () ->
                sales.checkout(
                    new Checkout(
                        command.operationId(),
                        command.branchId(),
                        Long.toString(otherTurn.id()),
                        command.modality(),
                        command.lines(),
                        command.paymentMethodId(),
                        command.received(),
                        null)))
        .isInstanceOf(BusinessException.class);
    assertThat(orderCount()).isZero();
  }

  @Test
  void ownerReportUsesConfirmedSalesAndBoliviaBusinessDate() throws Exception {
    sales.checkout(input(UUID.randomUUID(), 2, "100.00", "SALON"));
    var account = login(ownerName);
    var response =
        mvc.perform(get("/api/v1/reports/counter/" + branch).session(account.session()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    var report = json.readTree(response);
    assertThat(report.get("sales").asText()).isEqualTo("1");
    assertThat(new BigDecimal(report.get("total").asText())).isEqualByComparingTo("50.20");
    assertThat(new BigDecimal(report.get("products").get(0).get("quantity").asText()))
        .isEqualByComparingTo("2");
    assertThat(report.get("date").asText())
        .isEqualTo(java.time.LocalDate.now(java.time.ZoneId.of("America/La_Paz")).toString());
  }

  Checkout mixed(UUID key, String cashAmount, String received, String qrAmount, String reference) {
    var base = input(key, 1, received, "PARA_LLEVAR");
    return new Checkout(
        base.operationId(),
        base.branchId(),
        base.turnId(),
        base.modality(),
        base.lines(),
        null,
        null,
        null,
        List.of(
            new Allocation(Long.toString(method), cashAmount, received, null),
            new Allocation(Long.toString(qr), qrAmount, qrAmount, reference)));
  }

  long option(String name, String kind, String group, Long ingredient, String quantity) {
    return options
        .save(
            scope,
            product,
            null,
            new com.spiedopos.catalog.domain.ProductOptions.Input(
                name, kind, group, ingredient == null ? null : ingredient.toString(), quantity))
        .options()
        .stream()
        .filter(o -> o.active() && o.name().equals(name))
        .findFirst()
        .orElseThrow()
        .id();
  }

  Checkout withOptions(String... ids) {
    var base = input(UUID.randomUUID(), 1, "50.00", "PARA_LLEVAR");
    return new Checkout(
        base.operationId(),
        base.branchId(),
        base.turnId(),
        base.modality(),
        List.of(
            new SaleLine(
                Long.toString(product),
                1,
                "25.10",
                Long.toString(recipe),
                UUID.randomUUID().toString(),
                List.of(ids))),
        base.paymentMethodId(),
        base.received(),
        null);
  }

  @Test
  void mixedPaymentIsAtomicIdempotentAndClosesEachMethodSeparately() throws Exception {
    // Bs 85 = efectivo 50 + QR 35; el cliente entrega Bs 100 en efectivo.
    jdbc.update(
        "UPDATE productos_sucursal SET precio_venta=85 WHERE sucursal_id=? AND producto_id=?",
        branch,
        product);
    var base = mixed(UUID.randomUUID(), "50.00", "100.00", "35.00", "QR-" + suffix);
    var command =
        new Checkout(
            base.operationId(),
            base.branchId(),
            base.turnId(),
            base.modality(),
            List.of(new SaleLine(Long.toString(product), 1, "85.00", Long.toString(recipe))),
            null,
            null,
            null,
            base.payments());
    var results = parallel(() -> sales.checkout(command), () -> sales.checkout(command));
    assertThat(results).allMatch(Receipt.class::isInstance);
    var receipt = (Receipt) results.getFirst();
    assertThat(((Receipt) results.getLast()).orderId()).isEqualTo(receipt.orderId());
    assertThat(receipt.change()).isEqualByComparingTo("50");
    assertThat(receipt.received()).isEqualByComparingTo("100");
    assertThat(receipt.payments()).hasSize(2);
    assertThat(orderCount()).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM orden_pagos WHERE sucursal_id=?", Long.class, branch))
        .isEqualTo(2);
    assertThat(balance(cooked)).isEqualByComparingTo("9.75");
    cashAdapter.close(
        new CurrentAccess.Scope(cashier, branch, Set.of()),
        turn.id(),
        new CounterCashAdapter.Counts("150", "35", "0", "0", null));
    assertThat(
            jdbc.queryForObject(
                "SELECT monto_esperado FROM arqueos_medios_pago WHERE turno_caja_id=? AND tipo_agrupacion='EFECTIVO'",
                BigDecimal.class,
                turn.id()))
        .isEqualByComparingTo("150");
    assertThat(
            jdbc.queryForObject(
                "SELECT monto_esperado FROM arqueos_medios_pago WHERE turno_caja_id=? AND tipo_agrupacion='QR'",
                BigDecimal.class,
                turn.id()))
        .isEqualByComparingTo("35");
    assertThat(sales.checkout(command).orderId()).isEqualTo(receipt.orderId());
  }

  @Test
  void failureInSecondMixedPaymentRollsBackCashStockAndTicket() {
    var first = mixed(UUID.randomUUID(), "10.00", "20.00", "15.10", "QR-" + suffix);
    sales.checkout(first);
    assertThatThrownBy(
            () ->
                sales.checkout(mixed(UUID.randomUUID(), "10.00", "20.00", "15.10", "QR-" + suffix)))
        .isInstanceOf(RuntimeException.class);
    assertThat(orderCount()).isEqualTo(1);
    assertThat(balance(cooked)).isEqualByComparingTo("9.75");
    assertThat(balance(box)).isEqualByComparingTo("19");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM orden_pagos WHERE sucursal_id=?", Long.class, branch))
        .isEqualTo(2);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM trabajos_impresion WHERE sucursal_id=?", Long.class, branch))
        .isEqualTo(1);
  }

  @Test
  void invalidSplitAndDigitalChangeAreRejectedBeforeConsuming() {
    assertThatThrownBy(
            () -> sales.checkout(mixed(UUID.randomUUID(), "10", "10", "15", "Q-" + suffix)))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(
            () -> sales.checkout(mixed(UUID.randomUUID(), "10", "5", "15.10", "Q-" + suffix)))
        .isInstanceOf(BusinessException.class);
    var base = input(UUID.randomUUID(), 1, "50", "SALON");
    var digital =
        new Checkout(
            base.operationId(),
            base.branchId(),
            base.turnId(),
            base.modality(),
            base.lines(),
            null,
            null,
            null,
            List.of(new Allocation(Long.toString(qr), "25.10", "50", "Q-" + suffix)));
    assertThatThrownBy(() -> sales.checkout(digital)).isInstanceOf(BusinessException.class);
    assertThat(orderCount()).isZero();
    assertThat(balance(cooked)).isEqualByComparingTo("10");
  }

  @Test
  void preferencesKeepHistoricalNamesAndAllowDifferentCutsPerLineWithoutSurcharge()
      throws Exception {
    long breast = option("Pechuga", "PREFERENCIA", "CORTE", null, null);
    long leg = option("Pierna", "PREFERENCIA", "CORTE", null, null);
    var one = withOptions(Long.toString(breast));
    var two = withOptions(Long.toString(leg));
    var command =
        new Checkout(
            one.operationId(),
            one.branchId(),
            one.turnId(),
            one.modality(),
            List.of(one.lines().getFirst(), two.lines().getFirst()),
            one.paymentMethodId(),
            "100.00",
            null);
    var receipt = sales.checkout(command);
    assertThat(receipt.total()).isEqualByComparingTo("50.20");
    assertThat(receipt.lines().stream().flatMap(l -> l.options().stream()).map(Option::name))
        .containsExactly("Pechuga", "Pierna");
    assertThat(balance(cooked)).isEqualByComparingTo("9.50");
    options.save(
        scope,
        product,
        breast,
        new com.spiedopos.catalog.domain.ProductOptions.Input(
            "Pechuga nueva", "PREFERENCIA", "CORTE", null, null));
    assertThat(
            operations
                .find(UUID.fromString(one.operationId()))
                .lines()
                .getFirst()
                .options()
                .getFirst()
                .name())
        .isEqualTo("Pechuga");
    assertThat(sales.checkout(command).orderId()).isEqualTo(receipt.orderId());
    assertThatThrownBy(() -> sales.checkout(withOptions(Long.toString(breast))))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  void incompatibleOrForeignPreferencesNeverConsumeStock() {
    long breast = option("Pechuga", "PREFERENCIA", "CORTE", null, null);
    long leg = option("Pierna", "PREFERENCIA", "CORTE", null, null);
    assertThatThrownBy(() -> sales.checkout(withOptions(Long.toString(breast), Long.toString(leg))))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> sales.checkout(withOptions("9223372036854775807")))
        .isInstanceOf(BusinessException.class);
    assertThat(orderCount()).isZero();
    assertThat(balance(cooked)).isEqualByComparingTo("10");
  }

  @Test
  void omittingAndAddingIngredientsUsesFrozenV3ConsumptionExactlyOnce() {
    long omit = option("Sin guarnición", "OMITIR", null, potato, null);
    long extra = option("Guarnición extra", "EXTRA", null, potato, "0.02");
    var command = withOptions(Long.toString(omit), Long.toString(extra));
    var receipt = sales.checkout(command);
    assertThat(receipt.total()).isEqualByComparingTo("25.10");
    assertThat(balance(potato)).isEqualByComparingTo("9.98");
    assertThat(balance(cooked)).isEqualByComparingTo("9.75");
    assertThat(balance(box)).isEqualByComparingTo("19");
    assertThat(sales.checkout(command).orderId()).isEqualTo(receipt.orderId());
    assertThat(balance(potato)).isEqualByComparingTo("9.98");
  }

  @Test
  void missingExtraStockRollsBackWholeSale() {
    long extra = option("Guarnición extra", "EXTRA", null, potato, "11");
    assertThatThrownBy(() -> sales.checkout(withOptions(Long.toString(extra))))
        .isInstanceOf(RuntimeException.class);
    assertThat(orderCount()).isZero();
    assertThat(balance(potato)).isEqualByComparingTo("10");
    assertThat(balance(cooked)).isEqualByComparingTo("10");
  }

  @Test
  void inventoryChoicesCanLoadBeyondFirstPageWithoutCostsAndRequireExistingPermissions()
      throws Exception {
    String prefix = "Selector-" + UUID.randomUUID().toString().substring(0, 8) + "-";
    jdbc.update(
        "INSERT INTO insumos(categoria_id,unidad_medida_id,codigo,nombre,naturaleza) SELECT i.categoria_id,i.unidad_medida_id,?||n,?||lpad(n::text,3,'0'),'CRUDO' FROM insumos i CROSS JOIN generate_series(1,105) n WHERE i.id=?",
        prefix,
        prefix,
        potato);
    var account = login(ownerName);
    String url = "/api/v1/stock/" + branch + "/actions/ingredients";
    var first =
        mvc.perform(get(url).session(account.session()).param("q", prefix))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(100))
            .andExpect(jsonPath("$[0].averageCost").doesNotExist())
            .andReturn();
    var second =
        mvc.perform(get(url).session(account.session()).param("q", prefix).param("page", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(5))
            .andReturn();
    assertThat(json.readTree(first.getResponse().getContentAsString()).get(99).get("id").asText())
        .isNotEqualTo(
            json.readTree(second.getResponse().getContentAsString()).get(0).get("id").asText());
    mvc.perform(get(url).session(account.session()).param("q", prefix).param("page", "2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
    mvc.perform(get(url).session(account.session()).param("page", "-1"))
        .andExpect(status().isBadRequest());
    mvc.perform(get(url).session(account.session()).param("size", "101"))
        .andExpect(status().isBadRequest());
    mvc.perform(get(url)).andExpect(status().isUnauthorized());
    var cash = login(cashierName);
    mvc.perform(get(url).session(cash.session())).andExpect(status().isForbidden());
  }

  @Test
  void retiredKitchenRoutesAreUnavailableAndCheckoutKeepsPreferencesAndConsumption()
      throws Exception {
    long breast = option("Pechuga", "PREFERENCIA", "CORTE", null, null);
    var receipt = sales.checkout(withOptions(Long.toString(breast)));
    var url = "/api/v1/kitchen/" + branch;
    mvc.perform(get(url)).andExpect(status().isUnauthorized());
    var ownerSession = login(ownerName);
    mvc.perform(get(url).session(ownerSession.session())).andExpect(status().isForbidden());
    mvc.perform(
            post(url + "/" + receipt.orderId() + "/state")
                .session(ownerSession.session())
                .header("X-CSRF-TOKEN", ownerSession.token())
                .contentType("application/json")
                .content("{\"state\":\"ENTREGADO\",\"revision\":\"0\"}"))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/workspace").session(ownerSession.session()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tasks[?(@.key == 'kitchen')]").isEmpty());
    assertThat(
            jdbc.queryForObject(
                "SELECT notas_especiales FROM orden_detalles WHERE orden_id=?",
                String.class,
                receipt.orderId()))
        .contains("Pechuga");
    assertThat(balance(cooked)).isEqualByComparingTo("9.75");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM orden_consumos WHERE orden_detalle_id IN (SELECT id FROM orden_detalles WHERE orden_id=?)",
                Long.class,
                receipt.orderId()))
        .isEqualTo(3);
  }

  @Test
  void preferenceAdministrationRequiresOwnerPermissionAndCsrf() throws Exception {
    var url = "/api/v1/catalog/" + branch + "/products/" + product + "/options";
    mvc.perform(get(url)).andExpect(status().isUnauthorized());
    var account = login(cashierName);
    mvc.perform(get(url).session(account.session())).andExpect(status().isForbidden());
    account = login(ownerName);
    mvc.perform(
            post(url)
                .session(account.session())
                .contentType("application/json")
                .content(
                    "{\"name\":\"Pechuga\",\"kind\":\"PREFERENCIA\",\"exclusiveGroup\":\"CORTE\"}"))
        .andExpect(status().isForbidden());
    mvc.perform(
            post(url)
                .session(account.session())
                .header("X-CSRF-TOKEN", account.token())
                .contentType("application/json")
                .content(
                    "{\"name\":\"Pechuga\",\"kind\":\"PREFERENCIA\",\"exclusiveGroup\":\"CORTE\"}"))
        .andExpect(status().isOk());
  }

  @Test
  void olderPendingRequestsAndFrozenTicketsRemainReadable() throws Exception {
    var command = input(UUID.randomUUID(), 1, "50.00", "PARA_LLEVAR");
    var oldRequest = (com.fasterxml.jackson.databind.node.ObjectNode) json.valueToTree(command);
    oldRequest.remove("payments");
    for (var line : oldRequest.withArray("lines")) {
      ((com.fasterxml.jackson.databind.node.ObjectNode) line)
          .remove(List.of("lineId", "optionIds"));
    }
    assertThat(
            com.spiedopos.sales.application.counter.CounterRules.fingerprint(
                json.treeToValue(oldRequest, Checkout.class)))
        .isEqualTo(com.spiedopos.sales.application.counter.CounterRules.fingerprint(command));
    var receipt = sales.checkout(command);
    var oldTicket = (com.fasterxml.jackson.databind.node.ObjectNode) json.valueToTree(receipt);
    oldTicket.remove("payments");
    for (var line : oldTicket.withArray("lines")) {
      ((com.fasterxml.jackson.databind.node.ObjectNode) line).remove(List.of("lineId", "options"));
    }
    var restored = json.treeToValue(oldTicket, Receipt.class);
    assertThat(restored.payments()).isEmpty();
    assertThat(restored.lines().getFirst().options()).isEmpty();
    assertThat(restored.total()).isEqualByComparingTo(receipt.total());
  }

  @Test
  void pausedExtraIngredientCannotBeSoldThroughAStalePreference() {
    long cat =
        jdbc.queryForObject("SELECT categoria_id FROM insumos WHERE id=?", Long.class, potato);
    long unit =
        jdbc.queryForObject("SELECT unidad_medida_id FROM insumos WHERE id=?", Long.class, potato);
    long chili = ingredient(cat, unit, "Aji", "CRUDO");
    opening(chili, "1", "5");
    long extra = option("Aji extra", "EXTRA", null, chili, "0.02");
    jdbc.update("UPDATE insumos SET activo=false WHERE id=?", chili);
    assertThatThrownBy(() -> sales.checkout(withOptions(Long.toString(extra))))
        .isInstanceOf(BusinessException.class);
    assertThat(orderCount()).isZero();
    assertThat(balance(chili)).isEqualByComparingTo("1");
    assertThat(balance(cooked)).isEqualByComparingTo("10");
  }

  @Test
  void unusedPurchasePresentationCanBeRemovedButBaseAndUsedOnesAreProtected() throws Exception {
    var account = login(ownerName);
    String base = "/api/v1/ingredients/" + branch + "/" + potato + "/presentations/";
    long unused = presentation(potato, "Presentación sin uso", "12");
    mvc.perform(
            delete(base + unused)
                .session(account.session())
                .header("X-CSRF-TOKEN", account.token()))
        .andExpect(status().isNoContent());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM insumo_presentaciones WHERE id=?", Long.class, unused))
        .isZero();
    long unit =
        jdbc.queryForObject(
            "SELECT ip.id FROM insumo_presentaciones ip JOIN insumos i ON i.id=ip.insumo_id WHERE ip.insumo_id=? AND ip.unidad_compra_id=i.unidad_medida_id AND ip.factor_a_unidad_base=1 ORDER BY ip.id LIMIT 1",
            Long.class,
            potato);
    mvc.perform(
            delete(base + unit).session(account.session()).header("X-CSRF-TOKEN", account.token()))
        .andExpect(status().isConflict());
    long used = presentation(potato, "Presentación con compra", "10");
    purchases.receive(scope, purchase(UUID.randomUUID(), potato, used, "10", "1", "30"));
    mvc.perform(
            delete(base + used).session(account.session()).header("X-CSRF-TOKEN", account.token()))
        .andExpect(status().isConflict());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM compra_detalles WHERE presentacion_id=?", Long.class, used))
        .isEqualTo(1);
    var cashAccount = login(cashierName);
    mvc.perform(
            delete(base + used)
                .session(cashAccount.session())
                .header("X-CSRF-TOKEN", cashAccount.token()))
        .andExpect(status().isForbidden());
    mvc.perform(delete(base + used).session(account.session())).andExpect(status().isForbidden());
  }

  long presentation(long ingredient, String name, String factor) {
    return jdbc.queryForObject(
        "INSERT INTO insumo_presentaciones(insumo_id,nombre,unidad_compra_id,factor_a_unidad_base) SELECT ?,?,unidad_medida_id,? FROM insumos WHERE id=? RETURNING id",
        Long.class,
        ingredient,
        name,
        new BigDecimal(factor),
        ingredient);
  }

  @Test
  void purchasesNeedNoSupplierAndItsFormerApiIsUnavailable() throws Exception {
    var account = login(ownerName);
    long pack = presentation(potato, "Unidad sin proveedor", "1");
    var command = purchase(UUID.randomUUID(), potato, pack, "1", "10", "3");
    BigDecimal previous = balance(potato);
    long previousSuppliers = jdbc.queryForObject("SELECT count(*) FROM proveedores", Long.class);
    String url = "/api/v1/purchasing/" + branch;
    var response =
        mvc.perform(
                post(url)
                    .session(account.session())
                    .header("X-CSRF-TOKEN", account.token())
                    .contentType("application/json")
                    .content(json.writeValueAsString(command)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    var receipt = json.readTree(response);
    long id = Long.parseLong(receipt.get("id").asText());
    assertThat(receipt.has("supplier")).isFalse();
    assertThat(receipt.has("supplierId")).isFalse();
    assertThat(
            jdbc.queryForObject(
                "SELECT proveedor_id IS NULL FROM compras WHERE id=?", Boolean.class, id))
        .isTrue();
    assertThat(jdbc.queryForObject("SELECT count(*) FROM proveedores", Long.class))
        .isEqualTo(previousSuppliers);
    assertThat(balance(potato)).isEqualByComparingTo(previous.add(new BigDecimal("10")));
    mvc.perform(get(url + "/suppliers").session(account.session()))
        .andExpect(status().isNotFound());
    mvc.perform(
            post(url + "/suppliers")
                .session(account.session())
                .header("X-CSRF-TOKEN", account.token())
                .contentType("application/json")
                .content("{\"name\":\"No crear\"}"))
        .andExpect(status().isNotFound());
    assertThat(jdbc.queryForObject("SELECT count(*) FROM proveedores", Long.class))
        .isEqualTo(previousSuppliers);
    var retry = purchases.receive(scope, command);
    assertThat(retry.id()).isEqualTo(id);
    assertThat(balance(potato)).isEqualByComparingTo(previous.add(new BigDecimal("10")));
  }

  @Test
  void purchaseWithoutSupplierKeepsPaymentsReturnsAndRefundsCoordinated() {
    long pack = presentation(potato, "Compra sin ficha", "1");
    BigDecimal previous = balance(potato);
    var receipt =
        purchases.receive(scope, purchase(UUID.randomUUID(), potato, pack, "1", "10", "3"));
    assertThat(administrativePayments.payables(scope, 0).items())
        .anyMatch(p -> p.id() == receipt.id() && p.name().equals("Compra #" + receipt.id()));
    administrativePayments.act(scope, paymentCommand("PURCHASE", receipt.id(), "30", "BANCO"));
    long line = receipt.lines().getFirst().id();
    purchaseCorrections.correct(
        scope,
        receipt.id(),
        new com.spiedopos.purchasing.infrastructure.receiving.PurchaseCorrectionStore.Input(
            UUID.randomUUID().toString(),
            "DEVOLUCION",
            Long.toString(line),
            "2",
            null,
            null,
            "Dos unidades devueltas",
            null));
    assertThat(purchaseCorrections.detail(scope, receipt.id()).credit()).isEqualByComparingTo("6");
    paymentCorrections.act(
        scope,
        new com.spiedopos.payments.infrastructure.counter.PaymentCorrectionStore.Input(
            UUID.randomUUID().toString(),
            "REFUND",
            Long.toString(receipt.id()),
            "6",
            "BANCO",
            "Dinero recuperado",
            "REINTEGRO-" + UUID.randomUUID()));
    assertThat(purchaseCorrections.detail(scope, receipt.id()).credit()).isEqualByComparingTo("0");
    assertThat(balance(potato)).isEqualByComparingTo(previous.add(new BigDecimal("8")));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM pagos_administrativos WHERE compra_id=?",
                Long.class,
                receipt.id()))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM reintegros_proveedor WHERE compra_id=?",
                Long.class,
                receipt.id()))
        .isEqualTo(1);
  }

  @Test
  void historicalPurchasesRemainReadableWithoutExposingSupplierManagement() throws Exception {
    long vendor =
        jdbc.queryForObject(
            "INSERT INTO proveedores(razon_social) VALUES(?) RETURNING id",
            Long.class,
            "Referencia histórica " + suffix);
    long pack = presentation(potato, "Unidad histórica", "1");
    long id =
        jdbc.queryForObject(
            "INSERT INTO compras(sucursal_id,proveedor_id,usuario_id,documento_proveedor,fecha_documento) VALUES(?,?,?,?,CURRENT_DATE) RETURNING id",
            Long.class,
            branch,
            vendor,
            owner,
            "ANT-" + UUID.randomUUID());
    jdbc.update(
        "INSERT INTO compra_detalles(compra_id,sucursal_id,insumo_id,presentacion_id,presentacion_nombre,cantidad_compra,factor_a_unidad_base,precio_unitario_compra) VALUES(?,?,?,?,?,2,1,3)",
        id,
        branch,
        potato,
        pack,
        "Unidad histórica");
    jdbc.update("UPDATE compras SET estado='RECIBIDA' WHERE id=?", id);
    var account = login(ownerName);
    String result =
        mvc.perform(get("/api/v1/purchasing/" + branch + "/" + id).session(account.session()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(result).doesNotContain("supplier", "Referencia histórica");
    assertThat(purchaseStore.get(scope, id).total()).isEqualByComparingTo("6");
    assertThat(
            jdbc.queryForObject(
                "SELECT proveedor_nombre_aplicado FROM compras WHERE id=?", String.class, id))
        .isEqualTo("Referencia histórica " + suffix);
    assertThatThrownBy(() -> jdbc.update("UPDATE compras SET proveedor_id=NULL WHERE id=?", id))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
  }

  com.spiedopos.purchasing.domain.PurchaseData.Input purchase(
      UUID key, long ingredient, long presentation, String factor, String quantity, String price) {
    return new com.spiedopos.purchasing.domain.PurchaseData.Input(
        key.toString(),
        "REC-" + key,
        java.time.LocalDate.now(java.time.ZoneId.of("America/La_Paz")),
        null,
        List.of(
            new com.spiedopos.purchasing.domain.PurchaseData.LineInput(
                Long.toString(ingredient), Long.toString(presentation), quantity, price, factor)));
  }

  @Test
  void receivingPurchasesConvertsUnitsAndComputesWeightedCostOnlyOnce() throws Exception {
    long pack = presentation(potato, "Saco", "10");
    var command = purchase(UUID.randomUUID(), potato, pack, "10", "2", "30");
    var result =
        parallel(() -> purchases.receive(scope, command), () -> purchases.receive(scope, command));
    assertThat(result)
        .allMatch(com.spiedopos.purchasing.domain.PurchaseData.Receipt.class::isInstance);
    assertThat(balance(potato)).isEqualByComparingTo("30");
    assertThat(
            jdbc.queryForObject(
                "SELECT costo_unitario_promedio FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=?",
                BigDecimal.class,
                branch,
                potato))
        .isEqualByComparingTo("3.333333");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM movimientos_inventario WHERE sucursal_id=? AND tipo_movimiento='COMPRA_PROVEEDOR'",
                Long.class,
                branch))
        .isEqualTo(1);
    var receipt = purchaseStore.operation(scope, command.operationId());
    assertThat(receipt.total()).isEqualByComparingTo("60");
    assertThat(receipt.lines().getFirst().baseQuantity()).isEqualByComparingTo("20");
    jdbc.update(
        "UPDATE insumo_presentaciones SET factor_a_unidad_base=20,nombre='Saco nuevo' WHERE id=?",
        pack);
    var history = purchaseStore.get(scope, receipt.id());
    assertThat(
            jdbc.queryForObject(
                "SELECT proveedor_id IS NULL FROM compras WHERE id=?", Boolean.class, receipt.id()))
        .isTrue();
    assertThat(history.lines().getFirst().presentation()).isEqualTo("Saco");
    assertThat(history.lines().getFirst().factor()).isEqualByComparingTo("10");
  }

  @Test
  void duplicateLocalDocumentOrChangedFactorCannotReceiveAgain() {
    long pack = presentation(potato, "Saco", "10");
    var first = purchase(UUID.randomUUID(), potato, pack, "10", "1", "30");
    purchases.receive(scope, first);
    var next =
        new com.spiedopos.purchasing.domain.PurchaseData.Input(
            UUID.randomUUID().toString(), first.document(), first.date(), null, first.lines());
    assertThatThrownBy(() -> purchases.receive(scope, next)).isInstanceOf(BusinessException.class);
    jdbc.update("UPDATE insumo_presentaciones SET factor_a_unidad_base=20 WHERE id=?", pack);
    assertThatThrownBy(
            () ->
                purchases.receive(
                    scope, purchase(UUID.randomUUID(), potato, pack, "10", "1", "30")))
        .isInstanceOf(BusinessException.class);
    assertThat(balance(potato)).isEqualByComparingTo("20");
    assertThatThrownBy(
            () -> purchases.receive(new CurrentAccess.Scope(cashier, branch, Set.of()), first))
        .isInstanceOf(com.spiedopos.identity.application.AccessDenied.class);
    assertThatThrownBy(
            () ->
                purchaseStore.get(
                    new CurrentAccess.Scope(owner, other, Set.of()),
                    purchaseStore.operation(scope, first.operationId()).id()))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  void purchaseFailureInLaterLineLeavesNoPartialStockOrDocument() {
    long pack = presentation(potato, "Saco", "10");
    long cookedPack =
        jdbc.queryForObject(
            "SELECT id FROM insumo_presentaciones WHERE insumo_id=? LIMIT 1", Long.class, cooked);
    var original = purchase(UUID.randomUUID(), potato, pack, "10", "1", "30");
    var lines = new ArrayList<>(original.lines());
    lines.add(
        new com.spiedopos.purchasing.domain.PurchaseData.LineInput(
            Long.toString(cooked), Long.toString(cookedPack), "1", "50", "2"));
    var invalid =
        new com.spiedopos.purchasing.domain.PurchaseData.Input(
            original.operationId(), original.document(), original.date(), null, lines);
    assertThatThrownBy(() -> purchases.receive(scope, invalid))
        .isInstanceOf(BusinessException.class);
    assertThat(balance(potato)).isEqualByComparingTo("10");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM compras WHERE sucursal_id=?", Long.class, branch))
        .isZero();
  }

  @Test
  void packagedBeverageIsPurchasedThenSoldWithoutManualRecipeAndWithoutConsumingFood()
      throws Exception {
    long category =
        jdbc.queryForObject("SELECT categoria_id FROM insumos WHERE id=?", Long.class, raw);
    long unit =
        jdbc.queryForObject("SELECT unidad_medida_id FROM insumos WHERE id=?", Long.class, raw);
    long bottle = ingredient(category, unit, "Coca-Cola botella", "BEBIDA");
    long pack = presentation(bottle, "Caja de doce", "12");
    purchases.receive(scope, purchase(UUID.randomUUID(), bottle, pack, "12", "2", "60"));
    var ownerSession = login(ownerName);
    var current =
        json.readTree(
            mvc.perform(
                    get("/api/v1/catalog/" + branch + "/products/" + product)
                        .session(ownerSession.session()))
                .andReturn()
                .getResponse()
                .getContentAsString());
    var setup =
        Map.of(
            "mode",
            "DIRECTA",
            "ingredientId",
            Long.toString(bottle),
            "quantity",
            "1",
            "revision",
            current.get("revision").asText(),
            "publishedRecipeId",
            current.get("publishedRecipeId").asText());
    String response =
        mvc.perform(
                put("/api/v1/catalog/" + branch + "/products/" + product + "/sale-setup")
                    .session(ownerSession.session())
                    .header("X-CSRF-TOKEN", ownerSession.token())
                    .contentType("application/json")
                    .content(json.writeValueAsString(setup)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    var configured = json.readTree(response);
    assertThat(configured.get("saleMode").asText()).isEqualTo("DIRECTA");
    long directRecipe = Long.parseLong(configured.get("publishedRecipeId").asText());
    var sale =
        new Checkout(
            UUID.randomUUID().toString(),
            Long.toString(branch),
            Long.toString(turn.id()),
            "PARA_LLEVAR",
            List.of(new SaleLine(Long.toString(product), 2, "25.10", Long.toString(directRecipe))),
            Long.toString(method),
            "100",
            null);
    sales.checkout(sale);
    sales.checkout(sale);
    assertThat(balance(bottle)).isEqualByComparingTo("22");
    assertThat(balance(potato)).isEqualByComparingTo("10");
    assertThat(balance(cooked)).isEqualByComparingTo("10");
    mvc.perform(
            post("/api/v1/catalog/" + branch + "/products/" + product + "/recipes")
                .session(ownerSession.session())
                .header("X-CSRF-TOKEN", ownerSession.token())
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void platesCanConsumeExactlyTwoPotatoesCountedByUnit() {
    long category =
        jdbc.queryForObject("SELECT categoria_id FROM insumos WHERE id=?", Long.class, raw);
    long unit =
        jdbc.queryForObject("SELECT unidad_medida_id FROM insumos WHERE id=?", Long.class, raw);
    long potatoes = ingredient(category, unit, "Papa por unidad", "CRUDO");
    long pack = presentation(potatoes, "Bolsa de cincuenta", "50");
    purchases.receive(scope, purchase(UUID.randomUUID(), potatoes, pack, "50", "1", "100"));
    jdbc.update("UPDATE recetas SET estado='RETIRADA' WHERE id=?", recipe);
    long next =
        jdbc.queryForObject(
            "INSERT INTO recetas(producto_id,version) VALUES(?,2) RETURNING id",
            Long.class,
            product);
    jdbc.update(
        "INSERT INTO recetas_escandallo(receta_id,insumo_id,cantidad_neta,aplica_modalidad) VALUES(?,?,2,'TODAS'),(?,?,0.25,'TODAS')",
        next,
        potatoes,
        next,
        cooked);
    jdbc.update("UPDATE recetas SET estado='PUBLICADA' WHERE id=?", next);
    var sale =
        new Checkout(
            UUID.randomUUID().toString(),
            Long.toString(branch),
            Long.toString(turn.id()),
            "SALON",
            List.of(new SaleLine(Long.toString(product), 3, "25.10", Long.toString(next))),
            Long.toString(method),
            "100",
            null);
    sales.checkout(sale);
    assertThat(balance(potatoes)).isEqualByComparingTo("44");
    assertThat(balance(cooked)).isEqualByComparingTo("9.25");
  }

  @Test
  void purchaseAndInventoryHistoryEndpointsEnforcePermissionsAndCsrf() throws Exception {
    String url = "/api/v1/purchasing/" + branch;
    mvc.perform(get(url)).andExpect(status().isUnauthorized());
    var account = login(cashierName);
    mvc.perform(get(url).session(account.session())).andExpect(status().isForbidden());
    mvc.perform(
            get("/api/v1/stock/" + branch + "/" + potato + "/movements").session(account.session()))
        .andExpect(status().isForbidden());
    account = login(ownerName);
    mvc.perform(
            post(url + "/suppliers")
                .session(account.session())
                .contentType("application/json")
                .content("{\"name\":\"Proveedor de prueba\"}"))
        .andExpect(status().isForbidden());
    mvc.perform(get(url).session(account.session())).andExpect(status().isOk());
    mvc.perform(get("/api/v1/purchasing/" + other).session(account.session()))
        .andExpect(status().isForbidden());
    var history =
        mvc.perform(
                get("/api/v1/stock/" + branch + "/" + potato + "/movements")
                    .session(account.session()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(history).contains("APERTURA");
  }

  @Test
  void concurrentDifferentPurchasesCreateOneBalanceWithTheCorrectAverage() throws Exception {
    long category =
        jdbc.queryForObject("SELECT categoria_id FROM insumos WHERE id=?", Long.class, raw);
    long unit =
        jdbc.queryForObject("SELECT unidad_medida_id FROM insumos WHERE id=?", Long.class, raw);
    long bottle = ingredient(category, unit, "Botella concurrente", "BEBIDA");
    long pack = presentation(bottle, "Caja de doce", "12");
    long base =
        jdbc.queryForObject(
            "SELECT id FROM insumo_presentaciones WHERE insumo_id=? AND factor_a_unidad_base=1 LIMIT 1",
            Long.class,
            bottle);
    var first = purchase(UUID.randomUUID(), bottle, pack, "12", "1", "60");
    var second = purchase(UUID.randomUUID(), bottle, base, "1", "6", "6");
    assertThat(
            parallel(() -> purchases.receive(scope, first), () -> purchases.receive(scope, second)))
        .allMatch(com.spiedopos.purchasing.domain.PurchaseData.Receipt.class::isInstance);
    assertThat(balance(bottle)).isEqualByComparingTo("18");
    assertThat(
            jdbc.queryForObject(
                "SELECT costo_unitario_promedio FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=?",
                BigDecimal.class,
                branch,
                bottle))
        .isEqualByComparingTo("5.333333");
  }

  @Test
  void inventoryDoesNotExposeCostsToManagersWithoutFinancialPermission() throws Exception {
    String manager = "gerente-" + suffix;
    user(manager, encoder.encode(password), "GERENTE");
    var account = login(manager);
    var stockResponse =
        json.readTree(
            mvc.perform(get("/api/v1/stock/" + branch).session(account.session()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    for (var item : stockResponse.get("items"))
      assertThat(item.get("averageCost").isNull()).isTrue();
    var historyResponse =
        json.readTree(
            mvc.perform(
                    get("/api/v1/stock/" + branch + "/" + potato + "/movements")
                        .session(account.session()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    for (var item : historyResponse.get("items"))
      assertThat(item.get("unitCost").isNull()).isTrue();
  }

  private com.spiedopos.platform.api.ReportPeriod todayPeriod() {
    var day = java.time.LocalDate.now(com.spiedopos.platform.api.ReportPeriod.ZONE).toString();
    return com.spiedopos.platform.api.ReportPeriod.parse(day, day);
  }

  private com.spiedopos.expenses.infrastructure.recording.ExpenseStore.Input expense(
      UUID key, String amount, String mode) {
    long category =
        jdbc.queryForObject("SELECT id FROM categorias_gasto WHERE codigo='SERVICIOS'", Long.class);
    return new com.spiedopos.expenses.infrastructure.recording.ExpenseStore.Input(
        key.toString(),
        Long.toString(category),
        todayPeriod().from().toString(),
        "Servicio de prueba",
        amount,
        mode,
        null);
  }

  @Test
  void
      dashboardConnectsMixedSalesHistoricalCostsPurchasesExpensesAndClosedCashWithoutDuplicatingMoney() {
    var key = UUID.randomUUID();
    var sale =
        new Checkout(
            key.toString(),
            Long.toString(branch),
            Long.toString(turn.id()),
            "PARA_LLEVAR",
            List.of(new SaleLine(Long.toString(product), 2, "25.10", Long.toString(recipe))),
            null,
            null,
            null,
            List.of(
                new Allocation(Long.toString(method), "25.10", "50.00", null),
                new Allocation(Long.toString(qr), "25.10", "25.10", "QR-" + suffix)));
    sales.checkout(sale);
    sales.checkout(sale);
    expenses.create(scope, expense(UUID.randomUUID(), "7.50", "BANCO"));
    expenses.create(scope, expense(UUID.randomUUID(), "2.50", "CAJA"));
    long pack =
        jdbc.queryForObject(
            "SELECT id FROM insumo_presentaciones WHERE insumo_id=? AND factor_a_unidad_base=1 LIMIT 1",
            Long.class,
            potato);
    purchases.receive(scope, purchase(UUID.randomUUID(), potato, pack, "1", "1", "6"));
    var data = dashboard.read(scope, todayPeriod());
    assertThat(data.totals().orders()).isEqualTo(1);
    assertThat(data.totals().sales()).isEqualByComparingTo("50.20");
    assertThat(data.totals().collected()).isEqualByComparingTo("50.20");
    assertThat(data.totals().supplyCost()).isEqualByComparingTo("23.44");
    assertThat(data.totals().purchases()).isEqualByComparingTo("6.00");
    assertThat(data.totals().expenses()).isEqualByComparingTo("10.00");
    assertThat(data.totals().result()).isEqualByComparingTo("16.76");
    assertThat(data.moneyFlow().sales()).isEqualByComparingTo("50.20");
    assertThat(data.moneyFlow().expensesPaid()).isEqualByComparingTo("10.00");
    assertThat(data.moneyFlow().purchasesPaid()).isZero();
    assertThat(data.moneyFlow().result()).isEqualByComparingTo("40.20");
    assertThat(data.bestSellers().getFirst().quantity()).isEqualByComparingTo("2");
    assertThat(data.bestContributors().getFirst().contribution()).isEqualByComparingTo("26.76");
    assertThat(data.payments()).hasSize(2);
    assertThat(data.closedCash()).isEmpty();
    cashAdapter.close(
        scope, turn.id(), new CounterCashAdapter.Counts("122.60", "25.10", "0", "0", null));
    var closed = dashboard.read(scope, todayPeriod()).closedCash();
    assertThat(closed)
        .hasSize(4)
        .allSatisfy(c -> assertThat(c.difference()).isEqualByComparingTo("0"));
  }

  @Test
  void concurrentExpenseRetriesCreateOneExpenseAndOneCashWithdrawalAndChangedPayloadIsRejected()
      throws Exception {
    var input = expense(UUID.randomUUID(), "12.30", "CAJA");
    var results =
        parallel(() -> expenses.create(scope, input), () -> expenses.create(scope, input));
    assertThat(results)
        .allMatch(
            com.spiedopos.expenses.infrastructure.recording.ExpenseStore.Expense.class::isInstance);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM gastos_operativos WHERE clave_operacion=?",
                Long.class,
                UUID.fromString(input.operationId())))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM movimientos_caja WHERE clave_idempotencia=?",
                Long.class,
                UUID.fromString(input.operationId())))
        .isEqualTo(1);
    assertThatThrownBy(
            () ->
                expenses.create(
                    scope, expense(UUID.fromString(input.operationId()), "13.30", "CAJA")))
        .isInstanceOf(BusinessException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT monto_esperado FROM v_saldos_turno_medios WHERE turno_caja_id=? AND tipo_agrupacion='EFECTIVO'",
                BigDecimal.class,
                turn.id()))
        .isEqualByComparingTo("87.70");
  }

  @Test
  void insufficientCashRollsBackExpenseAndWithdrawalsAndBankAndPendingNeverChangeCash() {
    var input = expense(UUID.randomUUID(), "1000", "CAJA");
    assertThatThrownBy(() -> expenses.create(scope, input)).isInstanceOf(BusinessException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM gastos_operativos WHERE clave_operacion=?",
                Long.class,
                UUID.fromString(input.operationId())))
        .isZero();
    expenses.create(scope, expense(UUID.randomUUID(), "1000", "BANCO"));
    expenses.create(scope, expense(UUID.randomUUID(), "25.50", "PENDIENTE"));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM movimientos_caja WHERE sucursal_id=?", Long.class, branch))
        .isZero();
    assertThat(dashboard.read(scope, todayPeriod()).totals().result())
        .isEqualByComparingTo("-1025.50");
    cashAdapter.close(scope, turn.id(), new CounterCashAdapter.Counts("100", "0", "0", "0", null));
    assertThatThrownBy(() -> expenses.create(scope, expense(UUID.randomUUID(), "1", "CAJA")))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  void expensesUseSelectedDateDashboardHasZeroDaysAndStablePreviousPeriod() {
    var base = expense(UUID.randomUUID(), "18.55", "PENDIENTE");
    var input =
        new com.spiedopos.expenses.infrastructure.recording.ExpenseStore.Input(
            base.operationId(),
            base.categoryId(),
            "2026-10-31",
            base.concept(),
            base.amount(),
            base.disbursement(),
            null);
    expenses.create(scope, input);
    var p = com.spiedopos.platform.api.ReportPeriod.parse("2026-10-30", "2026-11-01");
    var report = dashboard.read(scope, p);
    assertThat(report.days()).hasSize(3);
    assertThat(report.days().get(0).expenses()).isZero();
    assertThat(report.days().get(1).expenses()).isEqualByComparingTo("18.55");
    assertThat(report.days().get(2).expenses()).isZero();
    assertThat(report.previousFrom()).isEqualTo("2026-10-27");
    assertThat(report.previousTo()).isEqualTo("2026-10-29");
    assertThat(report.totals().result()).isEqualByComparingTo("-18.55");
    assertThat(report.previous().result()).isZero();
  }

  @Test
  void reportAndExpenseEndpointsEnforceFinancialPermissionsCsrfBranchAndExactStringValues()
      throws Exception {
    var today = todayPeriod().from().toString();
    String url = "/api/v1/reports/dashboard/" + branch;
    mvc.perform(get(url).param("from", today).param("to", today))
        .andExpect(status().isUnauthorized());
    for (String name : List.of(cashierName, cookName)) {
      var account = login(name);
      mvc.perform(get(url).session(account.session()).param("from", today).param("to", today))
          .andExpect(status().isForbidden());
      mvc.perform(get("/api/v1/expenses/" + branch + "/metadata").session(account.session()))
          .andExpect(status().isForbidden());
    }
    var account = login(ownerName);
    mvc.perform(
            get("/api/v1/reports/dashboard/" + other)
                .session(account.session())
                .param("from", today)
                .param("to", today))
        .andExpect(status().isForbidden());
    mvc.perform(
            get(url)
                .session(account.session())
                .param("from", "2026-11-02")
                .param("to", "2026-11-01"))
        .andExpect(status().isBadRequest());
    var output =
        mvc.perform(get(url).session(account.session()).param("from", today).param("to", today))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(json.readTree(output).get("totals").get("sales").isTextual()).isTrue();
    assertThat(json.readTree(output).get("totals").get("orders").isTextual()).isTrue();
    var expense = expense(UUID.randomUUID(), "1.25", "BANCO");
    mvc.perform(
            post("/api/v1/expenses/" + branch)
                .session(account.session())
                .contentType("application/json")
                .content(json.writeValueAsString(expense)))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/v1/expenses/" + branch)
                .session(account.session())
                .header("X-CSRF-TOKEN", account.token())
                .contentType("application/json")
                .content(json.writeValueAsString(expense)))
        .andExpect(status().isOk());
    mvc.perform(
            get("/api/v1/expenses/" + other + "/operations/" + expense.operationId())
                .session(account.session()))
        .andExpect(status().isForbidden());
    var operation =
        mvc.perform(
                get("/api/v1/expenses/" + branch + "/operations/" + expense.operationId())
                    .session(account.session()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(json.readTree(operation).get("id").isTextual()).isTrue();
    assertThat(json.readTree(operation).get("amount").asText()).isEqualTo("1.25");
    mvc.perform(
            get("/api/v1/expenses/" + branch)
                .session(account.session())
                .param("from", today)
                .param("to", today)
                .param("page", "-1"))
        .andExpect(status().isBadRequest());
    assertThat(output).doesNotContain("clave_hash", "monto_apertura", "monto_esperado");
  }

  @Test
  void refundedPreparedSaleKeepsCostOnceAndAdditionalWasteIsDeductedOnce() {
    var receipt = sales.checkout(input(UUID.randomUUID(), 1, "50.00", "PARA_LLEVAR"));
    long payment =
        jdbc.queryForObject(
            "SELECT id FROM orden_pagos WHERE orden_id=?", Long.class, receipt.orderId());
    jdbc.update(
        "INSERT INTO devoluciones_pago(pago_id,sucursal_id,turno_caja_id,usuario_id,usuario_autorizo_id,monto,forma_pago_id,tipo_agrupacion,motivo,clave_idempotencia) VALUES(?,?,?,?,?,25.10,?,'EFECTIVO','Devolución aislada',?)",
        payment,
        branch,
        turn.id(),
        owner,
        owner,
        method,
        UUID.randomUUID());
    jdbc.queryForObject(
        "SELECT fn_cancelar_orden(?,?,'Cancelación de prueba')",
        Object.class,
        receipt.orderId(),
        owner);
    long wasteType =
        jdbc.queryForObject("SELECT id FROM tipos_merma WHERE codigo='QUEMADO'", Long.class);
    jdbc.update(
        "INSERT INTO registro_mermas(sucursal_id,usuario_id,insumo_id,tipo_merma_id,cantidad,costo_unitario,tratamiento_stock,observacion_motivo) VALUES(?,?,?,?,0.5,4,'DESCONTAR','Merma aislada')",
        branch,
        owner,
        potato,
        wasteType);
    var report = dashboard.read(scope, todayPeriod());
    assertThat(report.totals().sales()).isEqualByComparingTo("25.10");
    assertThat(report.totals().refunds()).isEqualByComparingTo("25.10");
    assertThat(report.totals().netSales()).isZero();
    assertThat(report.totals().collected()).isZero();
    assertThat(report.totals().supplyCost()).isEqualByComparingTo("11.72");
    assertThat(report.totals().losses()).isEqualByComparingTo("2.00");
    assertThat(report.totals().result()).isEqualByComparingTo("-13.72");
    assertThat(report.days().getFirst().sales()).isZero();
  }

  @Test
  void aPaidOrderWithMissingConsumptionsNeverCreatesAFictitiousMargin() {
    long channel =
        jdbc.queryForObject("SELECT id FROM canales_venta WHERE codigo='PARA_LLEVAR'", Long.class);
    long order =
        jdbc.queryForObject(
            "INSERT INTO ordenes(sucursal_id,canal_venta_id,usuario_cajero_id,numero_comanda,modalidad) VALUES(?,?,?,'','PARA_LLEVAR') RETURNING id",
            Long.class,
            branch,
            channel,
            owner);
    jdbc.update(
        "INSERT INTO orden_detalles(orden_id,sucursal_id,producto_id,receta_id,producto_nombre_aplicado,cantidad,precio_unitario) VALUES(?,?,?,?,'Producto pendiente',1,25.10)",
        order,
        branch,
        product,
        recipe);
    jdbc.update(
        "INSERT INTO orden_pagos(orden_id,sucursal_id,turno_caja_id,forma_pago_id,usuario_id,clave_idempotencia,tipo_agrupacion,monto_pagado,monto_recibido) VALUES(?,?,?,?,?,?,'EFECTIVO',25.10,25.10)",
        order,
        branch,
        turn.id(),
        method,
        owner,
        UUID.randomUUID());
    jdbc.update("UPDATE ordenes SET estado_cuenta='CERRADA' WHERE id=?", order);
    var report = dashboard.read(scope, todayPeriod());
    assertThat(report.totals().pendingCosts()).isEqualTo(1);
    assertThat(report.totals().grossProfit()).isNull();
    assertThat(report.totals().result()).isNull();
    assertThat(report.bestSellers().getFirst().contribution()).isNull();
  }

  @Test
  void calendarBoundaryGroupsSalesByBoliviaAndDoesNotModifyHistoricalSales() {
    long channel =
        jdbc.queryForObject("SELECT id FROM canales_venta WHERE codigo='PARA_LLEVAR'", Long.class);
    for (String instant :
        List.of(
            "2026-10-31T03:59:59Z",
            "2026-10-31T04:00:00Z",
            "2026-11-01T03:59:59Z",
            "2026-11-01T04:00:00Z")) {
      long order =
          jdbc.queryForObject(
              "INSERT INTO ordenes(sucursal_id,canal_venta_id,usuario_cajero_id,numero_comanda,modalidad,created_at) VALUES(?,?,?,'','PARA_LLEVAR',?) RETURNING id",
              Long.class,
              branch,
              channel,
              owner,
              java.sql.Timestamp.from(java.time.Instant.parse(instant)));
      jdbc.update(
          "INSERT INTO orden_detalles(orden_id,sucursal_id,producto_id,receta_id,producto_nombre_aplicado,cantidad,precio_unitario) VALUES(?,?,?,?,'Frontera horaria',1,25.10)",
          order,
          branch,
          product,
          recipe);
      jdbc.update(
          "INSERT INTO orden_pagos(orden_id,sucursal_id,turno_caja_id,forma_pago_id,usuario_id,clave_idempotencia,tipo_agrupacion,monto_pagado,monto_recibido,created_at) VALUES(?,?,?,?,?,?,'EFECTIVO',25.10,25.10,?)",
          order,
          branch,
          turn.id(),
          method,
          owner,
          UUID.randomUUID(),
          java.sql.Timestamp.from(java.time.Instant.parse(instant)));
      jdbc.update("UPDATE ordenes SET estado_cuenta='CERRADA' WHERE id=?", order);
    }
    var report =
        dashboard.read(
            scope, com.spiedopos.platform.api.ReportPeriod.parse("2026-10-31", "2026-10-31"));
    assertThat(report.totals().orders()).isEqualTo(2);
    assertThat(report.totals().sales()).isEqualByComparingTo("50.20");
    assertThat(report.totals().collected()).isEqualByComparingTo("50.20");
    assertThat(report.days()).hasSize(1);
    assertThat(report.days().getFirst().sales()).isEqualByComparingTo("50.20");
    assertThat(orderCount()).isEqualTo(4);
  }

  @Test
  void renamingAProductDoesNotSplitItsSalesRankingOrRewriteItsHistoricName() {
    var first = sales.checkout(input(UUID.randomUUID(), 1, "50.00", "PARA_LLEVAR"));
    jdbc.update("UPDATE productos SET nombre='Nombre actualizado' WHERE id=?", product);
    sales.checkout(input(UUID.randomUUID(), 2, "100.00", "PARA_LLEVAR"));
    var top = dashboard.read(scope, todayPeriod()).bestSellers();
    assertThat(top).hasSize(1);
    assertThat(top.getFirst().quantity()).isEqualByComparingTo("3");
    assertThat(top.getFirst().sales()).isEqualByComparingTo("75.30");
    assertThat(top.getFirst().name()).isEqualTo("Nombre actualizado");
    assertThat(
            jdbc.queryForObject(
                "SELECT producto_nombre_aplicado FROM orden_detalles WHERE orden_id=?",
                String.class,
                first.orderId()))
        .startsWith("Cuarto de pollo-");
  }

  @Test
  void refundsAndCancellationKeepMoneyAndPreparedStockCoherentUnderRetries() throws Exception {
    var receipt = sales.checkout(input(UUID.randomUUID(), 1, "50.00", "PARA_LLEVAR"));
    long payment =
        jdbc.queryForObject(
            "SELECT id FROM orden_pagos WHERE orden_id=?", Long.class, receipt.orderId());
    var refund =
        new SaleManagementStore.Input(
            UUID.randomUUID().toString(),
            "REFUND",
            Long.toString(payment),
            "5.00",
            "Compensación",
            Map.of());
    assertThat(
            parallel(
                () -> saleManagement.act(scope, receipt.orderId(), refund),
                () -> saleManagement.act(scope, receipt.orderId(), refund)))
        .allMatch(com.spiedopos.platform.api.OperationJournal.Result.class::isInstance);
    assertThat(
            jdbc.queryForObject(
                "SELECT sum(monto) FROM devoluciones_pago WHERE pago_id=?",
                BigDecimal.class,
                payment))
        .isEqualByComparingTo("5");
    var cancel =
        new SaleManagementStore.Input(
            UUID.randomUUID().toString(), "CANCEL", null, null, "Pedido anulado", Map.of());
    saleManagement.act(scope, receipt.orderId(), cancel);
    saleManagement.act(scope, receipt.orderId(), cancel);
    assertThat(saleManagement.detail(scope, receipt.orderId()).sale().state())
        .isEqualTo("CANCELADA");
    assertThat(balance(cooked)).isEqualByComparingTo("9.75");
    assertThat(balance(potato)).isEqualByComparingTo("9.82");
    assertThat(
            jdbc.queryForObject(
                "SELECT sum(monto) FROM devoluciones_pago WHERE pago_id=?",
                BigDecimal.class,
                payment))
        .isEqualByComparingTo("25.10");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM registro_mermas WHERE orden_cancelada_id=?",
                Long.class,
                receipt.orderId()))
        .isEqualTo(3);
    assertThat(dashboard.read(scope, todayPeriod()).totals().result())
        .isEqualByComparingTo("-11.72");
  }

  private com.spiedopos.payments.infrastructure.counter.AdministrativePaymentsStore.Input
      paymentCommand(String kind, long target, String amount, String mode) {
    return new com.spiedopos.payments.infrastructure.counter.AdministrativePaymentsStore.Input(
        UUID.randomUUID().toString(),
        kind,
        target == 0 ? null : Long.toString(target),
        amount,
        mode,
        mode.equals("BANCO") ? "Referencia de prueba" : null,
        "Pago documentado",
        "Responsable");
  }

  @Test
  void supplierPaymentsArePartialIdempotentAndNeverCountAsOperatingExpense() throws Exception {
    var receipt =
        purchases.receive(
            scope,
            purchase(
                UUID.randomUUID(), potato, presentation(potato, "Saco", "10"), "10", "2", "30"));
    var payment = paymentCommand("PURCHASE", receipt.id(), "30", "CAJA");
    assertThat(
            parallel(
                () -> administrativePayments.act(scope, payment),
                () -> administrativePayments.act(scope, payment)))
        .allMatch(com.spiedopos.platform.api.OperationJournal.Result.class::isInstance);
    administrativePayments.act(scope, paymentCommand("PURCHASE", receipt.id(), "20", "BANCO"));
    assertThat(administrativePayments.payables(scope, 0).items().getFirst().pending())
        .isEqualByComparingTo("10");
    var fail = paymentCommand("PURCHASE", receipt.id(), "11", "CAJA");
    assertThatThrownBy(() -> administrativePayments.act(scope, fail))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM movimientos_caja WHERE clave_idempotencia=?",
                Long.class,
                UUID.fromString(fail.operationId())))
        .isZero();
    administrativePayments.act(scope, paymentCommand("PURCHASE", receipt.id(), "10", "CAJA"));
    assertThat(administrativePayments.payables(scope, 0).items()).isEmpty();
    assertThat(dashboard.read(scope, todayPeriod()).totals().expenses()).isEqualByComparingTo("0");
    assertThat(
            jdbc.queryForObject(
                "SELECT monto_esperado FROM v_saldos_turno_medios WHERE turno_caja_id=? AND tipo_agrupacion='EFECTIVO'",
                BigDecimal.class,
                turn.id()))
        .isEqualByComparingTo("60");
  }

  @Test
  void payingPendingExpenseDoesNotRecognizeItsCostTwiceAndRejectsExcessConcurrently()
      throws Exception {
    var expense = expenses.create(scope, expense(UUID.randomUUID(), "10", "PENDIENTE"));
    var results =
        parallel(
            () ->
                administrativePayments.act(
                    scope, paymentCommand("EXPENSE", expense.id(), "7", "CAJA")),
            () ->
                administrativePayments.act(
                    scope, paymentCommand("EXPENSE", expense.id(), "7", "CAJA")));
    assertThat(
            results.stream()
                .filter(com.spiedopos.platform.api.OperationJournal.Result.class::isInstance)
                .count())
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT sum(monto) FROM pagos_administrativos WHERE gasto_id=?",
                BigDecimal.class,
                expense.id()))
        .isEqualByComparingTo("7");
    administrativePayments.act(scope, paymentCommand("EXPENSE", expense.id(), "3", "BANCO"));
    assertThat(dashboard.read(scope, todayPeriod()).totals().expenses()).isEqualByComparingTo("10");
    assertThat(administrativePayments.payables(scope, 0).items()).isEmpty();
  }

  @Test
  void inventoryWasteAndCorrectionsCannotRepeatOrCreateNegativeStock() throws Exception {
    long type =
        jdbc.queryForObject(
            "SELECT id FROM tipos_merma WHERE codigo<>'CANCELACION' ORDER BY id LIMIT 1",
            Long.class);
    var loss =
        new com.spiedopos.inventory.infrastructure.stock.StockOperationsStore.Input(
            UUID.randomUUID().toString(),
            "WASTE",
            Long.toString(cooked),
            "1",
            null,
            "Pollo dañado",
            Long.toString(type));
    assertThat(
            parallel(
                () -> stockOperations.act(scope, loss), () -> stockOperations.act(scope, loss)))
        .allMatch(com.spiedopos.platform.api.OperationJournal.Result.class::isInstance);
    assertThat(balance(cooked)).isEqualByComparingTo("9");

    var fail =
        new com.spiedopos.inventory.infrastructure.stock.StockOperationsStore.Input(
            UUID.randomUUID().toString(),
            "REMOVE",
            Long.toString(potato),
            "99",
            null,
            "Conteo",
            null);
    assertThatThrownBy(() -> stockOperations.act(scope, fail))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
    assertThat(balance(potato)).isEqualByComparingTo("10");
    var add =
        new com.spiedopos.inventory.infrastructure.stock.StockOperationsStore.Input(
            UUID.randomUUID().toString(),
            "ADD",
            Long.toString(potato),
            "2",
            "4",
            "Diferencia encontrada",
            null);
    stockOperations.act(scope, add);
    stockOperations.act(scope, add);
    assertThat(balance(potato)).isEqualByComparingTo("12");
  }

  @Test
  void administrativeRoutesRejectAnonymousCashierAndDifferentSelectedBranch() throws Exception {
    mvc.perform(get("/api/v1/payments/administration/" + branch + "/pending"))
        .andExpect(status().isUnauthorized());
    var cashierSession = login(cashierName);
    mvc.perform(
            get("/api/v1/payments/administration/" + branch + "/pending")
                .session(cashierSession.session()))
        .andExpect(status().isForbidden());
    mvc.perform(
            get("/api/v1/sales/management/" + branch)
                .param("from", todayPeriod().from().toString())
                .param("to", todayPeriod().to().toString())
                .session(cashierSession.session()))
        .andExpect(status().isForbidden());
    var ownerSession = login(ownerName);
    mvc.perform(
            get("/api/v1/payments/administration/" + other + "/pending")
                .session(ownerSession.session()))
        .andExpect(status().isForbidden());
  }

  @Test
  void expenseCorrectionPreservesOriginalRecoversCashOnceAndBlocksFurtherPayments()
      throws Exception {
    var expense = expenses.create(scope, expense(UUID.randomUUID(), "12", "PENDIENTE"));
    administrativePayments.act(scope, paymentCommand("EXPENSE", expense.id(), "5", "CAJA"));
    var correction =
        new com.spiedopos.expenses.infrastructure.recording.ExpenseStore.VoidInput(
            UUID.randomUUID().toString(), "CAJA", "Registro equivocado", null);
    assertThat(
            parallel(
                () -> expenses.voidExpense(scope, expense.id(), correction),
                () -> expenses.voidExpense(scope, expense.id(), correction)))
        .allMatch(com.spiedopos.platform.api.OperationJournal.Result.class::isInstance);
    assertThat(expenses.get(scope, expense.id()).voided()).isTrue();
    assertThat(expenses.get(scope, expense.id()).amount()).isEqualByComparingTo("12");
    assertThat(dashboard.read(scope, todayPeriod()).totals().expenses()).isEqualByComparingTo("0");
    assertThat(administrativePayments.payables(scope, 0).items()).isEmpty();
    assertThatThrownBy(
            () ->
                administrativePayments.act(
                    scope, paymentCommand("EXPENSE", expense.id(), "1", "CAJA")))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT monto_esperado FROM v_saldos_turno_medios WHERE turno_caja_id=? AND tipo_agrupacion='EFECTIVO'",
                BigDecimal.class,
                turn.id()))
        .isEqualByComparingTo("100");
  }

  @Test
  void unpaidExpenseCorrectionDoesNotNeedCashAndOtherBranchReferencesAreRejected() {
    var expense = expenses.create(scope, expense(UUID.randomUUID(), "8", "PENDIENTE"));
    var wrongBranch = new CurrentAccess.Scope(owner, other, Set.of());
    var correction =
        new com.spiedopos.expenses.infrastructure.recording.ExpenseStore.VoidInput(
            UUID.randomUUID().toString(), "NINGUNO", "Duplicado", null);
    assertThatThrownBy(() -> expenses.voidExpense(wrongBranch, expense.id(), correction))
        .isInstanceOf(BusinessException.class);
    expenses.voidExpense(scope, expense.id(), correction);
    assertThat(expenses.get(scope, expense.id()).outstanding()).isEqualByComparingTo("0");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM movimientos_caja WHERE sucursal_id=?", Long.class, branch))
        .isZero();
  }

  @Test
  void businessSettingsRequireOwnerAndKeepAlreadyIssuedTicketsFrozen() throws Exception {
    var sale = sales.checkout(input(UUID.randomUUID(), 1, "50.00", "PARA_LLEVAR"));
    var current = businessSettings.read(scope);
    var changed =
        new com.spiedopos.identity.infrastructure.web.BusinessSettingsStore.Settings(
            "Nombre definitivo",
            "Propietario",
            "NIT-" + suffix,
            "Dirección legal",
            "Sucursal actualizada",
            "Dirección del ticket",
            "12345678",
            current.companyVersion(),
            current.branchVersion());
    businessSettings.save(scope, changed);
    assertThat(businessSettings.read(scope).businessName()).isEqualTo("Nombre definitivo");
    assertThat(operations.find(sale.operationId()).businessName()).isEqualTo(sale.businessName());
    assertThatThrownBy(() -> businessSettings.save(scope, changed))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(
            () -> businessSettings.read(new CurrentAccess.Scope(cashier, branch, Set.of())))
        .isInstanceOf(com.spiedopos.identity.application.AccessDenied.class);
    mvc.perform(get("/api/v1/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"));
    mvc.perform(get("/resumen")).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
  }

  @Test
  void concurrentDifferentRefundsCannotExceedTheOriginalPayment() throws Exception {
    var sale = sales.checkout(input(UUID.randomUUID(), 1, "50.00", "PARA_LLEVAR"));
    long payment =
        jdbc.queryForObject(
            "SELECT id FROM orden_pagos WHERE orden_id=?", Long.class, sale.orderId());
    var first =
        new SaleManagementStore.Input(
            UUID.randomUUID().toString(),
            "REFUND",
            Long.toString(payment),
            "20",
            "Devolución",
            Map.of());
    var second =
        new SaleManagementStore.Input(
            UUID.randomUUID().toString(),
            "REFUND",
            Long.toString(payment),
            "20",
            "Otra devolución",
            Map.of());
    var results =
        parallel(
            () -> saleManagement.act(scope, sale.orderId(), first),
            () -> saleManagement.act(scope, sale.orderId(), second));
    assertThat(
            results.stream()
                .filter(com.spiedopos.platform.api.OperationJournal.Result.class::isInstance)
                .count())
        .isEqualTo(1);
    assertThat(saleManagement.detail(scope, sale.orderId()).sale().refunded())
        .isEqualByComparingTo("20");
    assertThatThrownBy(
            () ->
                saleManagement.detail(
                    new CurrentAccess.Scope(owner, other, Set.of()), sale.orderId()))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  void concurrentOwnerWithdrawalsCannotOverdrawCashOrBecomeOperatingExpenses() throws Exception {
    var first = paymentCommand("WITHDRAWAL", 0, "80", "CAJA");
    var second = paymentCommand("WITHDRAWAL", 0, "80", "CAJA");
    var results =
        parallel(
            () -> administrativePayments.act(scope, first),
            () -> administrativePayments.act(scope, second));
    assertThat(
            results.stream()
                .filter(com.spiedopos.platform.api.OperationJournal.Result.class::isInstance)
                .count())
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT monto_esperado FROM v_saldos_turno_medios WHERE turno_caja_id=? AND tipo_agrupacion='EFECTIVO'",
                BigDecimal.class,
                turn.id()))
        .isEqualByComparingTo("20");
    assertThat(dashboard.read(scope, todayPeriod()).totals().expenses()).isEqualByComparingTo("0");
    assertThat(
            administrativePayments
                .summary(scope, todayPeriod().from().toString(), todayPeriod().to().toString())
                .withdrawals())
        .isEqualByComparingTo("80");
    assertThat(
            administrativePayments
                .history(scope, todayPeriod().from().toString(), todayPeriod().to().toString(), 0)
                .items())
        .hasSize(1);
  }

  @Test
  void concurrentLossesCannotConsumeTheSameCookedStockTwice() throws Exception {
    long type =
        jdbc.queryForObject(
            "SELECT id FROM tipos_merma WHERE codigo<>'CANCELACION' ORDER BY id LIMIT 1",
            Long.class);
    var first =
        new com.spiedopos.inventory.infrastructure.stock.StockOperationsStore.Input(
            UUID.randomUUID().toString(),
            "WASTE",
            Long.toString(cooked),
            "8",
            null,
            "Pérdida",
            Long.toString(type));
    var second =
        new com.spiedopos.inventory.infrastructure.stock.StockOperationsStore.Input(
            UUID.randomUUID().toString(),
            "WASTE",
            Long.toString(cooked),
            "8",
            null,
            "Otra pérdida",
            Long.toString(type));
    var results =
        parallel(() -> stockOperations.act(scope, first), () -> stockOperations.act(scope, second));
    assertThat(
            results.stream()
                .filter(com.spiedopos.platform.api.OperationJournal.Result.class::isInstance)
                .count())
        .isEqualTo(1);
    assertThat(balance(cooked)).isEqualByComparingTo("2");
  }

  com.spiedopos.inventory.infrastructure.stock.StockOperationsStore.Input addCost(
      long ingredient, String qty, String cost, Boolean known) {
    return new com.spiedopos.inventory.infrastructure.stock.StockOperationsStore.Input(
        UUID.randomUUID().toString(),
        "ADD",
        Long.toString(ingredient),
        qty,
        cost,
        "Conteo comprobado",
        null,
        known);
  }

  @Test
  void unknownCostPropagatesToSalesAndRequiresSeparateHistoricalConfirmation() throws Exception {
    stockOperations.act(scope, addCost(box, "1", "0", false));
    sales.checkout(input(UUID.randomUUID(), 1, "50", "PARA_LLEVAR"));
    var report = dashboard.read(scope, todayPeriod());
    assertThat(report.totals().pendingCosts()).isEqualTo(1);
    assertThat(report.totals().grossProfit()).isNull();
    assertThat(report.operations().stockValueNow()).isNull();
    assertThat(report.bestSellers().getFirst().contribution()).isNull();
    var current =
        new com.spiedopos.inventory.infrastructure.stock.CostConfirmationStore.Input(
            UUID.randomUUID().toString(),
            "STOCK",
            Long.toString(box),
            Long.toString(box),
            "1",
            "Comprobante del conteo");
    assertThat(
            parallel(
                () -> costConfirmations.confirm(scope, current),
                () -> costConfirmations.confirm(scope, current)))
        .allMatch(com.spiedopos.platform.api.OperationJournal.Result.class::isInstance);
    assertThat(balance(box)).isEqualByComparingTo("20");
    assertThat(dashboard.read(scope, todayPeriod()).totals().result()).isNull();
    long consumed =
        jdbc.queryForObject(
            "SELECT id FROM orden_consumos WHERE sucursal_id=? AND insumo_id=?",
            Long.class,
            branch,
            box);
    costConfirmations.confirm(
        scope,
        new com.spiedopos.inventory.infrastructure.stock.CostConfirmationStore.Input(
            UUID.randomUUID().toString(),
            "VENTA",
            Long.toString(consumed),
            Long.toString(box),
            "1",
            "Costo de la unidad vendida"));
    assertThat(dashboard.read(scope, todayPeriod()).totals().result())
        .isEqualByComparingTo("13.38");
    assertThat(
            jdbc.queryForObject(
                "SELECT costo_confirmado FROM orden_consumos WHERE id=?", Boolean.class, consumed))
        .isFalse();
    assertThatThrownBy(
            () ->
                costConfirmations.confirm(
                    scope,
                    new com.spiedopos.inventory.infrastructure.stock.CostConfirmationStore.Input(
                        UUID.randomUUID().toString(),
                        "VENTA",
                        Long.toString(consumed),
                        Long.toString(box),
                        "2",
                        "No duplicar")))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
  }

  @Test
  void confirmedFreeCostIsKnownButUnknownCostRemainsUnknownAfterPurchasing() {
    stockOperations.act(scope, addCost(box, "1", "0", true));
    sales.checkout(input(UUID.randomUUID(), 1, "50", "PARA_LLEVAR"));
    assertThat(dashboard.read(scope, todayPeriod()).totals().pendingCosts()).isZero();
    stockOperations.act(scope, addCost(potato, "1", "0", false));
    purchases.receive(
        scope,
        purchase(UUID.randomUUID(), potato, presentation(potato, "Bolsa", "1"), "1", "1", "6"));
    assertThat(
            jdbc.queryForObject(
                "SELECT costo_confirmado FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=?",
                Boolean.class,
                branch,
                potato))
        .isFalse();
    assertThatThrownBy(() -> stockOperations.act(scope, addCost(box, "1", "2", false)))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  void rawChickenIsSoldDirectlyFromInventory() {
    stockOperations.act(scope, addCost(raw, "10", "40", true));
    // Publicada nueva version: se conserva la decision de consumir crudo directamente.
    jdbc.update("UPDATE recetas SET estado='RETIRADA' WHERE id=?", recipe);
    recipe =
        jdbc.queryForObject(
            "INSERT INTO recetas(producto_id,version) VALUES(?,2) RETURNING id",
            Long.class,
            product);
    jdbc.update(
        "INSERT INTO recetas_escandallo(receta_id,insumo_id,cantidad_neta,aplica_modalidad) VALUES(?,?,0.25,'TODAS')",
        recipe,
        raw);
    jdbc.update("UPDATE recetas SET estado='PUBLICADA' WHERE id=?", recipe);
    sales.checkout(input(UUID.randomUUID(), 1, "50", "PARA_LLEVAR"));
    assertThat(balance(raw)).isEqualByComparingTo("9.75");
    assertThat(balance(cooked)).isEqualByComparingTo("10");
  }

  @Test
  void chickenSalesAndLossesUseStockWithoutAnyOvenOrBatch() throws Exception {
    sales.checkout(input(UUID.randomUUID(), 2, "100", "PARA_LLEVAR"));
    assertThat(balance(cooked)).isEqualByComparingTo("9.5");
    long type =
        jdbc.queryForObject(
            "SELECT id FROM tipos_merma WHERE codigo<>'CANCELACION' ORDER BY id LIMIT 1",
            Long.class);
    stockOperations.act(
        scope,
        new com.spiedopos.inventory.infrastructure.stock.StockOperationsStore.Input(
            UUID.randomUUID().toString(),
            "WASTE",
            Long.toString(cooked),
            "0.25",
            null,
            "Perdida registrada desde inventario",
            Long.toString(type),
            null));
    assertThat(balance(cooked)).isEqualByComparingTo("9.25");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM tanda_despachos WHERE sucursal_id=?", Long.class, branch))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM tandas_spiedo WHERE sucursal_id=?", Long.class, branch))
        .isZero();
    var account = login(ownerName);
    mvc.perform(get("/api/v1/production/" + branch).session(account.session()))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/v1/production/" + branch)
                .session(account.session())
                .header("X-CSRF-TOKEN", account.token())
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isForbidden());
    assertThat(
            mvc.perform(get("/api/v1/workspace").session(account.session()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString())
        .doesNotContain("Tandas", "horno", "production");
  }

  @Test
  void preparedIngredientCanBeBoughtAndInitializedAsRegularStock() {
    long cat = jdbc.queryForObject("SELECT categoria_id FROM insumos WHERE id=?", Long.class, raw);
    long unit =
        jdbc.queryForObject("SELECT unidad_medida_id FROM insumos WHERE id=?", Long.class, raw);
    long item = ingredient(cat, unit, "Preparado sin horno", "ELABORADO");
    opening(item, "2", "30");
    var receipt =
        purchases.receive(
            scope,
            purchase(
                UUID.randomUUID(),
                item,
                presentation(item, "Unidad preparada", "1"),
                "1",
                "3",
                "40"));
    assertThat(balance(item)).isEqualByComparingTo("5");
    assertThat(receipt.lines().getFirst().baseQuantity()).isEqualByComparingTo("3");
    assertThat(
            jdbc.queryForObject(
                "SELECT costo_unitario_promedio FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=?",
                BigDecimal.class,
                branch,
                item))
        .isEqualByComparingTo("36");
    assertThatThrownBy(
            () -> jdbc.update("UPDATE insumos SET controla_tandas=true WHERE id=?", item))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
  }

  @Test
  void supplierReturnIsAtomicIdempotentAndReducesDebtWithoutInventingCash() throws Exception {
    var purchase = correctionPurchase();
    var line = purchase.lines().getFirst();
    var command = returnLine(line.id(), "4");
    assertThat(
            parallel(
                () -> purchaseCorrections.correct(scope, purchase.id(), command),
                () -> purchaseCorrections.correct(scope, purchase.id(), command)))
        .allMatch(com.spiedopos.platform.api.OperationJournal.Result.class::isInstance);
    var detail = purchaseCorrections.detail(scope, purchase.id());
    assertThat(detail.originalTotal()).isEqualByComparingTo("30");
    assertThat(detail.currentTotal()).isEqualByComparingTo("18");
    assertThat(detail.pending()).isEqualByComparingTo("18");
    assertThat(balance(potato)).isEqualByComparingTo("16");
    assertThat(detail.history().getFirst().resultChange()).isEqualByComparingTo("2");
    assertThat(dashboard.read(scope, todayPeriod()).totals().purchases())
        .isEqualByComparingTo("18");
    assertThat(dashboard.read(scope, todayPeriod()).totals().result()).isEqualByComparingTo("-2");
    assertThatThrownBy(
            () -> purchaseCorrections.correct(scope, purchase.id(), returnLine(line.id(), "7")))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM movimientos_caja WHERE sucursal_id=?", Long.class, branch))
        .isZero();
  }

  com.spiedopos.purchasing.domain.PurchaseData.Receipt correctionPurchase() {
    return purchases.receive(
        scope,
        purchase(
            UUID.randomUUID(),
            potato,
            presentation(potato, "Unidad para corregir", "1"),
            "1",
            "10",
            "3"));
  }

  com.spiedopos.purchasing.infrastructure.receiving.PurchaseCorrectionStore.Input returnLine(
      long line, String qty) {
    return new com.spiedopos.purchasing.infrastructure.receiving.PurchaseCorrectionStore.Input(
        UUID.randomUUID().toString(),
        "DEVOLUCION",
        Long.toString(line),
        qty,
        null,
        null,
        "Devolucion de unidades de la compra",
        null);
  }

  com.spiedopos.payments.infrastructure.counter.PaymentCorrectionStore.Input recovery(
      String kind, long id, String amount, String mode) {
    return new com.spiedopos.payments.infrastructure.counter.PaymentCorrectionStore.Input(
        UUID.randomUUID().toString(),
        kind,
        Long.toString(id),
        amount,
        mode,
        "Correccion comprobada",
        "PRUEBA-" + UUID.randomUUID());
  }

  @Test
  void purchasePriceCorrectionDistributesOnlyTheDifferenceAndPreservesOriginal() {
    var purchase = correctionPurchase();
    var line = purchase.lines().getFirst();
    var command =
        new com.spiedopos.purchasing.infrastructure.receiving.PurchaseCorrectionStore.Input(
            UUID.randomUUID().toString(),
            "PRECIO",
            Long.toString(line.id()),
            null,
            "50",
            "5",
            "Factura corregida",
            "Documento");
    purchaseCorrections.correct(scope, purchase.id(), command);
    assertThat(balance(potato)).isEqualByComparingTo("20");
    assertThat(
            jdbc.queryForObject(
                "SELECT costo_unitario_promedio FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=?",
                BigDecimal.class,
                branch,
                potato))
        .isEqualByComparingTo("4");
    assertThat(purchaseStore.get(scope, purchase.id()).total()).isEqualByComparingTo("30");
    assertThat(purchaseCorrections.detail(scope, purchase.id()).pending())
        .isEqualByComparingTo("50");
    assertThat(dashboard.read(scope, todayPeriod()).totals().losses()).isEqualByComparingTo("10");
    assertThat(dashboard.read(scope, todayPeriod()).days().getFirst().purchases())
        .isEqualByComparingTo("50");
    purchaseCorrections.correct(scope, purchase.id(), returnLine(line.id(), "10"));
    assertThat(purchaseCorrections.detail(scope, purchase.id()).currentTotal()).isZero();
  }

  @Test
  void overReturnAndConcurrentReturnsCannotConsumeTheSamePurchaseTwice() throws Exception {
    var purchase = correctionPurchase();
    var line = purchase.lines().getFirst();
    var result =
        parallel(
            () -> purchaseCorrections.correct(scope, purchase.id(), returnLine(line.id(), "8")),
            () -> purchaseCorrections.correct(scope, purchase.id(), returnLine(line.id(), "8")));
    assertThat(
            result.stream()
                .filter(com.spiedopos.platform.api.OperationJournal.Result.class::isInstance)
                .count())
        .isEqualTo(1);
    assertThat(balance(potato)).isEqualByComparingTo("12");
    assertThat(purchaseCorrections.detail(scope, purchase.id()).pending())
        .isEqualByComparingTo("6");
  }

  @Test
  void supplierRefundRespectsCreditAndCashAndCannotRepeat() throws Exception {
    var purchase = correctionPurchase();
    administrativePayments.act(scope, paymentCommand("PURCHASE", purchase.id(), "30", "CAJA"));
    purchaseCorrections.correct(
        scope, purchase.id(), returnLine(purchase.lines().getFirst().id(), "4"));
    assertThat(paymentCorrections.credits(scope).getFirst().credit()).isEqualByComparingTo("12");
    var refund = recovery("REFUND", purchase.id(), "12", "CAJA");
    assertThat(
            parallel(
                () -> paymentCorrections.act(scope, refund),
                () -> paymentCorrections.act(scope, refund)))
        .allMatch(com.spiedopos.platform.api.OperationJournal.Result.class::isInstance);
    assertThat(purchaseCorrections.detail(scope, purchase.id()).credit()).isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT monto_esperado FROM v_saldos_turno_medios WHERE turno_caja_id=? AND tipo_agrupacion='EFECTIVO'",
                BigDecimal.class,
                turn.id()))
        .isEqualByComparingTo("82");
    assertThatThrownBy(
            () -> paymentCorrections.act(scope, recovery("REFUND", purchase.id(), "1", "CAJA")))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
    long payment =
        jdbc.queryForObject(
            "SELECT id FROM pagos_administrativos WHERE compra_id=?", Long.class, purchase.id());
    assertThatThrownBy(
            () -> paymentCorrections.act(scope, recovery("REVERSE", payment, null, "CAJA")))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
    assertThat(administrativePayments.payables(scope, 0).items()).isEmpty();
  }

  @Test
  void paymentReversalRestoresDebtAndExpenseVoidRecoversOnlyTheRemainingPayments()
      throws Exception {
    var expense = expenses.create(scope, expense(UUID.randomUUID(), "12", "PENDIENTE"));
    var payment =
        administrativePayments.act(scope, paymentCommand("EXPENSE", expense.id(), "5", "CAJA"));
    var reverse = recovery("REVERSE", payment.id(), null, "CAJA");
    assertThat(
            parallel(
                () -> paymentCorrections.act(scope, reverse),
                () -> paymentCorrections.act(scope, reverse)))
        .allMatch(com.spiedopos.platform.api.OperationJournal.Result.class::isInstance);
    assertThat(expenses.get(scope, expense.id()).paid()).isZero();
    assertThat(expenses.get(scope, expense.id()).outstanding()).isEqualByComparingTo("12");
    expenses.voidExpense(
        scope,
        expense.id(),
        new com.spiedopos.expenses.infrastructure.recording.ExpenseStore.VoidInput(
            UUID.randomUUID().toString(), "NINGUNO", "Gasto duplicado", null));
    assertThat(dashboard.read(scope, todayPeriod()).totals().expenses()).isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT monto_esperado FROM v_saldos_turno_medios WHERE turno_caja_id=? AND tipo_agrupacion='EFECTIVO'",
                BigDecimal.class,
                turn.id()))
        .isEqualByComparingTo("100");
  }

  @Test
  void newCorrectionRoutesRequirePermissionBranchAndCsrf() throws Exception {
    var day = todayPeriod().from().toString();
    for (String route :
        List.of(
            "/api/v1/stock/" + branch + "/costs?from=" + day + "&to=" + day,
            "/api/v1/payments/administration/" + branch + "/corrections/credits")) {
      mvc.perform(get(route)).andExpect(status().isUnauthorized());
      var cashierSession = login(cashierName);
      mvc.perform(get(route).session(cashierSession.session())).andExpect(status().isForbidden());
    }
    var ownerSession = login(ownerName);
    mvc.perform(
            post("/api/v1/stock/" + branch + "/costs")
                .session(ownerSession.session())
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isForbidden());
    mvc.perform(
            get("/api/v1/payments/administration/" + other + "/corrections/credits")
                .session(ownerSession.session()))
        .andExpect(status().isForbidden());
  }

  @Test
  void unknownSupplierReturnDoesNotInventProfitAndCanReceiveItsHistoricalCost() {
    var purchase = correctionPurchase();
    stockOperations.act(scope, addCost(potato, "1", "0", false));
    var result =
        purchaseCorrections.correct(
            scope, purchase.id(), returnLine(purchase.lines().getFirst().id(), "4"));
    assertThat(dashboard.read(scope, todayPeriod()).totals().result()).isNull();
    costConfirmations.confirm(
        scope,
        new com.spiedopos.inventory.infrastructure.stock.CostConfirmationStore.Input(
            UUID.randomUUID().toString(),
            "COMPRA",
            Long.toString(result.id()),
            Long.toString(potato),
            "3",
            "Costo comprobado de la devolucion"));
    assertThat(dashboard.read(scope, todayPeriod()).totals().result()).isEqualByComparingTo("0");
    assertThat(balance(potato)).isEqualByComparingTo("17");
    assertThat(purchaseCorrections.detail(scope, purchase.id()).pending())
        .isEqualByComparingTo("18");
  }

  @Test
  void finalFractionalReturnClearsRoundingRemainderWithoutNegativeSupplierBalance() {
    long category =
        jdbc.queryForObject("SELECT categoria_id FROM insumos WHERE id=?", Long.class, potato);
    long unit =
        jdbc.queryForObject("SELECT id FROM unidades_medida WHERE codigo='UNIDAD'", Long.class);
    long item = ingredient(category, unit, "Fraccion", "BEBIDA");
    var purchase =
        purchases.receive(
            scope,
            purchase(
                UUID.randomUUID(),
                item,
                presentation(item, "Paquete de tres", "3"),
                "3",
                "1",
                "1"));
    long line = purchase.lines().getFirst().id();
    purchaseCorrections.correct(scope, purchase.id(), returnLine(line, "1"));
    purchaseCorrections.correct(scope, purchase.id(), returnLine(line, "1"));
    assertThat(purchaseCorrections.detail(scope, purchase.id()).currentTotal())
        .isEqualByComparingTo("0.34");
    purchaseCorrections.correct(scope, purchase.id(), returnLine(line, "1"));
    assertThat(purchaseCorrections.detail(scope, purchase.id()).currentTotal()).isZero();
    assertThat(balance(item)).isZero();
  }

  @Test
  void paymentCorrectionPreservesClosedCashAndCannotIgnoreCashInAnOpenTurn() {
    var purchase = correctionPurchase();
    var payment =
        administrativePayments.act(scope, paymentCommand("PURCHASE", purchase.id(), "30", "CAJA"));
    assertThatThrownBy(
            () ->
                paymentCorrections.act(scope, recovery("REVERSE", payment.id(), null, "REGISTRO")))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
    assertThat(purchaseCorrections.detail(scope, purchase.id()).paid()).isEqualByComparingTo("30");
    cashAdapter.close(
        scope, turn.id(), new CounterCashAdapter.Counts("70", "0", "0", "0", "Conteo comprobado"));
    String closed =
        jdbc.queryForObject(
            "SELECT row_to_json(t)::text FROM turnos_caja t WHERE id=?", String.class, turn.id());
    turn = cash.open(branch, new BigDecimal("100"), UUID.randomUUID());
    paymentCorrections.act(scope, recovery("REVERSE", payment.id(), null, "REGISTRO"));
    assertThat(purchaseCorrections.detail(scope, purchase.id()).pending())
        .isEqualByComparingTo("30");
    assertThat(
            jdbc.queryForObject(
                "SELECT monto_esperado FROM v_saldos_turno_medios WHERE turno_caja_id=? AND tipo_agrupacion='EFECTIVO'",
                BigDecimal.class,
                turn.id()))
        .isEqualByComparingTo("100");
    assertThat(
            jdbc.queryForObject(
                "SELECT row_to_json(t)::text FROM turnos_caja t WHERE id=(SELECT turno_caja_id FROM movimientos_caja WHERE id=(SELECT movimiento_caja_id FROM pagos_administrativos WHERE id=?))",
                String.class,
                payment.id()))
        .isEqualTo(closed);
  }

  @Test
  void ticketDesignIsVersionedAndNeverChangesPreviouslyIssuedDocuments() throws Exception {
    var account = login(ownerName);
    String path = "/api/v1/admin/business/" + branch + "/ticket";
    var initial =
        json.readTree(
            mvc.perform(get(path).session(account.session()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    ((com.fasterxml.jackson.databind.node.ObjectNode) initial.get("style"))
        .put("title", "Mi ticket especial")
        .put("footer", "Gracias por elegirnos")
        .put("paper", "58");
    var saved =
        json.readTree(
            mvc.perform(
                    put(path)
                        .session(account.session())
                        .header("X-CSRF-TOKEN", account.token())
                        .contentType("application/json")
                        .content(json.writeValueAsString(initial)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    mvc.perform(
            put(path)
                .session(account.session())
                .header("X-CSRF-TOKEN", account.token())
                .contentType("application/json")
                .content(json.writeValueAsString(initial)))
        .andExpect(status().isConflict());
    var command = input(UUID.randomUUID(), 1, "50.00", "SALON");
    var issued = sales.checkout(command);
    assertThat(issued.style().title()).isEqualTo("Mi ticket especial");
    assertThat(issued.style().paper()).isEqualTo("58");
    ((com.fasterxml.jackson.databind.node.ObjectNode) saved.get("style"))
        .put("footer", "Texto nuevo");
    mvc.perform(
            put(path)
                .session(account.session())
                .header("X-CSRF-TOKEN", account.token())
                .contentType("application/json")
                .content(json.writeValueAsString(saved)))
        .andExpect(status().isOk());
    assertThat(sales.checkout(command).style().footer()).isEqualTo("Gracias por elegirnos");
    assertThat(operations.requestPrint(issued.operationId(), UUID.randomUUID()).style().footer())
        .isEqualTo("Gracias por elegirnos");
    var denied = login(cashierName);
    mvc.perform(get(path).session(denied.session())).andExpect(status().isForbidden());
    mvc.perform(get(path)).andExpect(status().isUnauthorized());
    mvc.perform(
            put(path)
                .session(account.session())
                .contentType("application/json")
                .content(json.writeValueAsString(saved)))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/admin/business/" + other + "/ticket").session(account.session()))
        .andExpect(status().isForbidden());
  }

  @Test
  void dailyNumbersAreAtomicAndIndependentOfYesterdayAndOtherBranches() throws Exception {
    var today = java.time.LocalDate.now(java.time.ZoneId.of("America/La_Paz"));
    jdbc.update(
        "INSERT INTO correlativos_comanda(sucursal_id,fecha,ultimo_numero) VALUES(?,?,500)",
        branch,
        today.minusDays(1));
    var results =
        parallel(
            () -> jdbc.queryForObject("SELECT fn_siguiente_comanda(?)", String.class, branch),
            () -> jdbc.queryForObject("SELECT fn_siguiente_comanda(?)", String.class, branch));
    String prefix =
        "SP-" + today.format(java.time.format.DateTimeFormatter.ofPattern("yyMMdd")) + "-";
    assertThat(results).containsExactlyInAnyOrder(prefix + "1", prefix + "2");
    assertThat(jdbc.queryForObject("SELECT fn_siguiente_comanda(?)", String.class, other))
        .isEqualTo(prefix + "1");
    assertThat(
            jdbc.queryForObject(
                "SELECT ultimo_numero FROM correlativos_comanda WHERE sucursal_id=? AND fecha=?",
                Long.class,
                branch,
                today.minusDays(1)))
        .isEqualTo(500);
  }

  @Test
  void allTicketsCanBePagedFilteredAndReadWithBranchAndRoleProtection() throws Exception {
    long category =
        jdbc.queryForObject("SELECT categoria_id FROM productos WHERE id=?", Long.class, product);
    for (int n = 0; n < 26; n++) {
      if (n > 0) {
        product =
            jdbc.queryForObject(
                "INSERT INTO productos(categoria_id,codigo,nombre) VALUES(?,?,?) RETURNING id",
                Long.class,
                category,
                "EXP-" + suffix + "-" + n,
                "Producto exportado " + n);
        jdbc.update(
            "INSERT INTO productos_sucursal(sucursal_id,producto_id,precio_venta) VALUES(?,?,25.10)",
            branch,
            product);
        recipe =
            jdbc.queryForObject(
                "INSERT INTO recetas(producto_id,version) VALUES(?,1) RETURNING id",
                Long.class,
                product);
        jdbc.update(
            "INSERT INTO recetas_escandallo(receta_id,insumo_id,cantidad_neta,aplica_modalidad) VALUES(?,?,0.25,'TODAS')",
            recipe,
            cooked);
        jdbc.update("UPDATE recetas SET estado='PUBLICADA' WHERE id=?", recipe);
      }
      sales.checkout(input(UUID.randomUUID(), 1, "50.00", "SALON"));
    }
    var account = login(ownerName);
    String date = java.time.LocalDate.now(java.time.ZoneId.of("America/La_Paz")).toString();
    String path = "/api/v1/reports/counter/" + branch;
    var page =
        json.readTree(
            mvc.perform(
                    get(path + "/tickets")
                        .session(account.session())
                        .param("from", date)
                        .param("to", date)
                        .param("page", "1"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    assertThat(page.get("total").asText()).isEqualTo("26");
    assertThat(page.get("items").size()).isEqualTo(2);
    var filtered =
        json.readTree(
            mvc.perform(
                    get(path + "/tickets")
                        .session(account.session())
                        .param("from", date)
                        .param("to", date)
                        .param("number", "0001"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    assertThat(filtered.get("items").size()).isEqualTo(1);
    String key = filtered.get("items").get(0).get("key").asText();
    var detail =
        json.readTree(
            mvc.perform(get(path + "/tickets/" + key).session(account.session()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    assertThat(detail.get("ticket").get("lines").size()).isEqualTo(1);
    assertThat(detail.toString()).doesNotContain("supplyCost", "costo_unitario");
    mvc.perform(get(path + "/tickets/" + UUID.randomUUID()).session(account.session()))
        .andExpect(status().isNotFound());
    mvc.perform(
            get("/api/v1/reports/counter/" + other + "/tickets/" + key).session(account.session()))
        .andExpect(status().isForbidden());
    var report =
        json.readTree(
            mvc.perform(
                    get(path)
                        .session(account.session())
                        .param("from", date)
                        .param("to", date)
                        .param("export", "true"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    assertThat(report.get("total").asText()).isEqualTo("652.60");
    assertThat(report.get("products").size()).isEqualTo(26);
    var denied = login(cashierName);
    mvc.perform(get(path + "/tickets/" + key).session(denied.session()))
        .andExpect(status().isForbidden());
    mvc.perform(get(path + "/tickets/" + key)).andExpect(status().isUnauthorized());
  }

  @Test
  void printedMenuUsesCurrentPublishedLocalPricesWithoutCostsOrStock() throws Exception {
    var account = login(ownerName);
    String path = "/api/v1/catalog/" + branch + "/printed-menu";
    var menu =
        json.readTree(
            mvc.perform(get(path).session(account.session()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    assertThat(menu.get("items").size()).isEqualTo(1);
    jdbc.update(
        "UPDATE productos_sucursal SET precio_venta=21.75 WHERE sucursal_id=? AND producto_id=?",
        branch,
        product);
    menu =
        json.readTree(
            mvc.perform(get(path).session(account.session()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    assertThat(menu.get("items").get(0).get("price").asText()).isEqualTo("21.75");
    assertThat(menu.toString()).doesNotContain("stock_actual", "costo", "recipeId");
    jdbc.update(
        "UPDATE productos_sucursal SET activo=false WHERE sucursal_id=? AND producto_id=?",
        branch,
        product);
    var inactive =
        json.readTree(
            mvc.perform(get(path).session(account.session()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    assertThat(inactive.get("items").size()).isZero();
    var denied = login(cashierName);
    mvc.perform(get(path).session(denied.session())).andExpect(status().isForbidden());
    mvc.perform(get(path)).andExpect(status().isUnauthorized());
  }

  @Test
  void ricePurchasesAndPortionsKeepOneKilogramBalanceWithoutDoubleConsumption() {
    long category =
        jdbc.queryForObject("SELECT categoria_id FROM insumos WHERE id=?", Long.class, raw);
    long kg = jdbc.queryForObject("SELECT id FROM unidades_medida WHERE codigo='KG'", Long.class);
    long rice =
        ingredientReferences
            .create(
                scope,
                new com.spiedopos.inventory.domain.reference.IngredientData.Input(
                    "ARROZ-" + suffix,
                    "Arroz por peso " + suffix,
                    null,
                    Long.toString(category),
                    Long.toString(kg),
                    "CRUDO",
                    true,
                    null))
            .id();
    long pack =
        jdbc.queryForObject(
            "SELECT id FROM insumo_presentaciones WHERE insumo_id=? AND unidad_compra_id=? AND factor_a_unidad_base=1 ORDER BY id LIMIT 1",
            Long.class,
            rice,
            kg);
    var arrival = purchaseTotal(rice, pack, "20", "160");
    var received = purchases.receive(scope, arrival);
    assertThat(received.lines().getFirst().baseQuantity()).isEqualByComparingTo("20");
    assertThat(balance(rice)).isEqualByComparingTo("20");
    purchases.receive(scope, arrival);
    assertThat(balance(rice)).isEqualByComparingTo("20");
    jdbc.update("UPDATE recetas SET estado='RETIRADA' WHERE id=?", recipe);
    recipe =
        jdbc.queryForObject(
            "INSERT INTO recetas(producto_id,version) VALUES(?,2) RETURNING id",
            Long.class,
            product);
    jdbc.update(
        "INSERT INTO recetas_escandallo(receta_id,insumo_id,cantidad_neta,aplica_modalidad) VALUES(?,?,0.06,'TODAS')",
        recipe,
        rice);
    jdbc.update("UPDATE recetas SET estado='PUBLICADA' WHERE id=?", recipe);
    var firstInput = input(UUID.randomUUID(), 1, "50", "SALON");
    var first = sales.checkout(firstInput);
    assertThat(balance(rice)).isEqualByComparingTo("19.94");
    jdbc.update("UPDATE recetas SET estado='RETIRADA' WHERE id=?", recipe);
    recipe =
        jdbc.queryForObject(
            "INSERT INTO recetas(producto_id,version) VALUES(?,3) RETURNING id",
            Long.class,
            product);
    jdbc.update(
        "INSERT INTO recetas_escandallo(receta_id,insumo_id,cantidad_neta,aplica_modalidad) VALUES(?,?,0.10,'TODAS')",
        recipe,
        rice);
    jdbc.update("UPDATE recetas SET estado='PUBLICADA' WHERE id=?", recipe);
    sales.checkout(input(UUID.randomUUID(), 1, "50", "SALON"));
    sales.checkout(firstInput);
    assertThat(balance(rice)).isEqualByComparingTo("19.84");
    assertThat(
            jdbc.queryForObject(
                "SELECT sum(c.cantidad*c.costo_unitario_aplicado) FROM orden_consumos c JOIN orden_detalles d ON d.id=c.orden_detalle_id WHERE d.orden_id=? AND c.insumo_id=?",
                BigDecimal.class,
                first.orderId(),
                rice))
        .isEqualByComparingTo("0.48");
    var ten = purchases.receive(scope, purchaseTotal(rice, pack, "10", "100"));
    assertThat(balance(rice)).isEqualByComparingTo("29.84");
    assertThat(
            jdbc.queryForObject(
                "SELECT costo_unitario_promedio FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=?",
                BigDecimal.class,
                branch,
                rice))
        .isEqualByComparingTo("8.670241");
    var fifty = purchases.receive(scope, purchaseTotal(rice, pack, "50", "500"));
    assertThat(ten.lines().getFirst().baseQuantity()).isEqualByComparingTo("10");
    assertThat(fifty.lines().getFirst().baseQuantity()).isEqualByComparingTo("50");
    assertThat(balance(rice)).isEqualByComparingTo("79.84");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM movimientos_inventario WHERE sucursal_id=? AND insumo_id=? AND tipo_movimiento='COMPRA_PROVEEDOR'",
                Long.class,
                branch,
                rice))
        .isEqualTo(3);
  }

  List<Object> parallel(Callable<?> first, Callable<?> second) throws Exception {
    var start = new CountDownLatch(1);
    var pool = Executors.newFixedThreadPool(2);
    try {
      var a = pool.submit(() -> call(start, first));
      var b = pool.submit(() -> call(start, second));
      start.countDown();
      return List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS));
    } finally {
      pool.shutdownNow();
    }
  }

  Object call(CountDownLatch start, Callable<?> action) {
    try {
      start.await();
      return action.call();
    } catch (Exception ex) {
      return ex;
    }
  }

  com.spiedopos.purchasing.domain.PurchaseData.Input purchaseTotal(
      long ingredient, long pack, String quantity, String total) {
    return new com.spiedopos.purchasing.domain.PurchaseData.Input(
        UUID.randomUUID().toString(),
        null,
        java.time.LocalDate.now(java.time.ZoneId.of("America/La_Paz")),
        null,
        List.of(
            new com.spiedopos.purchasing.domain.PurchaseData.LineInput(
                Long.toString(ingredient), Long.toString(pack), quantity, null, "1", total)));
  }

  @Test
  void declaredPurchaseTotalSurvivesUnitRoundingAndConnectsStockDebtCorrectionsAndDashboard()
      throws Exception {
    long pack = presentation(potato, "Base exacta", "1");
    var command = purchaseTotal(potato, pack, "20000", "100.01");
    var results =
        parallel(() -> purchases.receive(scope, command), () -> purchases.receive(scope, command));
    assertThat(results)
        .allMatch(com.spiedopos.purchasing.domain.PurchaseData.Receipt.class::isInstance);
    var purchase = purchases.receive(scope, command);
    var line = purchase.lines().getFirst();
    assertThat(line.unitPrice()).isEqualByComparingTo("0.005001");
    assertThat(line.total()).isEqualByComparingTo("100.01");
    assertThat(
            line.quantity().multiply(line.unitPrice()).setScale(2, java.math.RoundingMode.HALF_UP))
        .isEqualByComparingTo("100.02");
    assertThat(balance(potato)).isEqualByComparingTo("20010");
    assertThat(dashboard.read(scope, todayPeriod()).totals().purchases())
        .isEqualByComparingTo("100.01");
    assertThat(dashboard.read(scope, todayPeriod()).days().getFirst().purchases())
        .isEqualByComparingTo("100.01");
    assertThat(dashboard.read(scope, todayPeriod()).totals().expenses()).isZero();
    assertThat(dashboard.read(scope, todayPeriod()).totals().result()).isZero();
    assertThat(purchaseCorrections.detail(scope, purchase.id()).pending())
        .isEqualByComparingTo("100.01");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM movimientos_inventario WHERE compra_detalle_id=?",
                Long.class,
                line.id()))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM movimientos_caja WHERE sucursal_id=?", Long.class, branch))
        .isZero();
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE compra_detalles SET importe_total_declarado=90 WHERE id=?", line.id()))
        .hasMessageContaining("inmutable");
    // Se cobra el importe declarado, no el producto del costo aproximado.
    administrativePayments.act(scope, paymentCommand("PURCHASE", purchase.id(), "100.01", "BANCO"));
    assertThat(purchaseCorrections.detail(scope, purchase.id()).pending()).isZero();
    purchaseCorrections.correct(
        scope,
        purchase.id(),
        new com.spiedopos.purchasing.infrastructure.receiving.PurchaseCorrectionStore.Input(
            UUID.randomUUID().toString(),
            "PRECIO",
            Long.toString(line.id()),
            null,
            "120.01",
            "20000",
            "Importe corregido",
            null));
    assertThat(purchaseCorrections.detail(scope, purchase.id()).pending())
        .isEqualByComparingTo("20");
    assertThat(dashboard.read(scope, todayPeriod()).totals().purchases())
        .isEqualByComparingTo("120.01");
    purchaseCorrections.correct(scope, purchase.id(), returnLine(line.id(), "20000"));
    assertThat(purchaseCorrections.detail(scope, purchase.id()).currentTotal()).isZero();
    assertThat(purchaseCorrections.detail(scope, purchase.id()).credit())
        .isEqualByComparingTo("100.01");
    assertThat(balance(potato)).isEqualByComparingTo("10");
    assertThat(purchaseStore.get(scope, purchase.id()).total()).isEqualByComparingTo("100.01");
    assertThat(dashboard.read(scope, todayPeriod()).totals().purchases()).isZero();
  }

  @Test
  void totalPurchaseHttpRejectsAmbiguousAmountsAndPreservesExplicitZeroAndScope() throws Exception {
    long pack = presentation(potato, "Base HTTP", "1");
    var account = login(ownerName);
    var command = purchaseTotal(potato, pack, "3", "100.00");
    String path = "/api/v1/purchasing/" + branch;
    mvc.perform(
            post(path)
                .session(account.session())
                .header("X-CSRF-TOKEN", account.token())
                .contentType("application/json")
                .content(json.writeValueAsString(command)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value("100.00"));
    mvc.perform(
            post(path)
                .session(account.session())
                .contentType("application/json")
                .content(json.writeValueAsString(command)))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/v1/purchasing/" + other)
                .session(account.session())
                .header("X-CSRF-TOKEN", account.token())
                .contentType("application/json")
                .content(json.writeValueAsString(command)))
        .andExpect(status().isForbidden());
    var mixed =
        new com.spiedopos.purchasing.domain.PurchaseData.Input(
            UUID.randomUUID().toString(),
            null,
            command.date(),
            null,
            List.of(
                new com.spiedopos.purchasing.domain.PurchaseData.LineInput(
                    Long.toString(potato), Long.toString(pack), "3", "20", "1", "100")));
    mvc.perform(
            post(path)
                .session(account.session())
                .header("X-CSRF-TOKEN", account.token())
                .contentType("application/json")
                .content(json.writeValueAsString(mixed)))
        .andExpect(status().isBadRequest());
    for (String total : List.of("-1", "1.001", "", "10000000000")) {
      assertThatThrownBy(() -> purchases.receive(scope, purchaseTotal(potato, pack, "3", total)))
          .isInstanceOf(BusinessException.class);
    }
    assertThatThrownBy(() -> purchases.receive(scope, purchaseTotal(potato, pack, "50000", "0.01")))
        .isInstanceOf(BusinessException.class);
    var free = purchases.receive(scope, purchaseTotal(potato, pack, "1", "0"));
    assertThat(free.total()).isZero();
    assertThat(balance(potato)).isEqualByComparingTo("14");
  }

  long question(String name, int minimum, int maximum) {
    var result =
        options.group(
            scope,
            product,
            null,
            new com.spiedopos.catalog.domain.ProductOptions.GroupInput(
                name, minimum, maximum, Long.toString(options.get(scope, product).revision())));
    return result.groups().stream()
        .filter(g -> g.name().equals(name) && g.active())
        .findFirst()
        .orElseThrow()
        .id();
  }

  long groupedOption(
      String name, String kind, long group, Long added, String quantity, Long replaced) {
    var result =
        options.save(
            scope,
            product,
            null,
            new com.spiedopos.catalog.domain.ProductOptions.Input(
                name,
                kind,
                null,
                added == null ? null : added.toString(),
                quantity,
                Long.toString(group),
                replaced == null ? null : replaced.toString()));
    return result.options().stream()
        .filter(o -> o.name().equals(name) && o.active())
        .findFirst()
        .orElseThrow()
        .id();
  }

  Checkout configuredSale(String price, List<String> selected) {
    var quote =
        reads.quote(
            branch,
            "SALON",
            List.of(
                new LineInput(
                    Long.toString(product),
                    1,
                    UUID.randomUUID().toString(),
                    selected,
                    price,
                    Long.toString(
                        jdbc.queryForObject(
                            "SELECT revision_precio FROM productos_sucursal WHERE sucursal_id=? AND producto_id=?",
                            Long.class,
                            branch,
                            product)),
                    Long.toString(options.get(scope, product).revision()))),
            false);
    var l = quote.lines().getFirst();
    return new Checkout(
        UUID.randomUUID().toString(),
        Long.toString(branch),
        Long.toString(turn.id()),
        "SALON",
        List.of(
            new SaleLine(
                Long.toString(product),
                1,
                l.unitPrice().toPlainString(),
                Long.toString(recipe),
                l.lineId(),
                selected,
                l.pricingRevision().toString(),
                l.optionRevision().toString())),
        Long.toString(method),
        "100",
        null);
  }

  @Test
  void requiredQuestionsAndSubstitutionConsumeOnlyTheChosenSideAndFreezeSpecifications()
      throws Exception {
    long category =
        jdbc.queryForObject("SELECT categoria_id FROM insumos WHERE id=?", Long.class, potato);
    long kg = jdbc.queryForObject("SELECT id FROM unidades_medida WHERE codigo='KG'", Long.class);
    long noodles = ingredient(category, kg, "Fideo", "CRUDO");
    opening(noodles, "2", "12");
    long group = question("Acompañamiento", 1, 1);
    long rice = groupedOption("Papas", "PREFERENCIA", group, null, null, null);
    long pasta = groupedOption("Fideo", "SUSTITUIR", group, noodles, "0.10", potato);
    assertThatThrownBy(() -> configuredSale("25.10", List.of()))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(
            () -> configuredSale("25.10", List.of(Long.toString(rice), Long.toString(pasta))))
        .isInstanceOf(BusinessException.class);
    var command = configuredSale("25.10", List.of(Long.toString(pasta)));
    var sold = sales.checkout(command);
    assertThat(balance(potato)).isEqualByComparingTo("10");
    assertThat(balance(noodles)).isEqualByComparingTo("1.90");
    assertThat(balance(cooked)).isEqualByComparingTo("9.75");
    assertThat(sold.hideOrderOptions()).isTrue();
    assertThat(sold.lines().getFirst().options().getFirst().groupName())
        .isEqualTo("Acompañamiento");
    assertThat(
            jdbc.queryForObject(
                "SELECT sum(cantidad) FROM orden_consumos WHERE insumo_id=? AND orden_detalle_id IN(SELECT id FROM orden_detalles WHERE orden_id=?)",
                BigDecimal.class,
                noodles,
                sold.orderId()))
        .isEqualByComparingTo("0.10");
    options.group(
        scope,
        product,
        group,
        new com.spiedopos.catalog.domain.ProductOptions.GroupInput(
            "Nueva pregunta", 0, 1, Long.toString(options.get(scope, product).revision())));
    assertThat(sales.checkout(command).lines().getFirst().options().getFirst().groupName())
        .isEqualTo("Acompañamiento");
    assertThat(operations.requestPrint(sold.operationId(), UUID.randomUUID()).hideOrderOptions())
        .isTrue();
    assertThat(balance(noodles)).isEqualByComparingTo("1.90");
    var account = login(ownerName);
    var operational =
        json.readTree(
            mvc.perform(get("/api/v1/counter/" + branch + "/orders"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    assertThat(operational.get("total").asText()).isEqualTo("1");
    assertThat(operational.findValue("groupName").asText()).isEqualTo("Acompañamiento");
    for (String privateField :
        List.of(
            "unitPrice",
            "received",
            "paymentMethod",
            "payments",
            "address",
            "key",
            "operationId",
            "cost")) assertThat(operational.findValue(privateField)).isNull();
    mvc.perform(get("/api/v1/counter/" + branch + "/orders").param("from", "1900-01-01"))
        .andExpect(status().isOk());
    mvc.perform(get("/api/v1/counter/" + other + "/orders"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value("0"));
    mvc.perform(
            get("/api/v1/reports/counter/" + branch + "/tickets/" + sold.operationId())
                .session(account.session()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ticket.lines[0].options[0].name").value("Fideo"));
  }

  @Test
  void alternativeSideKeepsProductAvailableWithoutBaseSideStockAndCannotOversellSubstitute() {
    long category =
        jdbc.queryForObject("SELECT categoria_id FROM insumos WHERE id=?", Long.class, potato);
    long kg = jdbc.queryForObject("SELECT id FROM unidades_medida WHERE codigo='KG'", Long.class);
    long noodles = ingredient(category, kg, "Fideos", "CRUDO");
    opening(noodles, "0.10", "10");
    jdbc.update(
        "INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,motivo,clave_idempotencia) VALUES(?,?,?,'AJUSTE_NEGATIVO',10,'Conteo documentado',gen_random_uuid())",
        branch,
        potato,
        owner);
    long group = question("Acompañamiento", 1, 1);
    long pasta = groupedOption("Fideo", "SUSTITUIR", group, noodles, "0.10", potato);
    assertThat(reads.menu(branch, "", "", "SALON", 0, 24).items().getFirst().available()).isTrue();
    var one = configuredSale("25.10", List.of(Long.toString(pasta)));
    sales.checkout(one);
    assertThat(balance(noodles)).isZero();
    assertThat(balance(potato)).isZero();
    assertThatThrownBy(() -> configuredSale("25.10", List.of(Long.toString(pasta))))
        .isInstanceOf(BusinessException.class);
    assertThat(orderCount()).isEqualTo(1);
  }

  @Test
  void variablePricesValidateRangeRevisionsAndPreserveActualTotalsInReceiptAndReports()
      throws Exception {
    var ownerSession = login(ownerName);
    String path = "/api/v1/catalog/" + branch + "/products/" + product + "/pricing";
    var policy =
        Map.of(
            "variable",
            true,
            "minimum",
            "80",
            "maximum",
            "85",
            "quickPrices",
            List.of("80", "85"),
            "offered",
            true,
            "revision",
            "1");
    mvc.perform(
            put(path)
                .session(ownerSession.session())
                .header("X-CSRF-TOKEN", ownerSession.token())
                .contentType("application/json")
                .content(json.writeValueAsString(policy)))
        .andExpect(status().isOk());
    mvc.perform(get("/api/v1/counter/" + branch + "/products/" + product))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.pricing.variable").value(true));
    mvc.perform(get("/api/v1/counter/" + other + "/products/" + product))
        .andExpect(status().isNotFound());
    var chosen = configuredSale("82.50", List.of());
    var results = parallel(() -> sales.checkout(chosen), () -> sales.checkout(chosen));
    assertThat(results).allMatch(Receipt.class::isInstance);
    var sold = (Receipt) results.getFirst();
    assertThat(sold.total()).isEqualByComparingTo("82.50");
    assertThat(sold.change()).isEqualByComparingTo("17.50");
    assertThat(balance(cooked)).isEqualByComparingTo("9.75");
    assertThat(dashboard.read(scope, todayPeriod()).totals().sales()).isEqualByComparingTo("82.50");
    assertThatThrownBy(() -> configuredSale("79.99", List.of()))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> configuredSale("85.01", List.of()))
        .isInstanceOf(BusinessException.class);
    var waiting = configuredSale("80", List.of());
    jdbc.update(
        "UPDATE productos_sucursal SET precio_maximo=86 WHERE sucursal_id=? AND producto_id=?",
        branch,
        product);
    assertThatThrownBy(() -> sales.checkout(waiting))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("configuración");
    assertThat(sales.checkout(chosen).total()).isEqualByComparingTo("82.50");
    assertThat(orderCount()).isEqualTo(1);
    mvc.perform(get("/api/v1/catalog/" + branch + "/printed-menu").session(ownerSession.session()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].variable").value(true))
        .andExpect(jsonPath("$.items[0].minimum").value("80.00"));
    var denied = login(cashierName);
    mvc.perform(
            put(path)
                .session(denied.session())
                .header("X-CSRF-TOKEN", denied.token())
                .contentType("application/json")
                .content(json.writeValueAsString(policy)))
        .andExpect(status().isForbidden());
    mvc.perform(
            put(path)
                .session(ownerSession.session())
                .contentType("application/json")
                .content(json.writeValueAsString(policy)))
        .andExpect(status().isForbidden());
    mvc.perform(
            get("/api/v1/catalog/" + other + "/products/" + product + "/pricing")
                .session(ownerSession.session()))
        .andExpect(status().isForbidden());
    var fixed =
        new com.spiedopos.catalog.infrastructure.ProductPricingController.Input(
            false,
            "90.00",
            null,
            null,
            List.of(),
            true,
            Long.toString(
                jdbc.queryForObject(
                    "SELECT revision_precio FROM productos_sucursal WHERE sucursal_id=? AND producto_id=?",
                    Long.class,
                    branch,
                    product)));
    mvc.perform(
            put(path)
                .session(ownerSession.session())
                .header("X-CSRF-TOKEN", ownerSession.token())
                .contentType("application/json")
                .content(json.writeValueAsString(fixed)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.variable").value(false));
    assertThat(reads.menu(branch, "", "", "SALON", 0, 24).items().getFirst().pricing().variable())
        .isFalse();
    assertThat(sales.checkout(chosen).total()).isEqualByComparingTo("82.50");
  }

  @Test
  void mandatoryConfigurationChangesRejectStalePreparationsAndDisablingPreservesOldSales()
      throws Exception {
    long group = question("Presa", 1, 1);
    long breast = groupedOption("Pechuga", "PREFERENCIA", group, null, null, null);
    var command = configuredSale("25.10", List.of(Long.toString(breast)));
    options.group(
        scope,
        product,
        group,
        new com.spiedopos.catalog.domain.ProductOptions.GroupInput(
            "Presa elegida", 1, 1, Long.toString(options.get(scope, product).revision())));
    assertThatThrownBy(() -> sales.checkout(command))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("configuración");
    assertThat(orderCount()).isZero();
    var current = configuredSale("25.10", List.of(Long.toString(breast)));
    var sold = sales.checkout(current);
    options.enable(
        scope,
        product,
        new com.spiedopos.catalog.domain.ProductOptions.EnabledInput(
            false, Long.toString(options.get(scope, product).revision())));
    assertThat(reads.menu(branch, "", "", "SALON", 0, 24).items().getFirst().options()).isEmpty();
    assertThatThrownBy(() -> configuredSale("25.10", List.of(Long.toString(breast))))
        .isInstanceOf(BusinessException.class);
    assertThat(sales.checkout(current).orderId()).isEqualTo(sold.orderId());
    assertThat(configuredSale("25.10", List.of()).lines()).hasSize(1);
  }

  private com.spiedopos.payments.infrastructure.counter.AdministrativePaymentsStore.Input
      originPayment(long doc, String amount, String origin, String file) {
    return new com.spiedopos.payments.infrastructure.counter.AdministrativePaymentsStore.Input(
        UUID.randomUUID().toString(),
        "EXPENSE",
        Long.toString(doc),
        amount,
        origin,
        origin.startsWith("BANK_") && file == null ? "Transferencia aislada" : null,
        "Pago documentado",
        null,
        file);
  }

  private BigDecimal expected(long id, String mode) {
    return jdbc.queryForObject(
        "SELECT monto_esperado FROM v_saldos_turno_medios WHERE turno_caja_id=? AND tipo_agrupacion=?",
        BigDecimal.class,
        id,
        mode);
  }

  @Test
  void fourOriginsSeparateCashAndQrAndExternalMoneyWithoutRepeatingExpenses() throws Exception {
    var doc = expenses.create(scope, expense(UUID.randomUUID(), "40", "PENDIENTE"));
    for (String origin : List.of("CASH_BOX", "BANK_BOX", "BANK_EXTERNAL", "CASH_EXTERNAL")) {
      var command = originPayment(doc.id(), "10", origin, null);
      administrativePayments.act(scope, command);
      administrativePayments.act(scope, command);
    }
    assertThat(expected(turn.id(), "EFECTIVO")).isEqualByComparingTo("90");
    assertThat(expected(turn.id(), "QR")).isEqualByComparingTo("-10");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM tesoreria_movimientos WHERE sucursal_id=?",
                Long.class,
                branch))
        .isEqualTo(4);
    assertThat(dashboard.read(scope, todayPeriod()).totals().expenses()).isEqualByComparingTo("40");
    assertThat(administrativePayments.payables(scope, 0).items()).isEmpty();
    assertThat(
            administrativePayments
                .history(scope, todayPeriod().from().toString(), todayPeriod().to().toString(), 0)
                .items())
        .hasSize(4);
    cashAdapter.close(scope, turn.id(), new CounterCashAdapter.Counts("90", "-10", "0", "0", null));
    assertThat(
            jdbc.queryForObject(
                "SELECT sum(abs(diferencia)) FROM arqueos_medios_pago WHERE turno_caja_id=?",
                BigDecimal.class,
                turn.id()))
        .isZero();
  }

  @Test
  void paymentsBeforeOpeningRespectPhysicalCountAndAttachOnlyOnce() throws Exception {
    cashAdapter.close(scope, turn.id(), new CounterCashAdapter.Counts("100", "0", "0", "0", null));
    var doc = expenses.create(scope, expense(UUID.randomUUID(), "35", "PENDIENTE"));
    administrativePayments.act(scope, originPayment(doc.id(), "20", "CASH_BOX", null));
    administrativePayments.act(scope, originPayment(doc.id(), "15", "BANK_BOX", null));
    var key = UUID.randomUUID();
    var next = cash.open(branch, new BigDecimal("80"), key);
    cash.open(branch, new BigDecimal("80"), key);
    assertThat(expected(next.id(), "EFECTIVO")).isEqualByComparingTo("80");
    assertThat(expected(next.id(), "QR")).isEqualByComparingTo("-15");
    assertThat(
            jdbc.queryForObject(
                "SELECT monto_apertura FROM turnos_caja WHERE id=?", BigDecimal.class, next.id()))
        .isEqualByComparingTo("100");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM tesoreria_movimientos WHERE turno_caja_id=?",
                Long.class,
                next.id()))
        .isEqualTo(2);
    assertThat(expected(turn.id(), "EFECTIVO")).isEqualByComparingTo("100");
  }

  @Test
  void concurrentNewCashPaymentsCannotOverdrawAndReversalRestoresItsQrOrigin() throws Exception {
    var doc = expenses.create(scope, expense(UUID.randomUUID(), "200", "PENDIENTE"));
    var results =
        parallel(
            () ->
                administrativePayments.act(scope, originPayment(doc.id(), "80", "CASH_BOX", null)),
            () ->
                administrativePayments.act(scope, originPayment(doc.id(), "80", "CASH_BOX", null)));
    assertThat(
            results.stream()
                .filter(com.spiedopos.platform.api.OperationJournal.Result.class::isInstance)
                .count())
        .isEqualTo(1);
    assertThat(expected(turn.id(), "EFECTIVO")).isEqualByComparingTo("20");
    var paid = administrativePayments.act(scope, originPayment(doc.id(), "10", "BANK_BOX", null));
    assertThatThrownBy(
            () -> paymentCorrections.act(scope, recovery("REVERSE", paid.id(), null, "REGISTRO")))
        .isInstanceOf(Exception.class);
    var correction =
        new com.spiedopos.payments.infrastructure.counter.PaymentCorrectionStore.Input(
            UUID.randomUUID().toString(),
            "REVERSE",
            Long.toString(paid.id()),
            null,
            "BANK_BOX",
            "Recuperado en QR",
            "Transferencia",
            null);
    paymentCorrections.act(scope, correction);
    paymentCorrections.act(scope, correction);
    assertThat(expected(turn.id(), "QR")).isZero();
    assertThat(
            paymentCorrections
                .recoveries(
                    scope, todayPeriod().from().toString(), todayPeriod().to().toString(), 0)
                .getFirst()
                .mode())
        .isEqualTo("BANK_BOX");
    assertThat(expected(turn.id(), "EFECTIVO")).isEqualByComparingTo("20");
  }

  @Autowired com.spiedopos.payments.infrastructure.counter.PaymentReceipts evidence;

  @Test
  void receiptIsAuthorizedBoundAtomicallyAndCannotBeReusedAcrossPayments() throws Exception {
    var pdf =
        "%PDF-1.4\n1 0 obj<</Type/Catalog>>endobj\n%%EOF"
            .getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    var uploaded = evidence.upload(scope, "recibo.pdf", pdf);
    var doc = expenses.create(scope, expense(UUID.randomUUID(), "20", "PENDIENTE"));
    var paid =
        administrativePayments.act(
            scope, originPayment(doc.id(), "10", "BANK_EXTERNAL", uploaded.id().toString()));
    assertThat(evidence.get(scope, uploaded.id()).bytes()).isEqualTo(pdf);
    assertThatThrownBy(
            () ->
                administrativePayments.act(
                    scope,
                    originPayment(doc.id(), "10", "BANK_EXTERNAL", uploaded.id().toString())))
        .isInstanceOf(Exception.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT sum(monto) FROM pagos_administrativos WHERE gasto_id=?",
                BigDecimal.class,
                doc.id()))
        .isEqualByComparingTo("10");
    var account = login(ownerName);
    String path = "/api/v1/payments/administration/" + branch + "/receipts/" + uploaded.id();
    mvc.perform(get(path)).andExpect(status().isUnauthorized());
    mvc.perform(get(path).session(account.session()))
        .andExpect(status().isOk())
        .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    mvc.perform(get(path.replace("/" + branch + "/", "/" + other + "/")).session(account.session()))
        .andExpect(status().isForbidden());
    assertThatThrownBy(() -> evidence.upload(scope, "trampa.pdf", "<script>x</script>".getBytes()))
        .isInstanceOf(BusinessException.class);
    assertThat(
            administrativePayments
                .history(scope, todayPeriod().from().toString(), todayPeriod().to().toString(), 0)
                .items()
                .getFirst()
                .receiptId())
        .isEqualTo(uploaded.id());
  }

  @Test
  void wholeUnitChickenConsumesHalfQuarterAndEighthWithoutRoundingOrDuplicateSales() {
    BigDecimal remaining = new BigDecimal("10");
    int version = 1;
    for (String fraction : List.of("0.5", "0.25", "0.125")) {
      jdbc.update(
          "UPDATE recetas SET estado='RETIRADA' WHERE producto_id=? AND estado='PUBLICADA'",
          product);
      long next =
          jdbc.queryForObject(
              "INSERT INTO recetas(producto_id,version) VALUES(?,?) RETURNING id",
              Long.class,
              product,
              ++version);
      jdbc.update(
          "INSERT INTO recetas_escandallo(receta_id,insumo_id,cantidad_neta,aplica_modalidad) VALUES(?,?,?,'TODAS')",
          next,
          cooked,
          new BigDecimal(fraction));
      jdbc.update("UPDATE recetas SET estado='PUBLICADA' WHERE id=?", next);
      recipe = next;
      var sale = input(UUID.randomUUID(), 1, "50", "SALON");
      sales.checkout(sale);
      sales.checkout(sale);
      remaining = remaining.subtract(new BigDecimal(fraction));
      assertThat(balance(cooked)).isEqualByComparingTo(remaining);
    }
    assertThat(balance(cooked)).isEqualByComparingTo("9.125");
  }

  @Test
  void receiptUploadRejectsMissingCsrfCashierAndDamagedImages() throws Exception {
    var ownerSession = login(ownerName);
    var cashierSession = login(cashierName);
    String path = "/api/v1/payments/administration/" + branch + "/receipts";
    var image = new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_RGB);
    var stream = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(image, "png", stream);
    var file =
        new org.springframework.mock.web.MockMultipartFile(
            "file", "recibo.png", "image/png", stream.toByteArray());
    mvc.perform(multipart(path).file(file).session(ownerSession.session()))
        .andExpect(status().isForbidden());
    mvc.perform(
            multipart(path)
                .file(file)
                .session(cashierSession.session())
                .header("X-CSRF-TOKEN", cashierSession.token()))
        .andExpect(status().isForbidden());
    mvc.perform(
            multipart(path)
                .file(file)
                .session(ownerSession.session())
                .header("X-CSRF-TOKEN", ownerSession.token()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.type").value("image/png"));
    byte[] broken = {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a};
    mvc.perform(
            multipart(path)
                .file(
                    new org.springframework.mock.web.MockMultipartFile(
                        "file", "daniado.png", "image/png", broken))
                .session(ownerSession.session())
                .header("X-CSRF-TOKEN", ownerSession.token()))
        .andExpect(status().isBadRequest());
    assertThatThrownBy(() -> evidence.upload(scope, "muy-grande.pdf", new byte[5242881]))
        .isInstanceOf(BusinessException.class);
  }

  private Checkout flexibleSale(int count) {
    var quote =
        reads.quote(
            branch,
            "PARA_LLEVAR",
            List.of(
                new LineInput(
                    Long.toString(product), count, UUID.randomUUID().toString(), List.of())),
            false);
    var line = quote.lines().getFirst();
    return new Checkout(
        UUID.randomUUID().toString(),
        Long.toString(branch),
        Long.toString(turn.id()),
        "PARA_LLEVAR",
        List.of(
            new SaleLine(
                Long.toString(product),
                count,
                line.unitPrice().toPlainString(),
                line.recipeId() == null ? null : line.recipeId().toString(),
                line.lineId(),
                List.of(),
                line.pricingRevision().toString(),
                line.optionRevision().toString(),
                line.inventoryRevision())),
        Long.toString(method),
        "200",
        null);
  }

  @Test
  void productWithoutRecipeCanBeSoldPrintedAndIncludedInCashFlow() {
    jdbc.update("UPDATE recetas SET estado='RETIRADA' WHERE id=?", recipe);
    assertThat(reads.menu(branch, "", "", "PARA_LLEVAR", 0, 24).items().getFirst().available())
        .isTrue();
    var command = flexibleSale(1);
    var sold = sales.checkout(command);
    assertThat(sales.checkout(command).orderId()).isEqualTo(sold.orderId());
    assertThat(sold.lines().getFirst().recipeId()).isNull();
    assertThat(sold.total()).isEqualByComparingTo("25.10");
    assertThat(balance(cooked)).isEqualByComparingTo("10");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM orden_consumos WHERE orden_detalle_id IN(SELECT id FROM orden_detalles WHERE orden_id=?)",
                Long.class,
                sold.orderId()))
        .isZero();
    assertThat(dashboard.read(scope, todayPeriod()).moneyFlow().result())
        .isEqualByComparingTo("25.10");
  }

  @Test
  void onePlateConsumesOnlyAutomaticIngredientsAndFreezesPolicy() {
    jdbc.update("UPDATE insumos SET control_stock='MANUAL' WHERE id=?", potato);
    var command = flexibleSale(2);
    sales.checkout(command);
    assertThat(balance(potato)).isEqualByComparingTo("10");
    assertThat(balance(cooked)).isEqualByComparingTo("9.5");
    assertThat(balance(box)).isEqualByComparingTo("18");
    jdbc.update("UPDATE insumos SET control_stock='SIN_CONTROL' WHERE id=?", cooked);
    assertThat(sales.checkout(command).total()).isEqualByComparingTo("50.20");
    var stale = flexibleSale(1);
    jdbc.update("UPDATE insumos SET control_stock='AUTOMATICO' WHERE id=?", cooked);
    assertThatThrownBy(() -> sales.checkout(stale))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("inventario");
  }

  @Test
  void untrackedPurchaseAndItsReturnPreserveMoneyButDoNotTouchInventory() throws Exception {
    jdbc.update("UPDATE insumos SET control_stock='SIN_CONTROL' WHERE id=?", potato);
    var receipt =
        purchases.receive(
            scope,
            purchase(
                UUID.randomUUID(),
                potato,
                presentation(potato, "Unidad sin stock", "1"),
                "1",
                "3",
                "10"));
    assertThat(receipt.total()).isEqualByComparingTo("30");
    assertThat(receipt.lines().getFirst().addsInventory()).isFalse();
    assertThat(balance(potato)).isEqualByComparingTo("10");
    assertThat(dashboard.read(scope, todayPeriod()).moneyFlow().purchasesPaid()).isZero();
    administrativePayments.act(scope, paymentCommand("PURCHASE", receipt.id(), "30", "BANCO"));
    assertThat(dashboard.read(scope, todayPeriod()).moneyFlow().purchasesPaid())
        .isEqualByComparingTo("30");
    var correction = returnLine(receipt.lines().getFirst().id(), "3");
    purchaseCorrections.correct(scope, receipt.id(), correction);
    purchaseCorrections.correct(scope, receipt.id(), correction);
    assertThat(balance(potato)).isEqualByComparingTo("10");
    assertThat(dashboard.read(scope, todayPeriod()).moneyFlow().purchasesPaid())
        .isEqualByComparingTo("30");
    var recovered = recovery("REFUND", receipt.id(), "30", "BANCO");
    paymentCorrections.act(scope, recovered);
    paymentCorrections.act(scope, recovered);
    assertThat(dashboard.read(scope, todayPeriod()).moneyFlow().purchasesPaid()).isZero();
  }

  @Test
  void moneyFlowSeparatesAdvancesWithdrawalsAndContributionsWithoutCountingOpening()
      throws Exception {
    administrativePayments.act(scope, paymentCommand("EXTRA", 0, "20", "CAJA"));
    administrativePayments.act(scope, paymentCommand("ADVANCE", 0, "5", "CAJA"));
    administrativePayments.act(scope, paymentCommand("WITHDRAWAL", 0, "3", "CAJA"));
    var flow = dashboard.read(scope, todayPeriod()).moneyFlow();
    assertThat(flow.sales()).isZero();
    assertThat(flow.extraIncome()).isEqualByComparingTo("20");
    assertThat(flow.advances()).isEqualByComparingTo("5");
    assertThat(flow.withdrawals()).isEqualByComparingTo("3");
    assertThat(flow.result()).isEqualByComparingTo("12");
  }

  @Test
  void physicalCountUpdatesTheBalanceExactlyOnceWithoutTakingMoney() {
    jdbc.update("UPDATE insumos SET control_stock='MANUAL' WHERE id=?", potato);
    var command =
        new com.spiedopos.inventory.infrastructure.stock.StockOperationsStore.Input(
            UUID.randomUUID().toString(),
            "COUNT",
            Long.toString(potato),
            "4.5",
            null,
            "Conteo al terminar el día",
            null);
    stockOperations.act(scope, command);
    stockOperations.act(scope, command);
    assertThat(balance(potato)).isEqualByComparingTo("4.5");
    assertThat(dashboard.read(scope, todayPeriod()).moneyFlow().result()).isZero();
  }

  @Test
  void mondayInvoiceIsDeductedOnlyOnTuesdayPaymentAndExpensesUsePaymentDate() throws Exception {
    var purchase =
        purchases.receive(
            scope,
            purchase(
                UUID.randomUUID(),
                potato,
                presentation(potato, "Pago por fecha", "1"),
                "1",
                "1",
                "400"));
    jdbc.update(
        "INSERT INTO pagos_administrativos(sucursal_id,usuario_id,compra_id,medio,monto,referencia,clave,created_at) VALUES(?,?,?,'BANCO',400,'Pago martes',?,'2026-12-08 10:00:00-04')",
        branch,
        owner,
        purchase.id(),
        UUID.randomUUID());
    var monday =
        dashboard.read(
            scope, com.spiedopos.platform.api.ReportPeriod.parse("2026-12-07", "2026-12-07"));
    var tuesday =
        dashboard.read(
            scope, com.spiedopos.platform.api.ReportPeriod.parse("2026-12-08", "2026-12-08"));
    assertThat(monday.moneyFlow().purchasesPaid()).isZero();
    assertThat(tuesday.moneyFlow().purchasesPaid()).isEqualByComparingTo("400");
    assertThat(tuesday.moneyFlow().result()).isEqualByComparingTo("-400");
    var base = expense(UUID.randomUUID(), "18.55", "BANCO");
    expenses.create(
        scope,
        new com.spiedopos.expenses.infrastructure.recording.ExpenseStore.Input(
            base.operationId(),
            base.categoryId(),
            "2026-12-07",
            base.concept(),
            base.amount(),
            base.disbursement(),
            base.receipt()));
    assertThat(
            dashboard
                .read(
                    scope,
                    com.spiedopos.platform.api.ReportPeriod.parse("2026-12-07", "2026-12-07"))
                .moneyFlow()
                .expensesPaid())
        .isZero();
    assertThat(dashboard.read(scope, todayPeriod()).moneyFlow().expensesPaid())
        .isEqualByComparingTo("18.55");
  }
}

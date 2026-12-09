package com.spiedopos;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.spiedopos.catalog.domain.CatalogData.*;
import com.spiedopos.catalog.infrastructure.CatalogStore;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.inventory.domain.reference.IngredientData;
import com.spiedopos.inventory.infrastructure.reference.IngredientStore;
import com.spiedopos.platform.api.BusinessException;
import com.spiedopos.support.TestDatabase;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogIntegrationTest {
  static final EmbeddedPostgres PG = TestDatabase.start();

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry r) {
    r.add("spring.datasource.url", () -> PG.getJdbcUrl("postgres", "postgres"));
    r.add("spring.datasource.username", () -> "postgres");
    r.add("spring.datasource.password", () -> "postgres");
  }

  @AfterAll
  static void close() throws Exception {
    PG.close();
  }

  @Autowired JdbcTemplate jdbc;
  @Autowired CatalogStore catalog;
  @Autowired IngredientStore ingredients;
  @Autowired org.springframework.test.web.servlet.MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired PasswordEncoder encoder;
  long branch, other, owner, cashier, category, ingredient;
  String ownerName, cashierName, password, suffix;
  CurrentAccess.Scope scope;

  @BeforeEach
  void fixture() {
    suffix = UUID.randomUUID().toString().substring(0, 8);
    password = UUID.randomUUID().toString();
    long company =
        jdbc.queryForObject(
            "INSERT INTO empresa(razon_social,nombre_comercial,nit_ci,direccion_legal) VALUES('Prueba','Prueba',?,'Prueba') RETURNING id",
            Long.class,
            suffix);
    branch =
        jdbc.queryForObject(
            "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'C','Central','Prueba') RETURNING id",
            Long.class,
            company);
    other =
        jdbc.queryForObject(
            "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'O','Otra','Prueba') RETURNING id",
            Long.class,
            company);
    ownerName = "duena-" + suffix;
    cashierName = "caja-" + suffix;
    owner =
        jdbc.queryForObject(
            "INSERT INTO usuarios(nombre_completo,usuario,clave_hash) VALUES('Prueba',?,?) RETURNING id",
            Long.class,
            ownerName,
            encoder.encode(password));
    cashier =
        jdbc.queryForObject(
            "INSERT INTO usuarios(nombre_completo,usuario,clave_hash) VALUES('Prueba',?,?) RETURNING id",
            Long.class,
            cashierName,
            encoder.encode(password));
    jdbc.update(
        "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,s.id,r.id FROM sucursales s CROSS JOIN roles r WHERE r.codigo='ADMIN'",
        owner);
    jdbc.update(
        "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,?,id FROM roles WHERE codigo='CAJERO'",
        cashier,
        branch);
    scope =
        new CurrentAccess.Scope(
            owner, branch, Set.of("VER_CATALOGO", "GESTIONAR_CATALOGO", "GESTIONAR_PRECIOS"));
    category = catalog.category(scope, new CategoryInput("Pollos-" + suffix)).id();
    long ic =
        ingredients.category(scope, new IngredientData.CategoryInput("Insumos-" + suffix)).id();
    long unit =
        jdbc.queryForObject("SELECT id FROM unidades_medida WHERE codigo='UNIDAD'", Long.class);
    ingredient =
        ingredients
            .create(
                scope,
                new IngredientData.Input(
                    "I-" + suffix,
                    "Pollo cocido",
                    "",
                    Long.toString(ic),
                    Long.toString(unit),
                    "ELABORADO",
                    true,
                    null))
            .id();
  }

  Product product() {
    return catalog.create(
        scope,
        new CreateProduct(
            new ProductInput(
                "P-" + suffix, "1/4 pollo", "Prueba", Long.toString(category), true, null),
            "25.10"));
  }

  IngredientData.Ingredient removableIngredient() {
    var previous = ingredients.get(scope, ingredient);
    return ingredients.create(
        scope,
        new IngredientData.Input(
            "RM-" + UUID.randomUUID().toString().substring(0, 8),
            "Ingrediente para retirar",
            null,
            Long.toString(previous.categoryId()),
            Long.toString(previous.unitId()),
            "CRUDO",
            true,
            null));
  }

  @Autowired com.spiedopos.inventory.infrastructure.stock.StockOpeningStore openings;
  @Autowired com.spiedopos.catalog.infrastructure.ProductOptionsStore preferences;

  @Test
  void activePreferencePreventsIngredientRemovalEvenWithoutStockOrRecipe() {
    var item = removableIngredient();
    var p = product();
    var configured =
        preferences.save(
            scope,
            p.id(),
            null,
            new com.spiedopos.catalog.domain.ProductOptions.Input(
                "Extra de prueba", "EXTRA", null, Long.toString(item.id()), "1"));
    assertThatThrownBy(() -> ingredients.remove(scope, item.id(), item.revision()))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("preferencia");
    preferences.disable(scope, p.id(), configured.options().getFirst().id());
    ingredients.remove(scope, item.id(), item.revision());
    assertThat(ingredients.get(scope, item.id()).active()).isFalse();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM modificador_insumos WHERE insumo_id=?",
                Long.class,
                item.id()))
        .isEqualTo(1);
  }

  @Test
  void removingUnusedIngredientHidesItFromActiveChoicesAndKeepsItRestorable() throws Exception {
    var item = removableIngredient();
    var admin = login(ownerName, branch);
    String url = "/api/v1/ingredients/" + branch + "/" + item.id();
    mvc.perform(delete(url).session(admin.session()).param("revision", item.revision().toString()))
        .andExpect(status().isForbidden());
    mvc.perform(
            delete(url)
                .session(admin.session())
                .header("X-CSRF-TOKEN", admin.token())
                .param("revision", item.revision().toString()))
        .andExpect(status().isNoContent());
    mvc.perform(
            delete(url)
                .session(admin.session())
                .header("X-CSRF-TOKEN", admin.token())
                .param("revision", item.revision().toString()))
        .andExpect(status().isNoContent());
    mvc.perform(
            get("/api/v1/ingredients/" + branch).session(admin.session()).param("q", item.code()))
        .andExpect(jsonPath("$.total").value("0"));
    mvc.perform(
            get("/api/v1/ingredients/" + branch)
                .session(admin.session())
                .param("q", item.code())
                .param("includeInactive", "true"))
        .andExpect(jsonPath("$.items[0].active").value(false));
    var inactive = ingredients.get(scope, item.id());
    ingredients.update(
        scope,
        item.id(),
        new IngredientData.Input(
            item.code(),
            item.name(),
            null,
            Long.toString(item.categoryId()),
            Long.toString(item.unitId()),
            "CRUDO",
            true,
            inactive.revision()));
    assertThat(ingredients.get(scope, item.id()).active()).isTrue();
    mvc.perform(delete(url).param("revision", item.revision().toString()))
        .andExpect(status().isForbidden());
    var cashierSession = login(cashierName, branch);
    mvc.perform(
            delete(url)
                .session(cashierSession.session())
                .header("X-CSRF-TOKEN", cashierSession.token())
                .param("revision", item.revision().toString()))
        .andExpect(status().isForbidden());
    mvc.perform(
            delete("/api/v1/ingredients/" + other + "/" + item.id())
                .session(admin.session())
                .header("X-CSRF-TOKEN", admin.token())
                .param("revision", item.revision().toString()))
        .andExpect(status().isForbidden());
  }

  @Test
  void removalChecksStockInEveryBranchAndDoesNotEraseMovements() {
    var item = removableIngredient();
    openings.opening(
        new CurrentAccess.Scope(owner, other, Set.of()),
        new com.spiedopos.inventory.domain.stock.StockData.Opening(
            UUID.randomUUID().toString(),
            Long.toString(item.id()),
            "2",
            "4",
            "Saldo para retiro",
            true));
    var before =
        jdbc.queryForList(
            "SELECT * FROM movimientos_inventario WHERE insumo_id=? ORDER BY id", item.id());
    assertThatThrownBy(() -> ingredients.remove(scope, item.id(), item.revision()))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("existencias");
    assertThat(ingredients.get(scope, item.id()).active()).isTrue();
    assertThat(
            jdbc.queryForList(
                "SELECT * FROM movimientos_inventario WHERE insumo_id=? ORDER BY id", item.id()))
        .isEqualTo(before);
  }

  @Test
  void draftCanBeDiscardedButPublishedRecipeAndReferencedIngredientArePreserved() {
    var p = product();
    var published = published(p);
    assertThatThrownBy(
            () ->
                ingredients.remove(
                    scope, ingredient, ingredients.get(scope, ingredient).revision()))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("receta");
    var draft = catalog.draft(scope, p.id());
    assertThatThrownBy(
            () ->
                catalog.removeDraft(
                    scope, p.id(), published.id(), Long.toString(published.revision())))
        .isInstanceOf(BusinessException.class);
    catalog.removeDraft(scope, p.id(), draft.id(), Long.toString(draft.revision()));
    assertThat(catalog.recipes(scope, p.id()).stream().filter(r -> r.state().equals("PUBLICADA")))
        .hasSize(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM recetas_escandallo WHERE receta_id=?",
                Long.class,
                published.id()))
        .isEqualTo(1);
    catalog.archive(scope, p.id(), catalog.get(scope, p.id()).revision());
    ingredients.remove(scope, ingredient, ingredients.get(scope, ingredient).revision());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM recetas_escandallo WHERE receta_id=?",
                Long.class,
                published.id()))
        .isEqualTo(1);
  }

  @Test
  void onlyEmptyCategoriesCanBeDeletedAndUsedCategoriesRemain() {
    var empty = catalog.category(scope, new CategoryInput("Vacía-" + suffix));
    catalog.removeCategory(scope, empty.id());
    assertThat(catalog.categories(scope)).noneMatch(c -> c.id() == empty.id());
    product();
    assertThatThrownBy(() -> catalog.removeCategory(scope, category))
        .isInstanceOf(BusinessException.class);
    var emptyIngredient =
        ingredients.category(scope, new IngredientData.CategoryInput("Vacía insumos-" + suffix));
    ingredients.removeCategory(scope, emptyIngredient.id());
    assertThat(ingredients.options(scope).categories())
        .noneMatch(c -> c.id() == emptyIngredient.id());
    assertThatThrownBy(
            () ->
                ingredients.removeCategory(scope, ingredients.get(scope, ingredient).categoryId()))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  void stockOpeningAndIngredientRemovalSerializeInsteadOfCreatingHiddenStock() throws Exception {
    var item = removableIngredient();
    var go = new CountDownLatch(1);
    var executor = Executors.newFixedThreadPool(2);
    try {
      var remove =
          executor.submit(
              () -> {
                go.await();
                try {
                  ingredients.remove(scope, item.id(), item.revision());
                  return true;
                } catch (BusinessException expected) {
                  return false;
                }
              });
      var opening =
          executor.submit(
              () -> {
                go.await();
                try {
                  openings.opening(
                      scope,
                      new com.spiedopos.inventory.domain.stock.StockData.Opening(
                          UUID.randomUUID().toString(),
                          Long.toString(item.id()),
                          "1",
                          "4",
                          "Apertura concurrente",
                          true));
                  return true;
                } catch (BusinessException expected) {
                  return false;
                }
              });
      go.countDown();
      assertThat(List.of(remove.get(20, TimeUnit.SECONDS), opening.get(20, TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder(true, false);
      boolean active = ingredients.get(scope, item.id()).active();
      var amount =
          jdbc.queryForObject(
              "SELECT coalesce(sum(stock_actual),0) FROM inventario_sucursal WHERE insumo_id=?",
              java.math.BigDecimal.class,
              item.id());
      assertThat(active || amount.signum() == 0).isTrue();
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void stockShowsRealBranchQuantitiesAndPendingCostOnlyToAuthorizedOwner() throws Exception {
    jdbc.update(
        "INSERT INTO inventario_sucursal(sucursal_id,insumo_id,stock_minimo_alerta) VALUES(?,?,?)",
        branch,
        ingredient,
        new java.math.BigDecimal("4.500000"));
    jdbc.update(
        "INSERT INTO inventario_sucursal(sucursal_id,insumo_id,stock_minimo_alerta) VALUES(?,?,99)",
        other,
        ingredient);
    var ownerSession = login(ownerName, branch);
    var result =
        mvc.perform(
                get("/api/v1/stock/" + branch)
                    .session(ownerSession.session())
                    .param("q", "I-" + suffix)
                    .param("low", "true"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    var item = json.readTree(result).get("items").get(0);
    assertThat(item.get("id").asText()).isEqualTo(Long.toString(ingredient));
    assertThat(item.get("available").asText()).isEqualTo("0.000000");
    assertThat(item.get("minimum").asText()).isEqualTo("4.500000");
    assertThat(item.get("averageCost").isNull()).isTrue();
    assertThat(item.get("costKnown").asBoolean()).isFalse();
    assertThat(result).doesNotContain("clave_hash");
    mvc.perform(get("/api/v1/stock/" + other).session(ownerSession.session()))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/stock/" + branch)).andExpect(status().isUnauthorized());
    var cashierSession = login(cashierName, branch);
    mvc.perform(get("/api/v1/stock/" + branch).session(cashierSession.session()))
        .andExpect(status().isForbidden());
  }

  record Session(MockHttpSession session, String token) {}

  Session login(String username, long selected) throws Exception {
    var before = mvc.perform(get("/api/v1/auth/csrf")).andReturn();
    var session = (MockHttpSession) before.getRequest().getSession();
    String token = json.readTree(before.getResponse().getContentAsString()).get("token").asText();
    mvc.perform(
            post("/api/v1/auth/login")
                .session(session)
                .header("X-CSRF-TOKEN", token)
                .param("username", username)
                .param("password", password))
        .andExpect(status().isOk());
    var next = mvc.perform(get("/api/v1/auth/csrf").session(session)).andReturn();
    token = json.readTree(next.getResponse().getContentAsString()).get("token").asText();
    mvc.perform(
            post("/api/v1/auth/branch")
                .session(session)
                .header("X-CSRF-TOKEN", token)
                .contentType("application/json")
                .content("{\"branchId\":\"" + selected + "\"}"))
        .andExpect(status().isOk());
    return new Session(session, token);
  }

  String base() {
    return "/api/v1/catalog/" + branch;
  }

  Recipe published(Product p) {
    var draft = catalog.draft(scope, p.id());
    var saved =
        catalog.save(
            scope,
            p.id(),
            draft.id(),
            new RecipeInput(
                "Porción",
                Long.toString(draft.revision()),
                List.of(new LineInput(Long.toString(ingredient), "0.25", "0", "TODAS"))));
    return catalog.publish(
        scope, p.id(), saved.id(), new PublishInput(Long.toString(saved.revision())));
  }

  @Test
  void productWithoutManualRecipeCreatesAndLinksItsRealUnitStockAtomically() {
    var input =
        new CreateProduct(
            new ProductInput(
                "B-" + suffix, "Bebida por unidad", null, Long.toString(category), true, null),
            "7.50",
            "DIRECTA",
            new DirectProduct(null, "BEBIDA", "12", "4.20"));
    var p = catalog.create(scope, input);
    assertThat(p.saleMode()).isEqualTo("DIRECTA");
    assertThat(p.directQuantity()).isEqualByComparingTo("1");
    assertThat(p.directIngredientId()).isNotNull();
    assertThat(
            jdbc.queryForObject(
                "SELECT stock_actual FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=?",
                java.math.BigDecimal.class,
                branch,
                p.directIngredientId()))
        .isEqualByComparingTo("12");
    assertThat(
            jdbc.queryForObject(
                "SELECT costo_unitario_promedio FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=?",
                java.math.BigDecimal.class,
                branch,
                p.directIngredientId()))
        .isEqualByComparingTo("4.20");
    long count = jdbc.queryForObject("SELECT count(*) FROM insumos", Long.class);
    assertThatThrownBy(() -> catalog.create(scope, input))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM insumos", Long.class)).isEqualTo(count);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM movimientos_inventario WHERE sucursal_id=? AND insumo_id=?",
                Long.class,
                branch,
                p.directIngredientId()))
        .isEqualTo(1);
  }

  @Test
  void invalidInitialStockRollsBackProductIngredientAndMapping() {
    long before = jdbc.queryForObject("SELECT count(*) FROM insumos", Long.class);
    var input =
        new CreateProduct(
            new ProductInput(
                "BAD-" + suffix, "Bebida incompleta", null, Long.toString(category), true, null),
            "7.50",
            "DIRECTA",
            new DirectProduct(null, "BEBIDA", "12", "incorrecto"));
    assertThatThrownBy(() -> catalog.create(scope, input)).isInstanceOf(BusinessException.class);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM insumos", Long.class)).isEqualTo(before);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM productos WHERE codigo=?", Long.class, "BAD-" + suffix))
        .isZero();
  }

  @Test
  void withdrawingAProductHidesItButKeepsPublishedHistoryAndRejectsStaleAndCashierWrites() {
    var p = product();
    var recipe = published(p);
    assertThatThrownBy(() -> catalog.archive(scope, p.id(), java.time.Instant.EPOCH))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(
            () ->
                catalog.archive(
                    new CurrentAccess.Scope(cashier, branch, Set.of()), p.id(), p.revision()))
        .isInstanceOf(com.spiedopos.identity.application.AccessDenied.class);
    catalog.archive(scope, p.id(), p.revision());
    catalog.archive(scope, p.id(), p.revision());
    assertThatThrownBy(() -> catalog.get(scope, p.id())).isInstanceOf(BusinessException.class);
    assertThat(catalog.list(scope, p.code(), null, 0, 24).items()).isEmpty();
    assertThat(
            jdbc.queryForObject("SELECT estado FROM recetas WHERE id=?", String.class, recipe.id()))
        .isEqualTo("PUBLICADA");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM productos WHERE id=? AND archivado_at IS NOT NULL AND NOT activo",
                Long.class,
                p.id()))
        .isEqualTo(1);
    assertThatThrownBy(() -> jdbc.update("UPDATE productos SET activo=true WHERE id=?", p.id()))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
  }

  @Test
  void productCreationCanBeRecoveredByItsStableCodeIncludingAfterRemoval() throws Exception {
    var p = product();
    assertThat(catalog.creation(scope, p.code().toLowerCase(Locale.ROOT)).id()).isEqualTo(p.id());
    assertThat(catalog.creation(scope, p.code()).archived()).isFalse();
    var session = login(cashierName, branch);
    mvc.perform(
            get(base() + "/products/creation").param("code", p.code()).session(session.session()))
        .andExpect(status().isForbidden());
    catalog.archive(scope, p.id(), p.revision());
    assertThat(catalog.creation(scope, p.code()).archived()).isTrue();
    assertThatThrownBy(() -> catalog.creation(scope, "NO-EXISTE-" + suffix))
        .isInstanceOf(BusinessException.class);
  }

  byte[] photo() throws Exception {
    var image = new BufferedImage(1800, 900, BufferedImage.TYPE_INT_RGB);
    try (var out = new ByteArrayOutputStream()) {
      ImageIO.write(image, "png", out);
      return out.toByteArray();
    }
  }

  @Test
  void cashierGetsOnlyPublicCatalogAndCannotMutateOrReadRecipes() throws Exception {
    var p = product();
    var s = login(cashierName, branch);
    var body =
        mvc.perform(get(base() + "/products").session(s.session()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.canManage").value(false))
            .andExpect(jsonPath("$.items[0].id").isString())
            .andExpect(jsonPath("$.items[0].price").value("25.10"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(body).doesNotContain("costo", "margin", "costPending", "stock_actual", "clave_hash");
    mvc.perform(
            post(base() + "/products")
                .session(s.session())
                .header("X-CSRF-TOKEN", s.token())
                .contentType("application/json")
                .content("{\"price\":\"1\",\"product\":{}}"))
        .andExpect(status().isForbidden());
    mvc.perform(get(base() + "/products/" + p.id() + "/recipes").session(s.session()))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/ingredients/" + branch).session(s.session()))
        .andExpect(status().isForbidden());
    mvc.perform(get(base() + "/products")).andExpect(status().isUnauthorized());
  }

  @Test
  void anotherBranchAndStaleSelectedBranchAreRejected() throws Exception {
    var p = product();
    var s = login(cashierName, branch);
    mvc.perform(get("/api/v1/catalog/" + other + "/products/" + p.id()).session(s.session()))
        .andExpect(status().isForbidden());
    jdbc.update("UPDATE productos_sucursal SET sucursal_id=? WHERE producto_id=?", other, p.id());
    mvc.perform(get(base() + "/products/" + p.id()).session(s.session()))
        .andExpect(status().isNotFound());
  }

  @Test
  void sharedCatalogRequiresPermissionInEveryBranch() throws Exception {
    var p = product();
    jdbc.update(
        "UPDATE usuario_sucursales SET activo=false WHERE usuario_id=? AND sucursal_id=?",
        owner,
        other);
    var s = login(ownerName, branch);
    mvc.perform(
            put(base() + "/products/" + p.id())
                .session(s.session())
                .header("X-CSRF-TOKEN", s.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsString(
                        new ProductInput(
                            p.code(),
                            "No autorizado",
                            "",
                            Long.toString(category),
                            true,
                            p.revision()))))
        .andExpect(status().isForbidden());
    assertThat(jdbc.queryForObject("SELECT nombre FROM productos WHERE id=?", String.class, p.id()))
        .isEqualTo("1/4 pollo");
    // El precio local no altera el catalogo compartido y conserva su permiso propio.
    var local = catalog.price(scope, p.id(), new PriceInput("26.10", false, p.priceRevision()));
    assertThat(catalog.get(scope, p.id()).offered()).isFalse();
    catalog.price(scope, p.id(), new PriceInput("26.10", true, local.priceRevision()));
  }

  @Test
  void exactPricesStayLocalAndConcurrentEditsDoNotOverwrite() throws Exception {
    var p = product();
    var otherScope = new CurrentAccess.Scope(owner, other, scope.permissions());
    catalog.price(otherScope, p.id(), new PriceInput("30.20", true, null));
    var barrier = new CyclicBarrier(2);
    var executor = Executors.newFixedThreadPool(2);
    try {
      Callable<Boolean> update =
          () -> {
            barrier.await(10, TimeUnit.SECONDS);
            try {
              catalog.price(scope, p.id(), new PriceInput("26.35", true, p.priceRevision()));
              return true;
            } catch (BusinessException ex) {
              assertThat(ex.kind()).isEqualTo(BusinessException.Kind.CONFLICT);
              return false;
            }
          };
      var a = executor.submit(update);
      var b = executor.submit(update);
      assertThat(List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder(true, false);
    } finally {
      executor.shutdownNow();
    }
    assertThat(catalog.get(scope, p.id()).price()).isEqualByComparingTo("26.35");
    assertThat(catalog.get(otherScope, p.id()).price()).isEqualByComparingTo("30.20");
    assertThatThrownBy(
            () -> catalog.price(scope, p.id(), new PriceInput("1.999", true, p.priceRevision())))
        .isInstanceOf(BusinessException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM registro_eventos_auditoria WHERE tabla_afectada='productos_sucursal' AND usuario_id=?",
                Long.class,
                owner))
        .isPositive();
  }

  @Test
  void publishedRecipesAreImmutableAndOrdersKeepTheirPriceAndRecipe() {
    var p = product();
    var old = published(p);
    long order =
        jdbc.queryForObject(
            "INSERT INTO ordenes(sucursal_id,canal_venta_id,usuario_cajero_id,numero_comanda,modalidad) SELECT ?,id,?,'','PARA_LLEVAR' FROM canales_venta WHERE codigo='PARA_LLEVAR' RETURNING id",
            Long.class,
            branch,
            owner);
    long detail =
        jdbc.queryForObject(
            "INSERT INTO orden_detalles(orden_id,sucursal_id,producto_id,receta_id,producto_nombre_aplicado,cantidad,precio_unitario) VALUES(?,?,?,?,?,1,?) RETURNING id",
            Long.class,
            order,
            branch,
            p.id(),
            old.id(),
            p.name(),
            p.price());
    var draft = catalog.draft(scope, p.id());
    assertThat(draft.lines().getFirst().quantity()).isEqualByComparingTo("0.25");
    var saved =
        catalog.save(
            scope,
            p.id(),
            draft.id(),
            new RecipeInput(
                "Nueva porción",
                Long.toString(draft.revision()),
                List.of(new LineInput(Long.toString(ingredient), "0.125", "10", "TODAS"))));
    var next =
        catalog.publish(
            scope, p.id(), saved.id(), new PublishInput(Long.toString(saved.revision())));
    assertThat(next.version()).isEqualTo(2);
    assertThat(next.lines().getFirst().gross()).isEqualByComparingTo("0.138889");
    catalog.price(scope, p.id(), new PriceInput("40.00", true, p.priceRevision()));
    assertThat(
            jdbc.queryForObject(
                "SELECT precio_unitario FROM orden_detalles WHERE id=?",
                java.math.BigDecimal.class,
                detail))
        .isEqualByComparingTo("25.10");
    assertThat(
            jdbc.queryForObject(
                "SELECT receta_id FROM orden_detalles WHERE id=?", Long.class, detail))
        .isEqualTo(old.id());
    assertThat(jdbc.queryForObject("SELECT estado FROM recetas WHERE id=?", String.class, old.id()))
        .isEqualTo("RETIRADA");
    assertThatThrownBy(
            () ->
                catalog.save(
                    scope,
                    p.id(),
                    old.id(),
                    new RecipeInput("Alterar", Long.toString(old.revision()), List.of())))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE recetas_escandallo SET cantidad_neta=1 WHERE receta_id=?", old.id()))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);
  }

  @Test
  void invalidRecipeRollsBackAndStaleRevisionCannotPublish() {
    var p = product();
    var draft = catalog.draft(scope, p.id());
    assertThatThrownBy(() -> catalog.publish(scope, p.id(), draft.id(), new PublishInput("0")))
        .isInstanceOf(BusinessException.class);
    var valid = new LineInput(Long.toString(ingredient), "0.5", "0", "TODAS");
    var saved =
        catalog.save(scope, p.id(), draft.id(), new RecipeInput("Válida", "0", List.of(valid)));
    assertThatThrownBy(
            () ->
                catalog.save(
                    scope,
                    p.id(),
                    draft.id(),
                    new RecipeInput(
                        "Duplicada", Long.toString(saved.revision()), List.of(valid, valid))))
        .isInstanceOf(BusinessException.class);
    assertThat(catalog.recipes(scope, p.id()).getFirst().lines()).hasSize(1);
    assertThatThrownBy(() -> catalog.publish(scope, p.id(), draft.id(), new PublishInput("0")))
        .isInstanceOf(BusinessException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM inventario_sucursal WHERE insumo_id=?",
                Long.class,
                ingredient))
        .isZero();
  }

  @Test
  void photosAreValidatedNormalizedAuthorizedAndRemovedAtomically() throws Exception {
    var p = product();
    var uploaded = catalog.photo(scope, p.id(), photo(), p.revision());
    var s = login(cashierName, branch);
    var response =
        mvc.perform(get(uploaded.imageUrl()).session(s.session()))
            .andExpect(status().isOk())
            .andExpect(content().contentType("image/jpeg"))
            .andReturn()
            .getResponse();
    var decoded = ImageIO.read(new java.io.ByteArrayInputStream(response.getContentAsByteArray()));
    assertThat(decoded.getWidth()).isEqualTo(1200);
    assertThat(decoded.getHeight()).isEqualTo(600);
    assertThatThrownBy(
            () ->
                catalog.photo(
                    scope, p.id(), "<svg onload='alert(1)'/>".getBytes(), uploaded.revision()))
        .isInstanceOf(BusinessException.class);
    assertThat(catalog.get(scope, p.id()).imageUrl()).isEqualTo(uploaded.imageUrl());
    mvc.perform(get(uploaded.imageUrl())).andExpect(status().isUnauthorized());
    var missing = login(cashierName, branch);
    jdbc.update("UPDATE productos_sucursal SET activo=false WHERE producto_id=?", p.id());
    mvc.perform(get(uploaded.imageUrl()).session(missing.session()))
        .andExpect(status().isNotFound());
    catalog.photo(scope, p.id(), null, uploaded.revision());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM catalogo_imagenes WHERE id=?",
                Long.class,
                UUID.fromString(
                    uploaded.imageUrl().substring(uploaded.imageUrl().lastIndexOf('/') + 1))))
        .isZero();
  }

  @Test
  void ingredientPhotoAndUnitProtectionDoNotChangeStock() throws Exception {
    var i = ingredients.get(scope, ingredient);
    var photo = ingredients.photo(scope, ingredient, photo(), i.revision());
    assertThat(photo.imageUrl()).startsWith("/api/v1/photos/");
    long kg = jdbc.queryForObject("SELECT id FROM unidades_medida WHERE codigo='KG'", Long.class);
    assertThatThrownBy(
            () ->
                ingredients.update(
                    scope,
                    ingredient,
                    new IngredientData.Input(
                        i.code(),
                        i.name(),
                        "",
                        Long.toString(i.categoryId()),
                        Long.toString(kg),
                        i.nature(),
                        true,
                        photo.revision())))
        .isInstanceOf(BusinessException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM movimientos_inventario WHERE insumo_id=?",
                Long.class,
                ingredient))
        .isZero();
    var s = login(cashierName, branch);
    mvc.perform(get(photo.imageUrl()).session(s.session())).andExpect(status().isNotFound());
  }

  @Test
  void publicWriteRequiresCsrfAndStrictDecimalStrings() throws Exception {
    var p = product();
    var s = login(ownerName, branch);
    mvc.perform(
            put(base() + "/products/" + p.id() + "/price")
                .session(s.session())
                .header("X-CSRF-TOKEN", s.token())
                .contentType("application/json")
                .content("{\"price\":\"23.00\"}"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            put(base() + "/products/" + p.id() + "/price")
                .session(s.session())
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isForbidden());
    mvc.perform(
            put(base() + "/products/" + p.id() + "/price")
                .session(s.session())
                .header("X-CSRF-TOKEN", s.token())
                .contentType("application/json")
                .content("{\"price\":25.1,\"offered\":true}"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            put(base() + "/products/" + p.id() + "/price")
                .session(s.session())
                .header("X-CSRF-TOKEN", s.token())
                .contentType("application/json")
                .content(json.writeValueAsString(new PriceInput("28.75", true, p.priceRevision()))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.price").value("28.75"));
  }

  @Test
  void concurrentPublicationKeepsExactlyOnePublishedVersion() throws Exception {
    var p = product();
    published(p);
    var draft = catalog.draft(scope, p.id());
    var barrier = new CyclicBarrier(2);
    var executor = Executors.newFixedThreadPool(2);
    try {
      Callable<Boolean> publish =
          () -> {
            barrier.await(10, TimeUnit.SECONDS);
            try {
              catalog.publish(
                  scope, p.id(), draft.id(), new PublishInput(Long.toString(draft.revision())));
              return true;
            } catch (BusinessException ex) {
              return false;
            }
          };
      var first = executor.submit(publish);
      var second = executor.submit(publish);
      assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder(true, false);
    } finally {
      executor.shutdownNow();
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM recetas WHERE producto_id=? AND estado='PUBLICADA'",
                Long.class,
                p.id()))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM recetas WHERE producto_id=?", Long.class, p.id()))
        .isEqualTo(2);
  }

  @Test
  void photoBytesAndProductReferenceRollbackTogetherWhenTheWriteFails() throws Exception {
    var p = product();
    long count = jdbc.queryForObject("SELECT count(*) FROM catalogo_imagenes", Long.class);
    String name = "fallo_foto_" + suffix;
    jdbc.execute(
        "CREATE FUNCTION "
            + name
            + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'Fallo deliberado de prueba'; END $$");
    jdbc.execute(
        "CREATE TRIGGER "
            + name
            + " BEFORE UPDATE ON productos FOR EACH ROW WHEN (NEW.id="
            + p.id()
            + ") EXECUTE FUNCTION "
            + name
            + "()");
    try {
      assertThatThrownBy(() -> catalog.photo(scope, p.id(), photo(), p.revision()))
          .isInstanceOf(org.springframework.dao.DataAccessException.class);
    } finally {
      jdbc.execute("DROP TRIGGER " + name + " ON productos");
      jdbc.execute("DROP FUNCTION " + name + "()");
    }
    assertThat(jdbc.queryForObject("SELECT count(*) FROM catalogo_imagenes", Long.class))
        .isEqualTo(count);
    assertThat(catalog.get(scope, p.id()).imageUrl()).isNull();
  }

  @Test
  void savedVersionsCanBeCopiedAndArchivedWithoutAlteringPublishedHistory() {
    var p = product();
    var old = published(p);
    var draft = catalog.copyRecipe(scope, p.id(), old.id());
    assertThat(draft.lines().getFirst().quantity()).isEqualByComparingTo("0.25");
    assertThatThrownBy(() -> catalog.copyRecipe(scope, p.id(), old.id()))
        .isInstanceOf(BusinessException.class);
    var saved =
        catalog.save(
            scope,
            p.id(),
            draft.id(),
            new RecipeInput(
                "Medio pollo",
                Long.toString(draft.revision()),
                List.of(new LineInput(Long.toString(ingredient), "0.5", "0", "TODAS"))));
    var next =
        catalog.publish(
            scope, p.id(), saved.id(), new PublishInput(Long.toString(saved.revision())));
    assertThatThrownBy(
            () -> catalog.archiveRecipe(scope, p.id(), next.id(), Long.toString(next.revision())))
        .isInstanceOf(BusinessException.class);
    catalog.archiveRecipe(scope, p.id(), old.id(), Long.toString(old.revision()));
    assertThat(catalog.recipes(scope, p.id())).extracting(Recipe::id).doesNotContain(old.id());
    assertThat(
            jdbc.queryForObject(
                "SELECT cantidad_neta FROM recetas_escandallo WHERE receta_id=?",
                java.math.BigDecimal.class,
                old.id()))
        .isEqualByComparingTo("0.25");
    var another = catalog.draft(scope, p.id());
    catalog.archiveRecipe(scope, p.id(), another.id(), Long.toString(another.revision()));
    assertThat(catalog.recipes(scope, p.id())).extracting(Recipe::id).containsExactly(next.id());
  }

  @Test
  void archivedProductsAllowCategoryRemovalWithoutErasingHistoricalReferences() {
    var p = product();
    var recipe = published(p);
    long order =
        jdbc.queryForObject(
            "INSERT INTO ordenes(sucursal_id,canal_venta_id,usuario_cajero_id,numero_comanda,modalidad) SELECT ?,id,?,'','PARA_LLEVAR' FROM canales_venta WHERE codigo='PARA_LLEVAR' RETURNING id",
            Long.class,
            branch,
            owner);
    long detail =
        jdbc.queryForObject(
            "INSERT INTO orden_detalles(orden_id,sucursal_id,producto_id,receta_id,producto_nombre_aplicado,cantidad,precio_unitario) VALUES(?,?,?,?,?,1,?) RETURNING id",
            Long.class,
            order,
            branch,
            p.id(),
            recipe.id(),
            p.name(),
            p.price());
    catalog.archive(scope, p.id(), catalog.get(scope, p.id()).revision());
    var before = jdbc.queryForMap("SELECT * FROM productos WHERE id=?", p.id());
    catalog.removeCategory(scope, category);
    catalog.removeCategory(scope, category);
    assertThat(catalog.categories(scope)).noneMatch(c -> c.id() == category);
    assertThat(jdbc.queryForMap("SELECT * FROM productos WHERE id=?", p.id())).isEqualTo(before);
    assertThat(
            jdbc.queryForObject(
                "SELECT receta_id FROM orden_detalles WHERE id=?", Long.class, detail))
        .isEqualTo(recipe.id());
    assertThat(
            jdbc.queryForObject(
                "SELECT activo FROM categorias_producto WHERE id=?", Boolean.class, category))
        .isFalse();
    assertThatThrownBy(
            () ->
                catalog.create(
                    scope,
                    new CreateProduct(
                        new ProductInput(
                            "NO-" + suffix,
                            "No admitido",
                            null,
                            Long.toString(category),
                            true,
                            null),
                        "10")))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  void concurrentCategoryRemovalAndProductCreationNeverCreateAProductInHiddenCategory()
      throws Exception {
    var old = product();
    catalog.archive(scope, old.id(), old.revision());
    var executor = Executors.newFixedThreadPool(2);
    var start = new CountDownLatch(1);
    try {
      var removal =
          executor.submit(
              () -> {
                start.await();
                try {
                  catalog.removeCategory(scope, category);
                  return true;
                } catch (BusinessException expected) {
                  return false;
                }
              });
      var creation =
          executor.submit(
              () -> {
                start.await();
                try {
                  catalog.create(
                      scope,
                      new CreateProduct(
                          new ProductInput(
                              "RACE-" + suffix,
                              "Producto nuevo",
                              null,
                              Long.toString(category),
                              true,
                              null),
                          "10"));
                  return true;
                } catch (BusinessException expected) {
                  return false;
                }
              });
      start.countDown();
      assertThat(List.of(removal.get(20, TimeUnit.SECONDS), creation.get(20, TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder(true, false);
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM productos p JOIN categorias_producto c ON c.id=p.categoria_id WHERE p.categoria_id=? AND p.archivado_at IS NULL AND NOT c.activo",
                  Long.class,
                  category))
          .isZero();
    } finally {
      executor.shutdownNow();
    }
  }
}

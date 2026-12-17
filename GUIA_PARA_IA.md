# Contexto y puesta en marcha para otra IA

Estado documentado: 9 de diciembre de 2026, Flyway V122. Este archivo resume el funcionamiento actual y las decisiones del dueño. Revisa los manifiestos, el código activo y las migraciones antes de modificarlo; el historial de nombres SQL o paquetes no demuestra una función habilitada.

## 1. Objetivo y experiencia de uso

Es el POS y sistema de gestión de Alvaro Rosticería. Personal de distintas edades, con poca experiencia digital, necesita tomar pedidos, cobrar e imprimir un ticket rápidamente. El dueño administra productos, fotos, compras, existencias, usuarios y dinero.

Responde en español claro. Conserva los cambios visuales del dueño. Usa texto legible, botones grandes con etiquetas, navegación estable y validaciones de dinero visibles. Trabaja por flujos completos dentro del cambio pedido, sin rediseñar todo ni añadir dependencias por anticipación.

## 2. Obtener el proyecto e instalar librerías

Para instalar en el negocio, toma a cargo la clonación, la instalación de dependencias, la descarga del respaldo privado, la restauración y el arranque. Usa la sesión de GitHub de la cuenta con acceso al respaldo y pide al dueño que intervenga si GitHub, Windows o PostgreSQL requiere su autenticación. Continúa con los pasos independientes mientras falte ese acceso. [Guía de instalación](INSTALACION_EN_EL_NEGOCIO.md)

Herramientas: Windows, Git, Java **JDK 21**, Maven **3.9**, Node.js **24** con npm, y PostgreSQL **18** si vas a restaurar la base actual que procede de PostgreSQL 18.4. Las pruebas del esquema usan PostgreSQL **16.15 desechable**. No confundir esa versión de pruebas con el destino de un respaldo de PostgreSQL 18.

```powershell
git clone https://github.com/kzapanacabrera/Rosticeria_Alvaro.git
cd Rosticeria_Alvaro
git status
java -version
mvn.cmd -version
node --version
npm.cmd --version
```

No instales librerías una por una. `npm.cmd ci` usa el archivo `frontend/package-lock.json`; Maven resuelve lo definido en `backend/pom.xml`. Conserva el lockfile y las versiones. No ejecutes `npm audit fix --force` ni actualizaciones masivas para hacer pasar un arranque.

Para preparar la entrega completa, sin iniciar servidores:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\InstalarSistema.ps1
```

El script conserva el `.env` existente o copia un ejemplo ficticio si falta, instala dependencias, ejecuta las comprobaciones y crea el JAR con la web incluida. No crea cuentas reales ni restaura datos.

## 3. Configuración privada y arranque persistente

`backend/.env` está ignorado por Git. La aplicación lo importa como propiedades desde `backend/` o desde la raíz. Usa `backend/.env.example` como referencia, sin publicar credenciales. No pidas al usuario que pegue claves de aplicación de Gmail en el chat.

Las propiedades directas `spring.datasource.url`, `.username`, `.password`, `server.port` y `spiedo.security.allowed-origins` evitan heredar variables de otros proyectos de Windows. Puerto habitual del backend persistente: **18081**. Desarrollo frontend: **5173**, con proxy a 18081.

Descarga `respaldo_20261217_123723_84046fc2.dump` desde el repositorio privado `kzapanacabrera/Rosticeria_Alvaro_Respaldo`, rama `main`. Sigue el comando y la comprobación SHA-256 de la guía. La copia corresponde al 17 de diciembre de 2026 a las 08:37, hora de Bolivia. Si el dueño informa que hubo operaciones posteriores, utiliza el respaldo más reciente que te indique. [Descarga y verificación](INSTALACION_EN_EL_NEGOCIO.md#4-descargar-el-respaldo-privado-de-github)

Restaura el archivo completo en una base nueva y vacía de PostgreSQL 18 llamada `rosdticeria_Alvaro` antes de iniciar el backend. Si ya existe una base con ese nombre, inspecciona el destino y conserva su contenido. El respaldo recupera productos, fotos, inventario, usuarios e historial. Conserva `RECOVERY_SECRET` si se trasladan los correos cifrados existentes. Tras configurar la conexión local, verifica el acceso del dueño y los datos restaurados mediante consultas de lectura. Indica la ubicación del proyecto, la dirección del sistema y el comando de inicio diario.

### Entrega para atender

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\IniciarSistema.ps1
```

Abrir `http://127.0.0.1:18081`. El JAR contiene React y Spring Boot; no iniciar Vite simultáneamente para esta modalidad. `Ctrl+C` lo detiene. El script rechaza un puerto ocupado y no mata procesos ajenos. El modo `-RedLocal` se explica en la guía del negocio.

### Desarrollo con recarga

Dos terminales, desde la raíz:

```powershell
# Terminal 1
cd backend
mvn.cmd spring-boot:run
```

```powershell
# Terminal 2
cd frontend
npm.cmd ci
npm.cmd run dev:postgres
```

Abrir `http://127.0.0.1:5173`. No iniciar otro backend si 18081 ya está ocupado. Comprueba `http://127.0.0.1:18081/api/v1/health`; la respuesta esperada es `{"status":"UP"}`.

El dueño inicia sus servicios desde Visual Studio Code. Al terminar una tarea detén las instancias temporales que tú hayas creado y conserva las ejecuciones del usuario y PostgreSQL del negocio. No cambies puertos a ciegas para ocultar un proceso duplicado.

## 4. Stack y mapa de código

- Backend: Java 21, Spring Boot 3.5.16, Spring Security con sesión y CSRF, JDBC/JPA, Flyway 11.20.3, Maven. Confirmar versiones en `backend/pom.xml`.
- Frontend: React 18, TypeScript estricto, Vite 8, React Router 7, Tailwind 3, Axios, Lucide, jsPDF y fuente Noto Sans local. Confirmar versiones en `frontend/package.json` y su lockfile.
- Es un monolito modular, no microservicios. Cada módulo posee sus escrituras y expone contratos públicos. No importar repositorios, entidades JPA o servicios privados de otro módulo ni crear ciclos.

| Ubicación | Responsabilidad |
|---|---|
| `backend/src/main/java/com/spiedopos/SpiedoPosApplication.java` | Define exactamente los paquetes activos; hay código histórico fuera del escaneo |
| `identity` | Sesión, permisos, sucursales, usuarios y recuperación de contraseña |
| `catalog` / `media` | Categorías, productos, precios, recetas/opciones y fotos en PostgreSQL |
| `inventory.infrastructure.reference` y `.stock` | Ingredientes, políticas de control, kardex, conteos y pérdidas |
| `purchasing.infrastructure.receiving` | Compras, recepción y correcciones, sin gestión activa de proveedores |
| `sales/cash/payments` en sus paquetes `.counter` | Mostrador, cobros, caja, orígenes de dinero y correcciones |
| `expenses.infrastructure.recording` | Gastos pagados/pendientes y anulaciones |
| `analytics.infrastructure.dashboard` y `.counter` | Lecturas financieras, historial y reportes |
| `printing.infrastructure.browser` | Tickets, menú y presentación de documentos |
| `platform` y `platform.api` | Salud, errores, rutas de la SPA, valores y diario idempotente |
| `frontend/src/modules/<modulo>` | Pantallas, tipos, llamadas API y componentes propios de cada área |
| `frontend/src/routes/AppRouter.tsx` | Rutas activas de React |
| `frontend/src/shared` | Utilidades y UI reutilizable, sin concentrar el negocio |
| `backend/src/main/resources/db/v3` | Evolución SQL ejecutable V100-V122 |
| `docs/contracts` | Contratos activos HTTP como apoyo; confirmar el controlador consumidor |

El dominio no debe importar Spring, JPA, HTTP u otra infraestructura. Los adaptadores de reportes pueden consultar varias tablas con sus permisos; eso no autoriza escribir tablas ajenas desde cualquier módulo.

El empaquetado Maven copia `frontend/dist` a los recursos estáticos del JAR. **Construir primero el frontend y después el backend.** Si solo compilas Java puedes empaquetar una interfaz anterior o ninguna. Para una ruta nueva comprueba también `platform/WebApplicationController.java`, que resuelve los accesos directos/recargas de la SPA; no interceptar `/api` con un catch-all de HTML.

## 5. Flujo funcional vigente

### Acceso, mostrador y usuarios

- `/` abre pedidos sin login ni habilitación de computadora, por decisión explícita del dueño. La API `/api/v1/counter/**` es pública en su alcance operativo, con CSRF para escrituras y un actor técnico por local.
- Esa decisión no vuelve públicos los reportes financieros, costos, administración ni cierre de caja. Administración/cierre exigen sesión, sucursal y permiso.
- La cuenta técnica MOSTRADOR no es una persona y no puede iniciar sesión. No presentarla en gestión de empleados.
- Contraseñas: mínimo 8 caracteres; conservar máximo de 64 caracteres/72 bytes UTF-8 y los demás controles. No publicar contraseñas ni hashes en auditoría.
- Proteger el último administrador global activo. Cambiar accesos incrementa `version_acceso` y revoca/revalida sesiones según el flujo existente.
- El correo se verifica antes de recuperar una contraseña mediante código de un uso, vencimiento e intentos limitados. Gmail usa contraseña de aplicación y configuración privada; no exponer códigos por HTTP/logs.

### Productos, recetas y opciones

- Un producto activo/ofrecido con precio positivo puede venderse y aparecer en el menú sin receta ni vínculo de inventario. Mantener el aviso administrativo de configuración pendiente, sin bloquear a la cajera por esa falta.
- Una bebida puede vincularse a un ingrediente por unidad mediante la composición interna de venta DIRECTA, sin redactar una receta manual.
- Las recetas tienen versiones. Publicar congela una versión; editar una guardada conserva la histórica mediante el flujo vigente. No borrar físicamente recetas ni documentos usados por ventas.
- Preguntas y opciones del pedido se configuran por producto, sin recargo. Sus especificaciones quedan en el detalle interno; no se imprimen como notas en el ticket del cliente.
- Algunos productos usan precio dentro de un rango y botones rápidos; el servidor comprueba rango y revisión antes del cobro.

### Ingredientes, compras e inventario

- La política pertenece al ingrediente y afecta todos los productos que lo usan: `AUTOMATICO`, `MANUAL` o `SIN_CONTROL`. Los ingredientes anteriores conservan AUTOMATICO.
- AUTOMATICO: compras suman y ventas descuentan las cantidades de receta/vínculo, sin permitir saldo negativo.
- MANUAL: compras suman; vender no descuenta por plato. Actualizar por consumo general o conteo físico. No inventar gramos de arroz para desbloquear ventas.
- SIN_CONTROL: la compra conserva cantidad e importe, sin agregar ni consumir stock. Sigue en ingredientes/compras, sin presentarlo como saldo disponible en inventario.
- Una receta puede mezclar pollo automático y arroz manual. En unidades se conservan fracciones: 0,5, 0,25 y 0,125, con hasta seis decimales.
- Registrar llegada pide directamente ingrediente, cantidad en unidad base y precio total. No volver al flujo de agregar línea/presentación obligatoria. Las conversiones usan utilidades existentes y no equivalencias universales de saco/quintal.
- `compra_detalles.afecta_inventario` congela si la recepción sumó stock. Devoluciones posteriores respetan ese dato aunque cambie la política.
- `orden_control_inventario` congela políticas de venta, incluso para detalles sin consumos. `inventoryRevision` permite detectar cambios entre cotización y cobro. Recuperar una operación confirmada no descuenta otra vez.
- COUNT significa saldo físico final; genera solo la diferencia con el kardex. No es una cantidad a restar ni un movimiento de dinero.

### Cobro, caja y documentos

- Finalizar pedido cobra, registra venta y permite imprimir. Efectivo rápido y pago combinado efectivo + QR se confirman atómicamente.
- Se conservan UUID de operación para reintentos, sin repetir cobro/stock por una respuesta perdida. No sustituir una operación pendiente por otra clave antes de comprobar su resultado.
- Los pagos administrativos admiten comprobante PDF/imagen y separan efectivo de caja, banco/QR de caja, efectivo externo y banco externo. No omitir el efecto de una caja abierta para corregir un pago.
- Tickets sencillos de 58/80 mm, reimpresión e historial por período/número. Numeración diaria atómica existente; no renumerar históricos.
- La vista previa/configuración del dueño se congela al emitir tickets nuevos. No sustituir `frontend/public/brand/alvaro-logo-v1.png` para cambiar retrospectivamente documentos antiguos.
- Imprimir desde el navegador no certifica que salió papel. No prometer integración fiscal, impresora directa ni confirmación bancaria automática.
- Menú imprimible/PDF consulta productos y precios vigentes, con logo/colores y una foto decorativa; no depender de la existencia de receta para incluir productos.

### Resumen principal de dinero

`moneyFlow`, `previousMoneyFlow` y `moneyDays` son el enfoque principal de pantalla/PDF. El resultado es ventas cobradas netas menos compras pagadas, otros gastos pagados, adelantos y retiros, más aportes/entradas adicionales.

**Compra recibida el lunes y pagada el martes: se resta el martes.** Una compra pendiente no resta dinero al recibirse; los abonos pertenecen a sus fechas. Correcciones sin movimiento de dinero no cambian el resultado monetario. Las recuperaciones se muestran cuando se registran.

`v_flujo_dinero` evita contar dos veces el mismo documento/pago y sus representaciones de caja/tesorería. Apertura de caja no es venta. Los campos anteriores de costos/devengo permanecen por compatibilidad, pero no deben volver a ser el resultado principal ni bloquearlo por costo de receta pendiente.

Los nuevos gastos ya pagados guardan `pagado_en`; documentos anteriores sin ese instante usan su movimiento de caja o fecha registrada. No inventar fechas históricas ni confundir resultado de dinero con saldo bancario o utilidad contable.

### Funciones retiradas

No reintroducir gestión de proveedores, rol/pantalla/API de cocina, tandas de pollo, hornos o carga de horno. V115-V117 conservaron tablas y referencias históricas. Que una tabla o un paquete todavía se llame producción/proveedor no habilita su uso operativo. No escanear módulos legacy completos para resolver un import o un arranque.

## 6. Base de datos y seguridad de cambios

Flyway es la evolución ejecutable. V100 conserva el snapshot V3 y V101-V122 contienen los cambios posteriores. No reescribir migraciones aplicadas, reparar checksums para ocultar cambios, habilitar `ddl-auto:update` ni ejecutar `clean` sobre una base existente. El TXT V3 de la raíz sirve como referencia y para las pruebas; no es otra instalación que ejecutar después de restaurar.

La base actual V122 tiene 80 tablas de negocio más el historial Flyway. Las fotos y comprobantes cargados están en PostgreSQL. Restaurar el respaldo completo conserva registros, binarios, secuencias y migraciones. No usar exportaciones CSV ni recrear registros a mano para migrarla.

V3 ya modifica stock, costos, correlativos y auditoría mediante funciones/triggers. Invoca su operación una vez; no dupliques efectos desde JPA, eventos o frontend. Usa NUMERIC/BigDecimal para dinero/cantidades. IDs BIGINT se exponen como cadenas en JSON/TypeScript, sin convertirlos a number. Instantes TIMESTAMPTZ/Instant y fechas operativas en `America/La_Paz`.

Deriva usuario/permisos de la sesión y `identity.api.CurrentAccess`. Comprueba sucursal y referencias en el servidor. No autorices por ocultar botones ni por un rol enviado en JSON. Mantén CSRF y orígenes explícitos; no soluciones un 403 abriendo todos los orígenes.

No ejecutar fixtures financieros, limpiar documentos ni restablecer contraseñas en la base del negocio como prueba implícita. Los utilitarios de `src/test/.../support` no son el arranque operativo ni endpoints de recuperación, y algunos están limitados a estados históricos. No ejecutar RestoreOwnerAccess/PrepareLocalDatabase sobre una copia restaurada por probar.

## 7. Pruebas y entorno desechable

Comprobaciones habituales, en cada carpeta:

```powershell
# frontend/
npm.cmd ci
npm.cmd test
npm.cmd run lint
npm.cmd run format:check
npm.cmd run build
```

```powershell
# backend/ (despues de construir frontend)
mvn.cmd verify
```

JUnit/ArchUnit, Vitest y sus librerías se instalan desde los manifiestos. Los tests de base de datos usan PostgreSQL real temporal, no H2. `V3SchemaTest` necesita el TXT raíz y `docs/database/PRUEBAS_MODELO_V3.sql`, incluidos expresamente en Git. No elimines esos archivos al limpiar documentación. Las regresiones de una migración histórica fijan su versión objetivo; las pruebas de instalación completa verifican el estado vigente.

Para navegador utiliza un entorno temporal independiente. Ejemplo, en terminales separadas:

```powershell
# Terminal 1, desde backend/: demo aislada, sin Gmail real
mvn.cmd test-compile "-Dexec.mainClass=com.spiedopos.support.LocalDemo" "-Dexec.classpathScope=test" "-Dspiedo.demo.port=18187" "-Dspiedo.demo.frontend-port=5187" "-Dspiedo.demo.access-file=target/practica-access.json" org.codehaus.mojo:exec-maven-plugin:3.5.1:java
```

```powershell
# Terminal 2, desde frontend/
npx.cmd playwright install chromium
$env:SPIEDO_E2E_PORT="5187"
$env:SPIEDO_API_PROXY_TARGET="http://127.0.0.1:18187"
$env:SPIEDO_E2E_ACCESS_FILE="../backend/target/practica-access.json"
$env:SPIEDO_E2E_REUSE="false"
npx.cmd playwright test counter.spec.ts purchasing.spec.ts order-options-prices.spec.ts zzzzz-units.spec.ts zzzzzz-payments-recipes.spec.ts zzzzzzz-flexible-stock.spec.ts
```

Esos accesos son temporales y privados; no se suben a Git ni son las cuentas reales del negocio. El runner inicia y detiene su Vite. Al terminar detén LocalDemo con Ctrl+C y verifica que también terminó su PostgreSQL temporal. No conectes las pruebas de navegador al backend persistente por ahorrar pasos.

Elige las pruebas según el cambio, con casos de permisos/sucursal, dinero exacto, rollback, concurrencia, reintentos, respuesta perdida y conservación histórica cuando corresponda. En UI comprueba teclado, vacíos/errores, celular y texto al 200 %. No afirmar que toda una batería/hardware/correo pasó si solo compilaste o corriste pruebas seleccionadas.

## 8. Reglas al modificar y entregar

1. Identifica el flujo, módulo y tablas afectados; conserva cambios ajenos.
2. Mantén alineados migración incremental, backend, tipos/cliente y contrato activo. Si añades un módulo, registra únicamente sus paquetes adaptados en el arranque.
3. Reutiliza `shared/ui/Combobox.tsx` para elegir registros con búsqueda integrada. No reintroducir input/botón Buscar separado para el mismo selector. Los filtros de listados y selecciones fijas son distintos.
4. Reutiliza `MeasuredQuantity`, las conversiones exactas y la calculadora opcional. No redondees una conversión pequeña a cero ni guardes un valor anterior cuando la entrada actual es inválida.
5. Conserva historial. Eliminación lógica/restauración donde existe; anulaciones, devoluciones y correcciones para documentos financieros. No borrar órdenes o movimientos por resolver un error de formulario.
6. No guardar credenciales, importes privados o datos de clientes en almacenamiento del navegador fuera del alcance ya definido. Los diarios idempotentes existentes tienen su contrato; no cambiar sus huellas sin compatibilidad.
7. Comprueba el área cambiada, recompila web antes del JAR y comunica evidencia y límites reales. No dejar servidores temporales corriendo.
8. Revisa `git diff --cached` antes de publicar. Solo se permiten código, recursos, pruebas, contratos actuales, scripts y estas guías. Credenciales, dumps, informes y datos locales permanecen fuera de Git.

Los contratos incluidos son una ayuda para mantener tipos y transporte. Si detectas una diferencia con el código vigente, investígala y corrige el flujo afectado; no trates un documento antiguo como autorización para reactivar funciones retiradas.

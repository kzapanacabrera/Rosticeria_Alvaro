# Instalar el sistema y trasladar la base al negocio

Guía para Windows actualizada el 17 de diciembre de 2026. Ejecuta los comandos desde PowerShell en Visual Studio Code o una terminal de Windows.

## 1. Qué se traslada

Para delegar la instalación, abre la carpeta del proyecto en Codex y pídele que siga esta guía y `GUIA_PARA_IA.md` hasta completar la descarga, restauración y arranque. Si falta la carpeta, dale el enlace del repositorio del programa. Tu intervención puede ser necesaria para iniciar sesión en GitHub, autorizar instalaciones de Windows o introducir la contraseña local de PostgreSQL.

| Parte | Cómo llega al negocio |
|---|---|
| Programa, logo, foto decorativa del menú y fuente | Descargando este repositorio |
| Productos creados, sus fotos, categorías, precios, recetas, opciones, existencias, compras, ventas, tickets y usuarios | Descargando y restaurando el respaldo completo de PostgreSQL desde el [repositorio privado](https://github.com/kzapanacabrera/Rosticeria_Alvaro_Respaldo) |
| Conexión y configuración privada de correo | Configurando `backend/.env` en la computadora del negocio. Si quieres trasladar la configuración de Gmail, lleva una copia privada del archivo |

**Sí se verán los productos que ya creaste con sus imágenes**, siempre que restaures la base actual completa y elijas el mismo local. Las fotos de los productos están guardadas en PostgreSQL; no necesitas copiar una carpeta de fotos subidas.

Entra al sistema con tus credenciales habituales de la web después de restaurar el respaldo. Usa las credenciales del PostgreSQL de esa computadora para configurar la conexión.

Los respaldos incluyen todos los datos que existen al generarlos, también los registros de prueba que aún conserves. Esta guía no borra ni limpia información.

## 2. Preparar la computadora del negocio

Instala estas herramientas de 64 bits y vuelve a abrir la terminal después:

- [Git para Windows](https://git-scm.com/downloads/win).
- [Java JDK 21, Eclipse Temurin](https://adoptium.net/temurin/releases/?version=21): selecciona Windows, x64 y JDK. Activa su incorporación al PATH/JAVA_HOME en el instalador.
- [Apache Maven 3.9](https://maven.apache.org/download.cgi): si usas el ZIP, descomprímelo y añade su carpeta `bin` al PATH de Windows.
- [Node.js 24 LTS](https://nodejs.org/en/download): incluye npm. Las demás librerías las descargará el instalador del proyecto; no instalarlas una por una ni cambiar sus versiones manualmente.
- [PostgreSQL 18 para Windows](https://www.postgresql.org/download/windows/), con pgAdmin y herramientas de línea de comandos. Para trasladar nuestra base 18.4 utiliza la misma versión principal 18, con una actualización de mantenimiento compatible. Conserva el usuario/contraseña que definas al instalar y el puerto local 5432. No intentes importar este respaldo de PostgreSQL 18 sobre PostgreSQL 16.

Comprueba en una terminal nueva:

```powershell
git --version
java -version
mvn.cmd -version
node --version
npm.cmd --version
& "C:\Program Files\PostgreSQL\18\bin\pg_dump.exe" --version
```

Java debe ser 21 y Node debe ser 24. El servicio de PostgreSQL debe estar iniciado. Visual Studio Code es opcional para atender, pero sirve para configurar y mantener el sistema.

## 3. Descargar y preparar el programa en el negocio

Abre una carpeta donde guardarás el sistema y ejecuta:

```powershell
git clone https://github.com/kzapanacabrera/Rosticeria_Alvaro.git
cd Rosticeria_Alvaro
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\InstalarSistema.ps1
```

El último comando instala las dependencias con `npm ci`, construye la web, comprueba formato/código, ejecuta las pruebas y compila el backend con Maven. Las pruebas de base de datos usan PostgreSQL temporal separado; no cargan compras o ventas en la base del negocio.

Este proceso necesita Internet la primera vez y puede tardar varios minutos. Termina creando:

```text
backend/target/spiedo-backend-0.0.1-SNAPSHOT.jar
```

**Todavía no inicies el programa. Primero restaura la base**, para que Flyway no cree una instalación vacía en el destino de la importación.

## 4. Descargar el respaldo privado de GitHub

El archivo `respaldo_20261217_123723_84046fc2.dump` contiene la base `rosdticeria_Alvaro` tal como estaba el **17 de diciembre de 2026 a las 08:37, hora de Bolivia**. Está disponible para la cuenta `kzapanacabrera` y las cuentas a las que el dueño conceda acceso. [Repositorio privado del respaldo](https://github.com/kzapanacabrera/Rosticeria_Alvaro_Respaldo)

Ejecuta estos comandos desde la raíz del programa en la computadora del negocio.

```powershell
git clone --depth 1 --branch main https://github.com/kzapanacabrera/Rosticeria_Alvaro_Respaldo.git .\backend\local-data\traslado-postgres
if ($LASTEXITCODE -ne 0) { throw "Revisa el acceso al repositorio privado o si la carpeta ya existe." }

$respaldoNegocio = (Resolve-Path -LiteralPath '.\backend\local-data\traslado-postgres\respaldo_20261217_123723_84046fc2.dump').Path
$hashEsperado = '0D99B910E4DD766AAB5E3EB34BC508823827A8FD7718DD3EEC07144C334117E3'
if ((Get-FileHash -LiteralPath $respaldoNegocio -Algorithm SHA256).Hash -ne $hashEsperado) {
    throw "El respaldo descargado difiere del archivo verificado. Revisa la descarga antes de restaurar."
}
```

Si Git pide acceso, inicia sesión en la ventana oficial de GitHub que abre Git para Windows. Si la carpeta `traslado-postgres` ya existe, verifica el archivo y su huella antes de reutilizarlo. Esa carpeta queda excluida del repositorio público del programa.

Si hubo operaciones después de las 08:37, usa un respaldo más reciente para incluirlas. Cuando termines de atender en la computadora anterior, puedes generar otra copia con `scripts/RespaldarBase.ps1`. Usa esa copia para el traslado definitivo y empieza a registrar operaciones en la computadora del negocio una vez verificada la restauración.

Si trasladas la recuperación por Gmail, copia `backend/.env` por un medio privado y conserva el mismo `RECOVERY_SECRET`. Configura la conexión de PostgreSQL con los datos de la computadora del negocio.

## 5. Restaurar el respaldo en PostgreSQL del negocio

El destino debe ser una base nueva y vacía. No combines la importación con un TXT instalador ni con una base que el backend ya haya inicializado.

### Opción A: comandos completos

Ejecuta este bloque desde la raíz del programa. Si guardaste el respaldo en otra ubicación, ajusta `$respaldoNegocio`. PostgreSQL te pedirá su contraseña local al ejecutar los comandos.

```powershell
$pgBin = "C:\Program Files\PostgreSQL\18\bin"
$respaldoNegocio = ".\backend\local-data\traslado-postgres\respaldo_20261217_123723_84046fc2.dump"

if (-not (Test-Path -LiteralPath $respaldoNegocio)) { throw "No se encontro el respaldo." }

# Leer el archivo no modifica la base.
& "$pgBin\pg_restore.exe" --list $respaldoNegocio | Out-Null
if ($LASTEXITCODE -ne 0) { throw "El archivo no es un respaldo Custom valido." }

# Crea una base nueva. Si ese nombre ya existe, se detiene sin sobrescribirlo.
& "$pgBin\createdb.exe" -h 127.0.0.1 -p 5432 -U postgres -W --template=template0 --encoding=UTF8 rosdticeria_Alvaro
if ($LASTEXITCODE -ne 0) { throw "No se creo una base nueva. No continues sobre una base existente." }

# Importa estructura, datos y secuencias en una sola transaccion.
& "$pgBin\pg_restore.exe" -h 127.0.0.1 -p 5432 -U postgres -W --dbname=rosdticeria_Alvaro --no-owner --no-privileges --single-transaction --exit-on-error $respaldoNegocio
if ($LASTEXITCODE -ne 0) { throw "La restauracion fallo y se revirtio. No inicies el sistema hasta resolver el error." }
```

Usa la contraseña de PostgreSQL de la computadora del negocio. Si instalaste con otro usuario, sustituye `postgres` en ambos comandos y en la configuración posterior. No hace falta crear en Windows las cuentas de cajeros: son usuarios internos que viajan en el respaldo.

Si la base ya existe, no la borres por resolver este mensaje. Comprueba si contiene información y utiliza otra base nueva/vacía o pide ayuda. El comando de esta guía se detiene para conservarla.

### Opción B: pgAdmin

1. Conecta al servidor local PostgreSQL 18.
2. En Databases crea una base nueva llamada exactamente **rosdticeria_Alvaro**, con UTF8 y propietario `postgres` o tu usuario local.
3. Botón derecho en esa base → **Restore/Restaurar** → elige el `.dump` de formato Custom.
4. Restaura todas las secciones: estructura previa, datos y estructura posterior. En las opciones selecciona **No owner**, **No privileges**, **Single transaction** y **Exit on error**, si la versión de pgAdmin las muestra con esos nombres. No actives limpieza/eliminación del destino.
5. Comprueba que el proceso termina sin errores. No ejecutes el TXT V3 después.

La restauración conserva las migraciones Flyway. No hay que hacer baseline, reparar checksums ni volver a instalar las tablas.

## 6. Configurar la conexión privada

En la carpeta descargada del negocio, reemplaza el ejemplo ficticio `backend/.env` por la copia privada que llevaste. Si no tienes esa copia, parte de `backend/.env.example` y configura los valores manualmente.

Revisa estas propiedades, usando la contraseña de PostgreSQL de **esa computadora**:

```properties
spring.datasource.url=jdbc:postgresql://127.0.0.1:5432/rosdticeria_Alvaro
spring.datasource.username=postgres
spring.datasource.password=CAMBIAR_POR_LA_CLAVE_LOCAL
server.port=18081
SERVER_ADDRESS=127.0.0.1
SESSION_COOKIE_SECURE=false
spiedo.security.allowed-origins=http://127.0.0.1:18081,http://localhost:18081,http://127.0.0.1:5173,http://localhost:5173
```

Esas líneas son un ejemplo: **no contienen la contraseña real**. Conserva las otras propiedades privadas de correo y recuperación al editar. No pongas claves en archivos del frontend ni en variables `VITE_`, porque se publican en el navegador.

Si no vas a usar Gmail de momento, deja `RECOVERY_MAIL_ENABLED=false`. Esto no impide entrar con los usuarios restaurados.

## 7. Abrir el sistema para atender

Desde la raíz de la carpeta descargada:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\IniciarSistema.ps1
```

Espera el inicio del servidor en **18081** y abre **http://127.0.0.1:18081**. Ahí están frontend y backend juntos. Mantén esa terminal abierta; para detener el programa pulsa **Ctrl+C**. No hace falta ejecutar `npm run dev` para atender.

El mostrador abre directamente para tomar pedidos. Entra a administración con el usuario del dueño que ya utilizabas y selecciona el mismo local. La base restaurada conserva sus usuarios; el repositorio no publica sus contraseñas.

Puedes guardar esa dirección como favorito del navegador. Cada día inicia PostgreSQL si su servicio no está automático, ejecuta el script y abre el favorito. No necesitas volver a instalar las librerías cada mañana.

## 8. Comprobar que la copia quedó bien

1. Abre `http://127.0.0.1:18081/api/v1/health`: debe responder `{"status":"UP"}`.
2. Entra como dueño y revisa **Productos y precios**: nombres, precios y fotos iguales.
3. Revisa **Inventario** en el local correcto y compara las cantidades con la computadora original.
4. Revisa **Lo vendido**, un ticket anterior y el **Resumen del negocio** con las fechas que correspondan.
5. Abre **Pedidos** y el **Menú** para comprobar los productos visibles. No necesitas registrar otra venta para comprobar la importación.
6. Configura la impresora como se indica abajo y prueba la impresión con una venta existente.

### Epson de 80 mm en el mostrador

Al cobrar con impresión o pulsar **Imprimir ticket**, el navegador envía dos páginas en un solo trabajo. La primera es el ticket completo para el cliente. La segunda lleva el número del ticket y las cantidades, los productos y sus especificaciones para la mesera. Ambas usan papel de 80 mm.

1. En **Impresoras y escáneres**, abre **EPSON TM-T20III Receipt**. Conserva **Roll Paper 80 x 297 mm** en las preferencias de papel.
2. En **Preferencias de impresión → Alimentación y corte**, selecciona **Página [Alimentación, Corte]** y guarda el cambio. Así la Epson corta entre las dos páginas.
3. Para imprimir sin el diálogo de Chrome, establece la Epson como impresora predeterminada y crea un acceso directo a Chrome con estos argumentos. Usa la ruta del ejecutable de Chrome de tu equipo y conserva un perfil separado para la caja.

   ```text
   --user-data-dir="%LOCALAPPDATA%\RosticeriaTools\CajaChrome" --kiosk-printing --app=http://127.0.0.1:18081/?sucursal=1
   ```

4. Cierra y vuelve a abrir la ventana de caja después de cambiar las preferencias de impresión. En **Lo vendido → Todos los tickets del período**, abre una venta existente y reimprímela para comprobar el ancho, el contenido y el corte.

Si el programa abre pero no aparecen tus productos, verifica primero el nombre de base en `.env`, el resultado de la restauración y el local seleccionado. No cargues nuevamente los productos para ocultar una conexión a la base equivocada.

La computadora anterior y la del negocio son bases independientes después de copiar el respaldo. Desde el traslado, registra las operaciones en la base del negocio. Git no sincroniza ventas, fotos cargadas ni inventario.

## 9. Otros equipos dentro del negocio

Para atender desde varias computadoras, mantén **una sola base y servidor** en la computadora principal. Los demás equipos solo abren el navegador hacia ella; no importes una base distinta en cada caja.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\IniciarSistema.ps1 -RedLocal
```

En los otros equipos abre `http://IP-DE-LA-COMPUTADORA-PRINCIPAL:18081`. Configura una IP reservada para ese equipo y permite el puerto 18081 solo en la red privada de Windows. Si añades orígenes a `.env`, usa esa dirección concreta, sin comodines. PostgreSQL permanece local; no necesitas abrir el puerto 5432 a las otras cajas.

El servidor principal debe estar encendido para atender. Esta configuración es para la red del negocio. Publicarlo en Internet requiere una instalación con HTTPS y configuración específica.

## 10. Actualizar y respaldar después

Para instalar una actualización, termina las operaciones, detén el programa con Ctrl+C y genera un respaldo antes de migrar una base del negocio con datos reales. Desde la raíz:

```powershell
git pull --ff-only
if ($LASTEXITCODE -ne 0) { throw "No se actualizo el codigo. Revisa el mensaje antes de continuar." }
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\InstalarSistema.ps1
if ($LASTEXITCODE -ne 0) { throw "No se preparo la nueva version." }
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\IniciarSistema.ps1
```

El instalador conserva `.env` si ya existe. Iniciar el backend aplica únicamente las migraciones pendientes; no vuelve a importar datos ni reinstala V100. Un `git pull` no reemplaza la base de datos y no actualiza por sí solo un JAR ya compilado.

Ejecuta periódicamente `scripts/RespaldarBase.ps1` y conserva copias privadas fuera de la computadora principal. `.gitignore` excluye los respaldos y secretos del repositorio público del programa.

## Si algo falla

| Mensaje | Qué revisar |
|---|---|
| `java`, `mvn`, `node` o `git` no reconocido | Herramienta instalada, PATH y terminal nueva |
| Fallo al descargar dependencias | Conexión a Internet; no borres package-lock.json ni cambies versiones por probar |
| Puerto 18081 ocupado | Ya hay un backend abierto; detén su terminal anterior con Ctrl+C |
| PostgreSQL no conecta o contraseña rechazada | Servicio PostgreSQL, nombre exacto de base, usuario, contraseña y puerto en `.env` |
| Errores de migración o checksum | Confirma que código y respaldo corresponden. No ejecutes `clean`, `repair` ni el TXT para forzar el arranque |
| Recuperación por correo no disponible | Configuración privada de Gmail; no se arregla con una librería del frontend |
| Pantalla sin imágenes de los productos | Respaldo completo, base/local correctos; no basta con clonar el código |

## Documentación de referencia

- [Respaldo lógico de PostgreSQL](https://www.postgresql.org/docs/18/backup-dump.html): el respaldo es consistente y los formatos no textuales se restauran con pg_restore.
- [Opciones de pg_restore](https://www.postgresql.org/docs/18/app-pgrestore.html): restauración sin propietario/permisos originales y con una transacción.
- [Guía de contexto para otra IA](GUIA_PARA_IA.md).

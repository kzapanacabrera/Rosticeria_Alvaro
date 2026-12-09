# Instalar el sistema y trasladar la base al negocio

Guía para Windows, preparada el 9 de diciembre de 2026. Código y base actuales: V122. Ejecuta los comandos desde PowerShell en Visual Studio Code o una terminal de Windows.

## 1. Qué se traslada y qué debes llevar aparte

Hay tres partes:

| Parte | Cómo llega al negocio |
|---|---|
| Programa, logo, foto decorativa del menú y fuente | Descargando este repositorio |
| Productos creados, sus fotos, categorías, precios, recetas, opciones, existencias, compras, ventas, tickets y usuarios | Restaurando el respaldo completo de PostgreSQL |
| Conexión y configuración privada de correo | Copiando `backend/.env` por un medio privado y adaptando la conexión |

**Sí se verán los productos que ya creaste con sus imágenes**, siempre que restaures la base actual completa y elijas el mismo local. Las fotos de los productos están guardadas en PostgreSQL; no necesitas copiar una carpeta de fotos subidas.

Descargar GitHub por sí solo no trae los registros. El respaldo también conserva las contraseñas de los usuarios en su forma protegida: se entra con las contraseñas actuales de la web. La contraseña de PostgreSQL es otra distinta.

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

## 3. En la computadora actual: exportar la base

Hazlo cuando ya hayas terminado de registrar operaciones en esta computadora. Durante el traslado deja de vender aquí; cualquier operación registrada después del respaldo no estará en la copia del negocio.

Desde la raíz del proyecto actual:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\RespaldarBase.ps1
```

El script lee tu conexión privada de `backend/.env`, genera un archivo `.dump` y muestra su ruta, dentro de `backend/local-data/backups/`. No cambia el inventario ni borra documentos. Si PostgreSQL está en otra carpeta, añade `-PostgresBin "RUTA\PostgreSQL\18\bin"` al comando.

Lleva al negocio por USB u otro medio privado:

1. El archivo `.dump` que acabas de generar.
2. Una copia de `backend/.env` para conservar la configuración privada. Este archivo contiene contraseñas: no subirlo al repositorio ni enviarlo a otra IA.

Si usas la recuperación por Gmail, conserva el mismo `RECOVERY_SECRET`. Cambiarlo puede impedir leer trabajos de correo cifrados que ya estaban guardados. Los datos SMTP se configuran solamente en el servidor.

También puedes exportar desde pgAdmin: botón derecho en **rosdticeria_Alvaro → Backup/Respaldo**, formato **Custom**, respaldo completo de estructura y datos, sin seleccionar solo determinadas tablas. No uses exportación CSV para este traslado.

## 4. En el negocio: descargar y preparar el programa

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

## 5. Restaurar el respaldo en PostgreSQL del negocio

El destino debe ser una base nueva y vacía. No combines la importación con un TXT instalador ni con una base que el backend ya haya inicializado.

### Opción A: comandos completos

Coloca el respaldo en una carpeta privada, por ejemplo `C:\RosticeriaPrivado`. Ajusta la ruta real del archivo en este bloque. No escribas la contraseña dentro del comando: las herramientas la pedirán al ejecutarse.

```powershell
$pgBin = "C:\Program Files\PostgreSQL\18\bin"
$respaldoNegocio = "C:\RosticeriaPrivado\respaldo_QUE_COPIASTE.dump"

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
6. Configura la impresora térmica de Windows y comprueba papel de 58/80 mm, márgenes, escala y corte. Es un ticket sencillo, no una factura fiscal.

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

Ejecuta periódicamente `scripts/RespaldarBase.ps1` y conserva copias privadas fuera de la computadora principal. `.gitignore` excluye los respaldos y secretos de GitHub.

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

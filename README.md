# Alvaro Rosticería

Sistema de pedidos, cobros, tickets, productos, inventario, compras, usuarios y resumen del negocio. Frontend React/TypeScript y backend Java 21/Spring Boot, con PostgreSQL persistente y migraciones Flyway V100-V122.

**Para instalar en la computadora del negocio y trasladar la base actual:** [seguir esta guía](INSTALACION_EN_EL_NEGOCIO.md).

**Para continuar el desarrollo con otra IA:** [contexto técnico y puesta en marcha](GUIA_PARA_IA.md).

La entrega se construye en un JAR que incluye la web. Una vez instalado, se abre en `http://127.0.0.1:18081`; no es necesario iniciar Vite para atender.

## Qué contiene este repositorio

- Código, pruebas, configuración de compilación y dependencias fijadas en package-lock.json.
- Migraciones de base de datos y recursos de la interfaz: logo, foto decorativa y fuente con su licencia.
- Scripts para instalar, preparar, iniciar y respaldar el sistema.
- Ejemplos de configuración con valores ficticios.
- El TXT V3 y una prueba SQL utilizados por las comprobaciones automáticas. **No ejecutarlos sobre una base existente o restaurada.**

El programa está en este repositorio público y el respaldo de PostgreSQL del 17 de diciembre de 2026 está en un repositorio privado de la cuenta del dueño. `.gitignore` excluye `.env`, respaldos, informes, capturas, logs y carpetas generadas del repositorio del programa. [Repositorio privado del respaldo](https://github.com/kzapanacabrera/Rosticeria_Alvaro_Respaldo)

## Instalación resumida (Windows)

Requiere Git, Java 21 JDK, Maven 3.9, Node.js 24 y PostgreSQL 18 para trasladar la base actual. Se necesita Internet para descargar el proyecto y preparar las dependencias.

```powershell
git clone https://github.com/kzapanacabrera/Rosticeria_Alvaro.git
cd Rosticeria_Alvaro
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\InstalarSistema.ps1
```

Antes del primer inicio, descarga el respaldo privado, restáuralo en PostgreSQL y configura `backend/.env` con la conexión del negocio. El respaldo incluye los productos, las fotos y los usuarios. [Pasos para descargarlo y restaurarlo](INSTALACION_EN_EL_NEGOCIO.md#4-descargar-el-respaldo-privado-de-github)

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\IniciarSistema.ps1
```

## Desarrollo y comprobaciones

- Backend desde `backend/`: `mvn.cmd verify` (PostgreSQL 16.15 desechable en las pruebas, sin operaciones sobre la base del negocio).
- Frontend desde `frontend/`: `npm.cmd ci`, `npm.cmd test`, `npm.cmd run lint`, `npm.cmd run build`.
- Preparación conjunta: `scripts/PrepararEntrega.ps1`, después de instalar las dependencias.
- Desarrollo con recarga: `mvn.cmd spring-boot:run` en backend y `npm.cmd run dev:postgres` en frontend. Esta modalidad usa dos procesos; no iniciarla a la vez que el JAR en el mismo puerto.

La modalidad de entrega documentada es Windows con PostgreSQL local y un JAR que sirve ambas partes. Los contenedores y documentos históricos del equipo de desarrollo no se incluyen en esta entrega.

# Bitácora de Cambios y Correcciones (`CHANGELOG`)

**Curso:** Arquitectura de Software y Diseño de Soluciones (UTEC Posgrado – MRREE)  
**Docente:** Jorge Valenzuela Posadas  
**Repositorio oficial (`upstream`):** `https://github.com/elwolfy/mrree-arquitectura-software`

Este archivo documenta las correcciones publicadas en la rama `main` del repositorio oficial después del inicio del curso, explicando el problema observado, la causa técnica y los pasos exactos para sincronizar su **Fork**, su **repositorio local** y su entorno (**Docker** y **Eclipse**).

---

## Cómo actualizar su Fork, Clon Local y Eclipse (Resumen Rápido)

Cada vez que el docente publique una nueva corrección en `main`:

1. **Actualizar su Fork en GitHub:**
   * Abra su repositorio en GitHub: `https://github.com/<su-usuario>/mrree-arquitectura-software`.
   * Haga clic en **Sync fork** $\rightarrow$ **Update branch**.
2. **Traer los cambios a su computadora (PowerShell):**
   ```powershell
   cd C:\utec-mrree\repos\mrree-arquitectura-software
   git pull origin main
   ```
3. **Refrescar Eclipse:**
   * Seleccione el proyecto afectado en *Package Explorer* y presione **`F5`** (*Refresh*). Si hubo cambios de dependencias o clases nuevas, ejecute **`Alt + F5`** (*Maven $\rightarrow$ Update Project...*).
4. **Reconstruir el contenedor Docker afectado** *(según indique cada cambio debajo)*.

---

## Historial de Correcciones

| ID | Fecha | Módulo(s) | Resumen del cambio |
| :---: | :---: | :--- | :--- |
| **CHG-05** | 2026-12-02 | `docs/ddd` (Módulo 2 S3) | Agregar solución desarrollada del Laboratorio S3 (*Event Storming*): documento paso a paso y JSON cargable en el tablero |
| **CHG-04** | 2026-12-02 | `docs/ddd` (Módulo 2 S3) | Incorporar tablero interactivo HTML de *Event Storming* (`tablero-event-storming-legalizacion.html`) sin necesidad de cuenta Miro |
| **CHG-03** | 2026-12-01 | `m2-integracion`, `m3-datos`, `m4-observabilidad` | Evitar cabeceras CORS y `X-Correlation-Id` duplicadas en el API Gateway |
| **CHG-02** | 2026-11-26 | `m1-estilos` | Permitir acceso a PostgreSQL en `localhost:5432` para Modo Híbrido en Eclipse |
| **CHG-01** | 2026-11-26 | `m1`–`m4` (`.gitignore`) | Corregir regla `out/` en `.gitignore` e incorporar paquetes `port/out` y `adapter/out` |

---

### CHG-05 — Solución del Laboratorio S3: Event Storming de la Legalización (`docs/ddd/`)
* **Fecha:** 2026-12-02
* **Archivos agregados:**
  * `docs/ddd/solucion-event-storming-legalizacion.md` *(resolución completa de los 5 pasos de la Diapositiva 32: Eventos, Línea de tiempo Síncrona/Asíncrona, Comandos/Actores/Agregados/Externos/Políticas/Vistas, 5 Bounded Contexts y contraste con `m2-integracion/` y `context-map.md`)*
  * `docs/ddd/event-storming-legalizacion-solucion.json` *(archivo JSON cargable directamente desde el botón `📂 Cargar JSON` de `tablero-event-storming-legalizacion.html`)*
* **Qué ejecutar tras `git pull`:** abrir `docs/ddd/solucion-event-storming-legalizacion.md` o cargar `event-storming-legalizacion-solucion.json` dentro de `tablero-event-storming-legalizacion.html`.

---

### CHG-04 — Tablero Interactivo de Event Storming en `docs/ddd/` (Sin cuenta Miro)
* **Fecha:** 2026-12-02 · **Commit:** `f01617f`
* **Archivo agregado:** `docs/ddd/tablero-event-storming-legalizacion.html`
* **Motivo:** Facilitar el taller práctico de *Event Storming* de la legalización consular (Módulo 2 · Sesión 3 · Diapositiva 32) sin depender de licencias ni enlaces externos de Miro.
* **Qué incluye:**
  * Pizarra interactiva 100 % offline (se abre con doble clic en Chrome o Edge) con notas adhesivas arrastrables y editables en los colores oficiales de *Event Storming* (Evento, Comando, Actor, Agregado, Sistema Externo, Política, Vista) y marcos redimensionables para *Bounded Contexts*.
  * Botones **Plantilla Taller**, **Solución Referencia (5 Contextos)**, **Guardar/Cargar JSON** (para versionar el avance en su propio Fork/Clone) y **Exportar PNG**.
* **Qué ejecutar tras `git pull`:**
  ```powershell
  # Abrir el tablero interactivo directamente en su navegador predeterminado:
  Start-Process "C:\utec-mrree\repos\mrree-arquitectura-software\docs\ddd\tablero-event-storming-legalizacion.html"
  ```

---

### CHG-03 — Cabeceras CORS duplicadas en el API Gateway (`m2`, `m3` y `m4`)
* **Fecha:** 2026-12-01 · **Commit:** `087f3af`
* **Archivos modificados:**
  * `m2-integracion/gateway/src/main/java/pe/utec/consular/gateway/config/GatewayCorsConfig.java`
  * `m3-datos/gateway/src/main/java/pe/utec/consular/gateway/config/GatewayCorsConfig.java`
  * `m4-observabilidad/gateway/src/main/java/pe/utec/consular/gateway/config/GatewayCorsConfig.java`
* **Síntoma:**
  * Al usar el Portal Ciudadano (`http://localhost:4200/tramites/nuevo`) y hacer clic en **"Validar Identidad e Iniciar Trámite"**, aparecía el mensaje:
    > *Servicio no disponible — No se pudo establecer conexión con el servidor de API. Verifique que el contenedor del módulo esté en ejecución.*
  * Aunque todos los contenedores estaban `healthy` y el trámite sí se registraba en `m2-bff`, el navegador bloqueaba la respuesta por error CORS.
* **Causa raíz:**
  * Tanto el API Gateway (`Access-Control-Allow-Origin: http://localhost:4200`) como los microservicios internos (`access-control-allow-origin: *`) incluían la cabecera `Access-Control-Allow-Origin`. Los navegadores rechazan cualquier respuesta con esa cabecera duplicada.
* **Solución:**
  * En `GatewayCorsConfig.java` se configuró `CorsFilter` como única autoridad CORS hacia `http://localhost:4200` (`Ordered.HIGHEST_PRECEDENCE + 2`) y se agregó un filtro posterior (`Ordered.HIGHEST_PRECEDENCE + 3`) que omite cabeceras `Access-Control-*` y `X-Correlation-Id` duplicadas provenientes de los microservicios internos.
* **Qué ejecutar tras `git pull`:**
  ```powershell
  # Si ya tenía levantado el Módulo 2, reconstruya solo el contenedor gateway (~15 seg):
  cd C:\utec-mrree\repos\mrree-arquitectura-software\m2-integracion
  docker compose up -d --build gateway
  ```
  Luego vuelva a probar en `http://localhost:4200/tramites/nuevo` y refresque el proyecto `gateway` en Eclipse con **`F5`**.

---

### CHG-02 — Acceso a PostgreSQL `localhost:5432` en Modo Híbrido (`m1-estilos`)
* **Fecha:** 2026-11-26 · **Commit:** `9a8b9f0`
* **Archivo modificado:** `m1-estilos/docker-compose.yml`
* **Síntoma:** Al ejecutar `MonolitoApplication` desde Eclipse con perfil `local`, Flyway fallaba con `Connection to localhost:5432 refused`.
* **Causa raíz:** La red `m1_datos` tenía `internal: true`, lo cual impedía que Docker Desktop publicara el puerto `5432` en `localhost`.
* **Solución:** Se retiró `internal: true` de `m1_datos`.
* **Qué ejecutar tras `git pull`:**
  ```powershell
  cd C:\utec-mrree\repos\mrree-arquitectura-software\m1-estilos
  docker compose --profile monolito down
  .\scripts\levantar.ps1 monolito
  ```

---

### CHG-01 — Paquetes `port/out` y `adapter/out` ignorados por `.gitignore`
* **Fecha:** 2026-11-26 · **Commit:** `5fc34fc`
* **Archivo modificado:** `.gitignore` (`out/` $\rightarrow$ `/out/`) + incorporación de 252 archivos Java en `m1`–`m4`.
* **Síntoma:** Al clonar desde GitHub, faltaban las carpetas `port/out/` y `adapter/out/` y fallaba la compilación Maven/Eclipse.
* **Causa raíz:** La regla `out/` sin barra inicial ignoraba cualquier subcarpeta llamada `out` a cualquier profundidad.
* **Solución:** Se restringió la regla a `/out/` (solo raíz) y se incorporaron todos los archivos de puertos y adaptadores de salida.
* **Qué ejecutar tras `git pull`:** Seleccionar los proyectos en Eclipse y ejecutar **`Alt + F5`** (*Maven $\rightarrow$ Update Project...*).

---

## Notas Operativas Frecuentes en Laboratorio

1. **Error `Bind for 0.0.0.0:1025 failed: port is already allocated` al levantar `m2-integracion`:**
   * Ocurre cuando quedaron contenedores del Módulo 1 (`m1-mailpit`, `m1-postgres`, `m1-frontend`, etc.) encendidos ocupando los mismos puertos.
   * **Solución:** detener completamente M1 antes de levantar M2:
     ```powershell
     cd C:\utec-mrree\repos\mrree-arquitectura-software\m1-estilos
     .\scripts\limpiar.ps1 -Forzar
     cd C:\utec-mrree\repos\mrree-arquitectura-software\m2-integracion
     .\scripts\levantar.ps1
     ```
2. **Error `405 Method Not Allowed` al abrir `http://localhost:8080/bff/tramites` en el navegador:**
   * Es normal: la barra del navegador envía `GET`, pero `/bff/tramites` solo acepta `POST`. Para interactuar desde el navegador utilice `http://localhost:4200`, `http://localhost:8080/bff/inicio?dni=40000001` o `http://localhost:8080/swagger-ui.html`.
3. **Línea `Network m1_datos Removing` visible al terminar `limpiar.ps1`:**
   * Es solo un efecto visual ANSI de Docker Compose en PowerShell cuando el comando ya imprimió `[OK]` y devolvió el prompt. Presione **`Enter`** o escriba `cls`.

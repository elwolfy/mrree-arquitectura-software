# Solución del Laboratorio S3 — *Event Storming* de la Legalización Consular

**Curso:** Arquitectura de Software y Diseño de Soluciones (UTEC Posgrado – MRREE)  
**Módulo 2 · Sesión 3 · Sección 2.4 (DDD · Diapositiva 32)**  
**Artefactos complementarios en esta carpeta (`docs/ddd/`):**
- Tablero interactivo: [`tablero-event-storming-legalizacion.html`](./tablero-event-storming-legalizacion.html)
- Archivo JSON cargable en el tablero (`📂 Cargar JSON`): [`event-storming-legalizacion-solucion.json`](./event-storming-legalizacion-solucion.json)
- Lenguaje ubicuo y mapa de contextos: [`lenguaje-ubicuo.md`](./lenguaje-ubicuo.md) · [`context-map.md`](./context-map.md)

---

## Paso 1 — Eventos de Dominio (*Notas Naranjas*, verbos en pasado)

Los **Eventos de Dominio** representan hechos de negocio relevantes que ya ocurrieron en el proceso de legalización consular (y su atención presencial previa). Se redactan siempre en **tiempo pasado**:

| # | Evento de Dominio (Naranja) | Hecho de negocio que representa | Canal / Naturaleza |
| :-: | :--- | :--- | :--- |
| 1 | **`CitaReservada`** | Un ciudadano reservó un cupo de atención presencial en una oficina consular (`MAD`, `BUE`, `SCL`, etc.). | Asíncrono (`cita.reservada` en RabbitMQ) |
| 2 | **`IdentidadValidada`** | El DNI de 8 dígitos del ciudadano fue contrastado ante RENIEC vía PIDE y resultó vigente (alternativas de rechazo: `IdentidadNoVigente` `422` o `DniNoEncontrado` `404`). | Síncrono (`REST` vía ACL) |
| 3 | **`TarifaCalculada`** | Se determinó el arancel consular aplicable según tipo de trámite (`LEGALIZACION`, `APOSTILLA`, `REGISTRO_CONSULAR`) y país destino (con recargo exterior fuera de Sudamérica). | Síncrono (`REST` · Patrón *Strategy*) |
| 4 | **`TramiteRegistrado`** | La solicitud consular inmutable quedó registrada con código único (`TRM-2026-...`) en estado inicial `PENDIENTE_PAGO`. | Asíncrono (`tramite.registrado` en RabbitMQ) |
| 5 | **`AvisoEnviado`** | Se entregó un correo electrónico (SMTP / Mailpit) confirmando la reserva de cita, el registro del trámite o una observación. | Reacción asíncrona (idempotente + DLQ) |
| 6 | **`PagoConfirmado`** | Se confirmó el cobro de la `OrdenDePago` del trámite sin doble cargo (clave de idempotencia; evolucionado con Saga en M3). | Asíncrono (`pago.confirmado`) |
| 7 | **`TramiteObservado`** | Un funcionario consular detectó un problema documental (p. ej. *"Copia ilegible"*) y cambió el estado a `OBSERVADO` para subsanación (Ejercicio Complementario A2). | Asíncrono (`tramite.observado` en RabbitMQ) |
| 8 | **`DocumentoEmitido`** | Se completó la cadena de legalización o el sello único del Convenio de La Haya y el documento consular quedó emitido (`EMITIDO`). | Cierre del ciclo de vida del trámite |

---

## Paso 2 — Línea de Tiempo (Síncrono Inmediato vs. Asíncrono por Eventos)

Ordenando los eventos de izquierda a derecha distinguimos con claridad **qué debe ocurrir de inmediato (síncrono)** para dar respuesta al ciudadano y **qué debe desacoplarse en el tiempo (asíncrono vía RabbitMQ)** para no bloquear la operación:

```mermaid
flowchart LR
    subgraph FasePrev["0. Atención Previa (Opcional)"]
        E0["🟧 CitaReservada\n(CP · Bloqueo Cupo)"]
    end

    subgraph FaseSync["1. Flujo Síncrono Inmediato (POST /bff/tramites · TramiteFacade)"]
        direction LR
        E1["🟧 IdentidadValidada\n(ACL RENIEC/PIDE)"] --> E2["🟧 TarifaCalculada\n(Strategy Arancel)"] --> E3["🟧 TramiteRegistrado\n(Estado: PENDIENTE_PAGO)"]
    end

    subgraph FaseAsync["2. Flujo Asíncrono y Ciclo Posterior (RabbitMQ: consular.eventos)"]
        direction LR
        E4["🟧 AvisoEnviado\n(Correo registro · Idempotente)"]
        E5["🟧 PagoConfirmado\n(OrdenDePago · M3 Saga)"]
        E6["🟧 TramiteObservado\n(Si funcionario observa · A2)"]
        E7["🟧 DocumentoEmitido\n(Cierre · Estado: EMITIDO)"]
        E5 --> E7
        E6 -.->|"Política reactiva"| E4
    end

    E0 -.->|"cita.reservada"| E4
    E3 -.->|"tramite.registrado"| E4
    E3 --> E5
    E3 -.->|"Si falta requisito"| E6
```

**Decisión arquitectónica clave observada en la línea de tiempo:**
- **Síncrono (`IdentidadValidada` → `TarifaCalculada` → `TramiteRegistrado`):** el ciudadano necesita saber en el acto si su DNI es válido en RENIEC (`422` si falleció, `404` si no existe), cuánto cuesta el trámite y cuál es su código `TRM-2026-...`.
- **Asíncrono (`TramiteRegistrado` / `CitaReservada` / `TramiteObservado` → `AvisoEnviado`):** si `notificaciones-service` o el servidor SMTP está caído, los trámites **no deben fallar**; los eventos permanecen seguros en las colas de RabbitMQ y se procesan apenas el consumidor vuelve a estar activo (como comprobamos en el Ejercicio Clave 3).

---

## Paso 3 — Comandos, Actores, Agregados, Sistemas Externos, Políticas y Vistas

| Color | Elemento | Elementos identificados en el Caso Consular | Implementación real en `m2-integracion/` |
| :---: | :--- | :--- | :--- |
| 🟦 **Azul** | **Comandos** *(acción intencional)* | `ReservarCita` · `ValidarIdentidad` · `CalcularTarifa` · `RegistrarTramite` · `ObservarTramite` · `IniciarTramite (TramiteFacade)` | Controladores REST (`POST /api/citas`, `POST /api/identidad/validaciones`, `GET /api/tarifas`, `POST /api/tramites`, `PUT /api/tramites/{id}/observacion`, `POST /bff/tramites`) |
| 🟨 **Amarillo** | **Actores / Roles** | `Ciudadano en el Exterior` · `Funcionario Consular` | Usuarios del Portal Ciudadano (`frontend` `:4200`) y endpoints de gestión consular |
| 🟨 **Amarillo Claro** | **Agregados** *(invariantes de negocio)* | `Cupo` y `Cita` · `Ciudadano` (modelo limpio) · `Tarifa` y `OrdenDePago` · `Solicitud` y `Tramite` (`Legalizacion`, `Apostilla`, `RegistroConsular`) · `Aviso` (+ registro `mensaje_procesado`) | `citas-service/.../domain/` · `identidad-service/.../domain/Ciudadano.java` · `pagos-service/.../domain/` · `tramites-service/.../domain/TramiteFactory.java` & `Solicitud.java` · `notificaciones-service/.../domain/Aviso.java` |
| 🩷 **Rosa** | **Sistemas Externos** *(fuera de nuestro control)* | `RENIEC · PIDE` (campos legados `coResultado`, `prenombres`, `inFallecido`) · `Servidor SMTP (Mailpit)` · `Pasarela de Pagos` | `m2-pide` (WireMock `:8089`, protegido por `ReniecPideAdapter`) · `m2-mailpit` (`:1025` / `:8025`) |
| 🟪 **Lila** | **Políticas Reactivas** *(Cuando X, entonces Y)* | 1. *"Cuando ocurre `cita.reservada`, enviar correo de confirmación de cita."*<br>2. *"Cuando ocurre `tramite.registrado`, enviar correo con código y monto."*<br>3. *"Cuando ocurre `tramite.observado`, notificar al ciudadano el motivo para subsanación (A2)."*<br>4. *"Si `notificaciones-service` no responde al armar `Mi Espacio`, aplicar degradación elegante sin caer el BFF."* | `notificaciones-service/.../adapter/in/messaging/` (`CitaReservadaConsumer`, `TramiteRegistradoConsumer`, `TramiteObservadoConsumer`) · `bff-web/.../application/InicioCiudadanoService.java` |
| 🟩 **Verde** | **Vistas / *Read Models*** | `Disponibilidad del Día` (cupos libres por oficina/fecha) · `Vista Inicio Ciudadano (BFF — Mi Espacio)` (agrega en paralelo Citas + Trámites por gRPC + Avisos) | `GET /api/oficinas/{id}/cupos` · `GET /bff/inicio?dni=...` en `bff-web` |

---

## Paso 4 — Agrupación y Trazado de Fronteras (*Bounded Contexts*)

La regla de oro de DDD para trazar fronteras es el **cambio de significado en el Lenguaje Ubicuo**: cuando el mismo trámite o ciudadano requiere atributos, reglas y ciclo de vida distintos, estamos cruzando hacia otro *Bounded Context*.

1. **BC 1 · Identidad (`identidad-service` · `:8086`)**
   - **Responsabilidad:** validar identidad peruana y proteger al resto de la plataforma de los códigos legados de RENIEC/PIDE.
   - **Lenguaje propio:** `Ciudadano` (vigente, fallecido, no encontrado). Ignora citas, aranceles y correos.
2. **BC 2 · Pagos y Tarifas (`pagos-service` · `:8083`)**
   - **Responsabilidad:** calcular aranceles consulares (`TarifaStrategy`) y gestionar el cobro sin duplicados (`OrdenDePago`).
   - **Lenguaje propio:** `Tarifa`, `OrdenDePago`, `monto`, `moneda`, `claveIdempotencia`. Ignora folios, idioma documental o cadena de firmas.
3. **BC 3 · Trámites Consulares (`tramites-service` · REST `:8082` / gRPC `:9082`)**
   - **Responsabilidad:** validar y custodiar el ciclo de vida del trámite (`Solicitud`, `Tramite`, `Legalizacion`, `Apostilla`, `RegistroConsular`, `Observación`).
   - **Lenguaje propio:** `folios`, `idioma`, `país destino`, `Convenio de La Haya`, `estado`. Ignora pasarelas de pago y plantillas SMTP.
4. **BC 4 · Notificaciones (`notificaciones-service` · `:8084`)**
   - **Responsabilidad:** escuchar eventos publicados en RabbitMQ y despachar avisos al ciudadano garantizando **idempotencia** (`mensaje_procesado`) y manejo de fallos (**DLQ**).
   - **Lenguaje propio:** `Aviso`, `canal`, `destinatario`, `asunto`. No conoce reglas tarifarias ni cupos.
5. **BC 5 · Citas Consulares (`citas-service` · `:8081`)**
   - **Responsabilidad:** administrar oficinas en el exterior, disponibilidad de cupos y reservas con consistencia fuerte (`CP`, `SELECT ... FOR UPDATE`).
   - **Lenguaje propio:** `OficinaConsular`, `Cupo`, `Cita`.
6. **Capa de Borde / Experiencia (no es un *Bounded Context* de dominio):**
   - **`gateway` (`:8080`):** entrada única norte–sur, `X-Correlation-Id`, *Rate Limiting* (`/api/identidad/**`) y autoridad CORS única.
   - **`bff-web` (`:8085`):** `TramiteFacade` (`POST /bff/tramites`) y agregación paralela (`GET /bff/inicio?dni=`, consumiendo `tramites-service` por **gRPC**).

---

## Paso 5 — Contraste con `m2-integracion/` y `docs/ddd/context-map.md`

| Bounded Context (Event Storming) | Microservicio en `m2-integracion/` | Patrón del Context Map | Mecanismo Técnico |
| :--- | :--- | :--- | :--- |
| **RENIEC · PIDE** *(Externo)* $\rightarrow$ **Identidad** | `m2-pide` (`:8089`) $\rightarrow$ `identidad-service` (`:8086`) | **Capa Anticorrupción (ACL)** | `ReniecPideAdapter` + `ReniecPideTranslator` |
| **Identidad** $\rightarrow$ **Trámites** *(vía BFF)* | `identidad-service` $\rightarrow$ `bff-web` / `tramites-service` | **Open Host Service / Published Language** | `POST /api/identidad/validaciones` (`CiudadanoDto`) |
| **Trámites** $\leftrightarrow$ **Pagos** | `tramites-service` (`:8082`) $\leftrightarrow$ `pagos-service` (`:8083`) | **Cliente – Proveedor (*Customer–Supplier*)** | `GET /api/tarifas` (M2) y eventos de pago (M3) |
| **Citas** $\rightarrow$ **Trámites** | `citas-service` (`:8081`) $\rightarrow$ `tramites-service` (`:8082`) | **Upstream $\rightarrow$ Downstream** | Atención presencial previa al trámite |
| **Citas** y **Trámites** $\rightarrow$ **Notificaciones** | `citas-service` / `tramites-service` $\rightarrow$ `notificaciones-service` (`:8084`) | **Conformista (*Conformist*) sobre Lenguaje Publicado** | RabbitMQ exchange `consular.eventos` (`cita.reservada`, `tramite.registrado`, `tramite.observado` en `docs/contratos/asyncapi.yaml`) |

**Verificación clave de autonomía (Sin *Shared Kernel*):**
Al inspeccionar los `pom.xml` de los 5 microservicios en `m2-integracion/`, **ninguno importa una librería `.jar` común de dominio**; comparten únicamente contratos HTTP/OpenAPI, Protobuf (`tramites.proto`) y eventos JSON (`asyncapi.yaml`). Esto permite que cada *Bounded Context* evolucione, compile y se despliegue de forma 100 % independiente.

---

### Cómo abrir esta solución visualmente en el Tablero Interactivo
1. Abra [`docs/ddd/tablero-event-storming-legalizacion.html`](./tablero-event-storming-legalizacion.html) en su navegador.
2. Haga clic en **`📂 Cargar JSON`** y seleccione [`event-storming-legalizacion-solucion.json`](./event-storming-legalizacion-solucion.json) *(o pulse directamente el botón **`✨ Solución Referencia (5 Contextos)`**)*.

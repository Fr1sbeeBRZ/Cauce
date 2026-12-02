# Gestor de Expedientes Multinivel

> Cauce

Sistema web de gestión documental para crear, tramitar y auditar **expedientes** que circulan entre las **unidades organizativas** de una estructura jerárquica con niveles configurables. Cada expediente es un formulario dinámico generado a partir de una **plantilla**, y su movimiento entre unidades está restringido por reglas jerárquicas.

> **Estado actual:** el proyecto está en la fase 0 (esqueleto). Solo existe el backend Spring Boot (proyecto Maven en la raíz del repositorio) con las dependencias base. Aún no hay módulos de dominio, migraciones, frontend, Docker ni Keycloak configurado. El resto de este documento describe el diseño objetivo; lo que todavía no existe se marca como *(planificado)*.

---

## Índice

1. [Objetivo](#1-objetivo)
2. [Stack tecnológico](#2-stack-tecnológico)
3. [Conceptos del dominio](#3-conceptos-del-dominio)
4. [Reglas de negocio](#4-reglas-de-negocio)
5. [Roles y permisos](#5-roles-y-permisos)
6. [Funcionalidades](#6-funcionalidades)
7. [Arquitectura](#7-arquitectura)
8. [Estructura del repositorio](#8-estructura-del-repositorio)
9. [Seguridad y Keycloak](#9-seguridad-y-keycloak)
10. [Base de datos](#10-base-de-datos)
11. [Internacionalización](#11-internacionalización)
12. [Testing](#12-testing)
13. [Puesta en marcha](#13-puesta-en-marcha)
14. [Hoja de ruta](#14-hoja-de-ruta)
15. [Decisiones pendientes](#15-decisiones-pendientes)

---

## 1. Objetivo

- Modelar una organización como un **árbol de unidades** con un número ilimitado de niveles, configurables desde la aplicación.
- Permitir crear **plantillas de formulario** dinámicas y, a partir de ellas, **expedientes**.
- Controlar **qué unidad puede enviar un expediente a qué otra**, según su posición en la jerarquía.
- Gestionar el **ciclo de vida** del expediente mediante estados configurables.
- Delegar la gestión de **usuarios** en Keycloak, y gestionar dentro de la aplicación **qué puede hacer cada rol**.
- Ofrecer **auditoría completa**, **búsqueda avanzada** e **internacionalización**.

## 2. Stack tecnológico

| Capa | Tecnología |
|---|---|
| Lenguaje backend | **Java 25** |
| Framework backend | **Spring Boot 4.2.0** |
| Modularidad | **Spring Modulith 2.2.0-M1** (starters core, JPA, test, actuator, observability y runtime) |
| Build backend | **Maven** (con Maven Wrapper) |
| Persistencia | **Spring Data JPA** + driver PostgreSQL |
| Mapeo DTO ↔ entidad | **MapStruct 1.6.3** (mappers como beans de Spring; falla la compilación si queda una propiedad sin mapear) |
| Validación | Jakarta Bean Validation (`spring-boot-starter-validation`) |
| Observabilidad | Spring Boot Actuator |
| Seguridad | **Spring Security** como OAuth2 Resource Server (JWT emitidos por Keycloak) |
| Identidad | **Keycloak** *(planificado: aún no hay configuración)* |
| Base de datos | **PostgreSQL** |
| Migraciones | **Flyway** (dependencias añadidas; aún sin scripts) |
| API | REST (JSON); documentación con **OpenAPI** (springdoc-openapi) *(planificado)* |
| Frontend | **SvelteKit + TypeScript** (sobre Vite) *(planificado)* |
| Tests backend | **JUnit 5**, Spring Boot Test, **Testcontainers** (PostgreSQL), Spring Modulith tests |
| Tests frontend | **Playwright** (E2E); Vitest para lógica unitaria *(planificado)* |
| Contenedores | **Docker** + Docker Compose *(planificado)* |

> Las versiones exactas se fijan en `pom.xml` (y en `package.json` cuando exista el frontend).

## 3. Conceptos del dominio

| Concepto | Descripción |
|---|---|
| **Nivel** | Categoría jerárquica configurable (p. ej. *Dirección General*, *Subdirección*, *Servicio*, *Sección*). Tiene un orden (profundidad). No hay límite de niveles. |
| **Unidad** | Nodo del árbol organizativo. Pertenece a un nivel y tiene, como mucho, una unidad padre. Puede tener infinitas subunidades. |
| **Plantilla** | Definición de un formulario dinámico (campos, tipos, validaciones, orden, secciones). Está **versionada**: modificar una plantilla publicada genera una nueva versión. |
| **Campo** | Elemento de una plantilla: texto, área de texto, número, fecha, selector, selección múltiple, checkbox, radio, email, adjunto *(por confirmar)*. |
| **Expediente** | Instancia de una versión concreta de una plantilla, con los datos rellenados. Tiene una unidad actual, un estado y un historial. |
| **Estado** | Situación del expediente (p. ej. *Inicial*, *En trámite*, *Puesto a disposición*, *Cerrado*). El catálogo de estados es **configurable**; los nombres anteriores son solo ejemplos. |
| **Movimiento** | Envío de un expediente de una unidad origen a una unidad destino. Queda registrado con usuario, fecha y observaciones. |
| **Firmante** | Persona o rol que debe firmar o validar un expediente, según la configuración que haga el *configurador de firmantes*. |
| **Registro de auditoría** | Traza inmutable de toda acción relevante: quién, qué, cuándo, sobre qué entidad, valores anteriores y nuevos. |

## 4. Reglas de negocio

### 4.1 Estructura organizativa

- Las unidades forman un **árbol** (una sola raíz o un bosque, *por confirmar*).
- Los niveles se definen desde la administración; cada unidad pertenece a un nivel.
- La profundidad del árbol es ilimitada.
- Representación sugerida en BD: lista de adyacencia (`parent_id`) + **tabla de clausura** o columna `ltree`, para consultar ancestros y descendientes de forma eficiente.

### 4.2 Movimiento de expedientes

Una unidad **U** que tiene un expediente puede enviarlo a:

1. **Unidades de su mismo nivel.**
2. **Unidades inferiores** (de niveles de mayor profundidad).
3. **Una única unidad superior**: la que le envió ese expediente. Es una **respuesta**. U no puede enviarlo a ninguna otra unidad superior.

Cualquier otro destino se rechaza.

**Ejemplo**

```
Dirección A (nivel 1)
├── Servicio A1 (nivel 2)
│   └── Sección A1.1 (nivel 3)
└── Servicio A2 (nivel 2)
```

- *Dirección A* envía a *Sección A1.1* → permitido (inferior).
- *Sección A1.1* responde a *Dirección A* → permitido (es quien se lo envió).
- *Sección A1.1* envía a *Servicio A1* → **denegado** (superior que no se lo envió).
- *Servicio A1* envía a *Servicio A2* → permitido (mismo nivel).

**Requisitos de implementación**

- Las reglas viven en un **servicio de dominio único** (p. ej. `PoliticaMovimiento`), sin lógica duplicada en controladores ni en el frontend.
- El backend expone un endpoint que devuelve los **destinos permitidos** para un expediente, y el frontend solo muestra esos.
- Cada movimiento guarda la unidad origen, la de destino, el tipo (`ENVIO` / `RESPUESTA`), el usuario, la fecha y las observaciones.
- Para saber a qué superior se puede responder, se consulta el último movimiento en el que el expediente llegó a la unidad actual desde una unidad superior.

> ⚠️ Ver [Decisiones pendientes](#15-decisiones-pendientes): alcance exacto de "mismo nivel" e "inferior".

### 4.3 Estados

- El catálogo de estados es configurable (nombre i18n, código, color, si es inicial o final).
- Se definen las **transiciones permitidas** entre estados *(sugerido: por plantilla)*.
- Un estado final (p. ej. *Cerrado*) impide nuevos movimientos y ediciones.

### 4.4 Plantillas y formularios dinámicos

- Solo el rol **Gestor de plantillas** accede al módulo de plantillas.
- Un **constructor visual** permite añadir, ordenar, configurar y eliminar campos.
- Cada campo define: etiqueta (i18n), clave técnica, tipo, si es obligatorio, valor por defecto, opciones (para selectores) y validaciones (longitud, rango, patrón).
- Las plantillas tienen los estados `BORRADOR`, `PUBLICADA` y `ARCHIVADA`. Solo las publicadas se pueden usar para crear expedientes.
- El esquema de la plantilla se guarda en JSON (`jsonb`), y los datos del expediente también en `jsonb`, vinculados a la versión de la plantilla.
- **La validación se hace en el backend** contra el esquema de la versión. El frontend valida solo para mejorar la experiencia de uso.
- El módulo debe ser **extensible**: añadir un tipo de campo nuevo implica registrar un tipo y su validador, sin tocar el núcleo.

## 5. Roles y permisos

Los roles se asignan en **Keycloak**. Lo que puede hacer cada rol (sus permisos) se gestiona **dentro de la aplicación**.

| Rol | Descripción |
|---|---|
| `ADMINISTRADOR` | Configura niveles, unidades, estados, permisos por rol y parámetros generales. Consulta la auditoría. |
| `GESTOR_PLANTILLAS` | Crea, versiona, publica y archiva plantillas de formulario. |
| `TRAMITADOR` | Crea expedientes, los rellena y los mueve según las reglas de movimiento. |
| `CONFIGURADOR_FIRMANTES` | Define quién firma qué (por plantilla, estado o unidad). |

**Roles adicionales sugeridos**

| Rol | Motivo |
|---|---|
| `CONSULTA` | Solo lectura de los expedientes de su unidad. Útil para perfiles que supervisan sin tramitar. |
| `AUDITOR` | Acceso a la auditoría sin tener poderes de administración. Así se separan funciones. |
| `RESPONSABLE_UNIDAD` | Ve los expedientes de su unidad y de sus subunidades, reasigna tramitadores y firma. |

**Modelo de permisos**

- Los **permisos** son atómicos y están en un catálogo (p. ej. `EXPEDIENTE_CREAR`, `EXPEDIENTE_MOVER`, `PLANTILLA_PUBLICAR`, `AUDITORIA_VER`).
- Una tabla `rol_permiso` asocia cada rol de Keycloak con sus permisos, y el administrador puede editarla.
- En el backend, `@PreAuthorize` se basa en **permisos**, no en nombres de rol.
- Toda operación sobre un expediente comprueba además el **ámbito de unidad** del usuario.

## 6. Funcionalidades

- **Administración**: CRUD de niveles y unidades (con vista de árbol), catálogo de estados y transiciones, matriz rol–permiso.
- **Plantillas**: constructor visual, previsualización, versionado y publicación.
- **Expedientes**: creación desde una plantilla, edición, cambio de estado, envío o respuesta a otras unidades, historial e hilo de movimientos.
- **Bandejas**: expedientes recibidos, enviados y pendientes de mi unidad.
- **Firmas**: configuración de firmantes y registro de firmas o validaciones *(alcance por definir)*.
- **Búsqueda**: panel con filtros combinables (plantilla, estado, unidad, fechas, creador y campos del formulario), paginación, ordenación y exportación *(sugerida: CSV)*.
- **Auditoría**: consulta filtrable de los registros de cambios.
- **i18n**: interfaz y contenidos configurables en varios idiomas.

## 7. Arquitectura

> Diseño objetivo. Por ahora solo existe la clase `CauceApplication`; ningún módulo está implementado.

### 7.1 Visión general

```
[Navegador] ──OIDC (PKCE)──► [Keycloak]
     │
     │  HTTPS + Bearer JWT
     ▼
[Frontend SvelteKit] ──REST/JSON──► [Backend Spring Boot] ──► [PostgreSQL]
                                         │
                                         └── valida JWT contra Keycloak (JWKS)
```

### 7.2 Backend: monolito modular con Spring Modulith

Cada módulo es un paquete de primer nivel bajo el paquete raíz (`fr1sbee.dev.cauce`). Solo expone su API pública (paquete raíz del módulo), y lo interno queda en subpaquetes `internal`. Los módulos se comunican mediante **llamadas a su API pública** o mediante **eventos de aplicación** (`ApplicationEventPublisher` + `@ApplicationModuleListener`). Hay un test de Modulith que verifica que no hay dependencias prohibidas.

| Módulo | Responsabilidad |
|---|---|
| `organizacion` | Niveles, unidades, jerarquía y consultas de ancestros y descendientes. |
| `plantillas` | Definición, versionado, publicación y validación de esquemas de formulario. |
| `expedientes` | Ciclo de vida, datos y estados del expediente. |
| `tramitacion` | Movimientos, política de movimiento y bandejas. |
| `firmas` | Configuración de firmantes y registro de firmas. |
| `seguridad` | Integración con Keycloak, resolución de usuario, unidad y permisos, matriz rol–permiso. |
| `auditoria` | Escucha los eventos de dominio de todos los módulos y persiste los registros de auditoría. |
| `busqueda` | Consultas filtradas y paginadas (puede leer de vistas o proyecciones). |
| `compartido` | Utilidades transversales: errores, paginación, i18n, tipos base. No contiene lógica de negocio. |

Organización interna sugerida para cada módulo:

```
expedientes/
├── ExpedienteApi.java          # fachada pública del módulo
├── eventos/                    # eventos publicados (públicos)
├── web/                        # controladores REST + DTOs
└── internal/
    ├── dominio/                # entidades, value objects, reglas
    ├── aplicacion/             # casos de uso / servicios
    └── persistencia/           # repositorios JPA
```

**Convenciones del backend**

- DTOs como `record` de Java; nunca se exponen entidades JPA en la API.
- Errores con **Problem Details (RFC 9457)** y un `@RestControllerAdvice` global.
- Las APIs llevarán el prefijo `/api/v1`.
- Paginación estándar (`page`, `size`, `sort`).
- Validación con Jakarta Bean Validation en la entrada y validación de dominio en los servicios.
- Uso de `Clock` inyectado para las fechas (facilita los tests).

### 7.3 Frontend: SvelteKit + TypeScript *(planificado)*

- Organización por **funcionalidad** (`lib/features/expedientes`, `lib/features/plantillas`, …).
- Cliente de la API **tipado**, generado a partir del OpenAPI del backend *(sugerido: `openapi-typescript`)*.
- Autenticación OIDC Authorization Code + PKCE contra Keycloak.
- Un **renderizador de formularios dinámicos** que interpreta el esquema JSON de la plantilla, y un **constructor** para el gestor de plantillas, que comparten el mismo registro de tipos de campo.
- Rutas protegidas según los permisos del usuario. El frontend oculta lo que no está permitido, pero quien decide es siempre el backend.
- i18n *(sugerido: Paraglide JS o `svelte-i18n`)*.

## 8. Estructura del repositorio

Estructura **actual** (proyecto Maven único en la raíz):

```
/
├── pom.xml
├── mvnw / mvnw.cmd / .mvn/
├── src/
│   ├── main/
│   │   ├── java/fr1sbee/dev/cauce/
│   │   │   └── CauceApplication.java
│   │   └── resources/
│   │       └── application.yaml
│   └── test/java/fr1sbee/dev/cauce/
│       ├── CauceApplicationTests.java
│       ├── TestCauceApplication.java        # arranque local con Testcontainers
│       └── TestcontainersConfiguration.java # contenedor PostgreSQL
└── README.md
```

Estructura **objetivo** *(planificada)*. Los módulos de Modulith serán subpaquetes de `fr1sbee.dev.cauce`:

```
/
├── pom.xml
├── src/
│   ├── main/
│   │   ├── java/fr1sbee/dev/cauce/
│   │   │   ├── CauceApplication.java
│   │   │   ├── organizacion/
│   │   │   ├── plantillas/
│   │   │   ├── expedientes/
│   │   │   ├── tramitacion/
│   │   │   ├── firmas/
│   │   │   ├── seguridad/
│   │   │   ├── auditoria/
│   │   │   ├── busqueda/
│   │   │   └── compartido/
│   │   └── resources/
│   │       ├── application.yaml
│   │       ├── db/migration/          # scripts Flyway V1__..., V2__...
│   │       └── i18n/messages*.properties
│   └── test/java/fr1sbee/dev/cauce/
├── frontend/                          # SvelteKit + TypeScript
├── infra/keycloak/realm-export.json   # realm, clientes, roles y usuarios de prueba
├── docs/adr/                          # registros de decisiones de arquitectura
├── Dockerfile
├── docker-compose.yml
└── .env.example
```

> Si el frontend se incorpora al mismo repositorio, el backend podría moverse a `backend/`.

## 9. Seguridad y Keycloak

> Diseño objetivo. Actualmente solo está la dependencia de OAuth2 Resource Server; no hay configuración de seguridad ni Keycloak.

- **Realm** propio del proyecto, que se importa automáticamente al arrancar el contenedor (`realm-export.json`).
- **Clientes**:
  - `gestor-frontend`: público, con Authorization Code + PKCE.
  - `gestor-backend`: resource server (solo valida tokens).
- **Roles**: roles de realm o de cliente con los nombres de la sección 5.
- **Unidad del usuario**: atributo de usuario en Keycloak (p. ej. `unidad_codigo`), incluido en el JWT mediante un *protocol mapper*. El backend lo resuelve a la unidad interna por código.
- El backend **no guarda contraseñas ni datos de identidad**. Como mucho, guarda una caché o espejo mínimo (id, nombre visible) para la auditoría y la presentación.
- Un `JwtAuthenticationConverter` personalizado mapea los roles de Keycloak a autoridades, y estas a permisos internos.

## 10. Base de datos

> Actualmente solo están las dependencias (JPA, Flyway, PostgreSQL); no hay migraciones ni entidades.

- PostgreSQL. Todo cambio de esquema se hace **solo mediante Flyway** (`V{n}__descripcion.sql`). Nunca se usa `ddl-auto` distinto de `validate`.
- Cada módulo es dueño de sus tablas *(sugerido: prefijo o schema por módulo)*.
- Se usa `jsonb` para los esquemas de plantilla y los datos de los expedientes, con índices GIN cuando la búsqueda lo requiera.
- **Auditoría**:
  - Tabla `auditoria_registro` (append-only): id, fecha, usuario, unidad, módulo, entidad, id_entidad, acción, datos anteriores y nuevos (`jsonb`), ip/correlación.
  - Columnas `creado_por`, `creado_en`, `modificado_por` y `modificado_en` en las entidades (Spring Data Auditing).
  - Historial específico de movimientos en el módulo `tramitacion`.
- Datos semilla de desarrollo (niveles, unidades y estados de ejemplo) en migraciones de un perfil `dev` o en `R__` repetibles *(por decidir)*.

## 11. Internacionalización *(planificado)*

- **Backend**: `MessageSource` con `messages_es.properties` y `messages_en.properties`. El idioma se toma de `Accept-Language`. Los mensajes de error también se traducen.
- **Contenido configurable** (nombres de niveles, estados y etiquetas de campos): se guarda como un mapa de traducciones (`jsonb` `{ "es": "...", "en": "..." }`).
- **Frontend**: catálogo de traducciones por idioma y selector de idioma.
- Idiomas iniciales: español (por defecto) e inglés *(sugerido)*.

## 12. Testing

| Tipo | Herramienta | Alcance |
|---|---|---|
| Unitarios | JUnit 5 | Reglas de dominio, sobre todo `PoliticaMovimiento` y la validación de formularios. |
| Arquitectura | Spring Modulith (`ApplicationModules.verify()`) | Límites entre módulos. |
| Integración | Spring Boot Test + Testcontainers (PostgreSQL) | Repositorios, migraciones Flyway, controladores. Ya existe `CauceApplicationTests` (carga de contexto con PostgreSQL en contenedor). |
| Módulo | `@ApplicationModuleTest` | Cada módulo aislado y los eventos publicados. |
| E2E | Playwright *(planificado)* | Flujos completos: login, crear plantilla, crear expediente, mover, responder, buscar. |

Las reglas de movimiento deben tener una **batería de tests exhaustiva**, con casos de árbol profundo, hermanas, primas y respuestas permitidas y denegadas.

## 13. Puesta en marcha

### Requisitos

- JDK 25.
- Docker en ejecución (los tests y el arranque local usan Testcontainers para levantar PostgreSQL).
- No hace falta instalar Maven: se usa el wrapper (`./mvnw`).

### Arranque local

```bash
# arranca la aplicación con un PostgreSQL efímero (Testcontainers)
./mvnw spring-boot:test-run
```

Este comando ejecuta `TestCauceApplication`, que levanta un contenedor `postgres` y lo conecta automáticamente. Si prefieres usar tu propia base de datos, configura `spring.datasource.*` en `application.yaml` y ejecuta `./mvnw spring-boot:run`.

### Tests

```bash
./mvnw test
```

### Pendiente *(planificado)*

- `docker-compose.yml` con `db`, `keycloak`, `backend` y `frontend`, y su `.env.example`.
- Frontend SvelteKit y realm de Keycloak importable.
- Documentación OpenAPI / Swagger UI.

## 14. Hoja de ruta

| Fase | Contenido |
|---|---|
| **0. Esqueleto** *(en curso)* | Hecho: proyecto Spring Boot 4 / Java 25 con dependencias de Modulith, JPA, Flyway, Security, MapStruct y Testcontainers. Pendiente: módulos de Modulith vacíos, Flyway con niveles y unidades de prueba, OpenAPI, Docker Compose, realm de Keycloak con usuarios de prueba, proyecto SvelteKit con login OIDC. |
| **1. Organización** | Niveles, unidades, árbol, administración. |
| **2. Seguridad interna** | Catálogo de permisos, matriz rol–permiso, ámbito por unidad. |
| **3. Plantillas** | Constructor, renderizador, versionado, publicación. |
| **4. Expedientes** | Creación, edición, estados y transiciones. |
| **5. Tramitación** | Política de movimiento, envío, respuesta, bandejas, historial. |
| **6. Auditoría** | Registro por eventos y pantalla de consulta. |
| **7. Búsqueda** | Panel de filtros, búsqueda en campos dinámicos, exportación. |
| **8. Firmas** | Configuración de firmantes y flujo de firma. |
| **9. Pulido** | i18n completo, accesibilidad, rendimiento, endurecimiento de seguridad. |

## 15. Decisiones pendientes

Estos puntos deben confirmarse antes de implementar los módulos afectados:

1. **"Mismo nivel"**: ¿cualquier unidad del mismo nivel en toda la organización, o solo las hermanas (mismo padre)?
2. **"Inferiores"**: ¿solo los descendientes de la unidad (su subárbol), o cualquier unidad de un nivel inferior aunque esté en otra rama?
3. **Respuesta encadenada**: si A (superior) envía a B, y B lo pasa a su inferior C, ¿C solo puede responder a B? Se asume que **sí**, y que B sigue pudiendo responder a A.
4. **Raíz del árbol**: ¿una única raíz o varias organizaciones independientes?
5. **Firmas**: ¿firma electrónica real (certificado o integración externa) o validación o visto bueno dentro de la aplicación? ¿Son secuenciales o paralelas?
6. **Adjuntos**: ¿los formularios admiten ficheros? ¿Dónde se guardan (BD, disco, S3/MinIO)?
7. **Estados**: ¿catálogo global o por plantilla? ¿Las transiciones las define el administrador?
8. **Usuarios en varias unidades**: ¿un usuario puede pertenecer a más de una unidad?
9. **Visibilidad**: ¿una unidad superior ve los expedientes de sus subunidades aunque no los tenga?
10. **Renderizado del frontend**: SPA estática servida por Nginx (`adapter-static`) o SSR con Node (`adapter-node`).
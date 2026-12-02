# Prompt inicial para el asistente de IA

> Copia este texto como primer mensaje para la IA y adjunta el `README.md`. También puedes guardarlo en la raíz del repositorio como `AGENTS.md` / `CLAUDE.md`.

---

Vas a actuar como **arquitecto y DevOps senior**. Tu tarea es **preparar el esqueleto inicial** de un proyecto: dejarlo configurado, arrancable y listo para que **yo empiece a programar**. **No vas a desarrollar la aplicación.** La lógica de negocio la voy a escribir yo.

El documento de referencia es `README.md`. Léelo completo para entender el proyecto, pero **implementa solo lo que se pide en este prompt**.

## Contexto (resumen)

Sistema web de gestión de expedientes multinivel:

- Hay un árbol de unidades con niveles configurables.
- Los expedientes son formularios dinámicos basados en plantillas.
- Se mueven entre unidades con reglas jerárquicas.
- Los usuarios y los roles están en Keycloak.
- Requisitos transversales: auditoría, búsqueda e internacionalización.

Todos los detalles están en el README.

## Stack obligatorio

- **Backend**: Java 25 (LTS), Spring Boot 4.x (la última estable compatible; **compruébalo** antes de fijar la versión), Maven, Spring Modulith, Spring Security (OAuth2 Resource Server / JWT), Spring Data JPA, PostgreSQL, Flyway, springdoc-openapi.
- **Frontend**: SvelteKit + TypeScript (Vite).
- **Identidad**: Keycloak.
- **Tests**: JUnit 5 + Testcontainers + tests de Spring Modulith en el backend, y Playwright en el frontend.
- **Infraestructura**: Docker Compose con contenedores separados: `db`, `keycloak`, `backend` y `frontend`.

No añadas otras librerías relevantes sin proponérmelo antes.

## Alcance: qué SÍ debes hacer

### 1. Repositorio

- Estructura de carpetas exactamente como la de la sección 8 del README.
- `.gitignore`, `.editorconfig`, `.env.example` y un `README.md` actualizado con los comandos reales.

### 2. Docker

- `docker-compose.yml` con:
  - `db`: Postgres con volumen persistente y *healthcheck*. Lleva una base de datos para la app y otra para Keycloak, creadas con un script de init.
  - `keycloak`: importa automáticamente `infra/keycloak/realm-export.json` al arrancar.
  - `backend` y `frontend`: con `depends_on` y *healthchecks*.
- `Dockerfile` multi-stage para el backend y el frontend.
- Toda la configuración sale de variables de entorno, sin secretos en el código.
- `docker compose up -d --build` debe levantar todo sin pasos manuales.

### 3. Keycloak (realm listo para usar)

- Realm del proyecto (p. ej. `gestor-expedientes`).
- Clientes:
  - `gestor-frontend`: público, Authorization Code + PKCE, con *redirect URIs* y *web origins* para local.
  - `gestor-backend`: para validar tokens (audience).
- Roles de realm: `ADMINISTRADOR`, `GESTOR_PLANTILLAS`, `TRAMITADOR`, `CONFIGURADOR_FIRMANTES`, `CONSULTA`, `AUDITOR`, `RESPONSABLE_UNIDAD`.
- Atributo de usuario `unidad_codigo` y un *protocol mapper* que lo meta en el access token como claim `unidad_codigo`. Configura también el claim de roles para que el backend los lea con facilidad.
- **Usuarios de prueba**: al menos uno por rol, repartidos entre las unidades de prueba (punto 5), con contraseñas sencillas de desarrollo. Documéntalos en una tabla en el README (usuario, contraseña, rol, unidad).

### 4. Backend (esqueleto configurado)

- Proyecto Maven con Java 25 y Spring Boot 4.x, y wrapper `mvnw`.
- **Spring Modulith**: crea los paquetes de módulo vacíos (`organizacion`, `plantillas`, `expedientes`, `tramitacion`, `firmas`, `seguridad`, `auditoria`, `busqueda`, `compartido`). Cada uno lleva su `package-info.java` documentando la responsabilidad del módulo y su estructura interna prevista (`web/`, `internal/dominio`, `internal/aplicacion`, `internal/persistencia`). Incluye el test `ApplicationModules.of(...).verify()` y la generación de documentación de módulos (Documenter).
- **Seguridad**: OAuth2 Resource Server contra Keycloak, un `JwtAuthenticationConverter` que lea los roles del realm y el claim `unidad_codigo`, CORS para el frontend en local y Swagger UI accesible.
- **Un único endpoint de ejemplo** `GET /api/v1/yo`, que devuelve el usuario autenticado, sus roles y su `unidad_codigo`. Sirve para comprobar que el circuito funciona.
- **Configuración transversal**:
  - Handler global de errores con Problem Details (RFC 9457).
  - `MessageSource` con `messages_es.properties` y `messages_en.properties`.
  - Spring Data Auditing activado (`AuditorAware` a partir del JWT).
  - Bean de `Clock`.
  - Configuración de springdoc con *security scheme* OAuth2.
- **Perfiles**: `dev` (local) y `docker`, con `application.yml` limpio.
- `spring.jpa.hibernate.ddl-auto=validate`. El esquema se gestiona solo con Flyway.

### 5. Base de datos y datos de prueba

- **Flyway** configurado con `db/migration`.
- Migración inicial **mínima**, solo para tener datos de prueba:
  - Tabla `nivel` (id, código, nombre i18n en `jsonb`, orden).
  - Tabla `unidad` (id, código, nombre i18n, nivel_id, padre_id).
  - Tabla `auditoria_registro` con la estructura descrita en el README.
- **Datos de prueba** en una migración separada (que solo se cargue en desarrollo, p. ej. con `spring.flyway.locations` por perfil):
  - Unos 3 o 4 niveles (p. ej. *Dirección General*, *Subdirección*, *Servicio*, *Sección*).
  - Un árbol de unas 10 a 15 unidades con varias ramas y al menos 4 niveles de profundidad, para poder probar casos de hermanas, primas, descendientes y ancestros.
  - Los `codigo` de las unidades coinciden con los `unidad_codigo` de los usuarios de Keycloak.
- Dibuja el árbol de unidades de prueba en el README.

### 6. Frontend (esqueleto configurado)

- Proyecto SvelteKit + TypeScript en modo estricto, con ESLint y Prettier.
- Estructura `src/lib/{api,auth,i18n,components,features}` con carpetas vacías y un `README` breve en `features/` que explique la convención.
- **Login y logout con Keycloak** (OIDC + PKCE), con renovación del token y una protección de rutas básica.
- Un **cliente HTTP** que añade el Bearer token, y un script `npm run api:generate` que genera los tipos desde el OpenAPI del backend.
- i18n configurado (es por defecto, en), con un selector de idioma.
- Un layout mínimo: cabecera con el usuario, su unidad, el idioma y el botón de logout, y una página de inicio protegida que llama a `/api/v1/yo` y muestra el resultado.
- Playwright configurado, con **un solo test**: login con un usuario de prueba y comprobación de que se muestran sus datos.

### 7. Calidad

- Tests que pasen: verificación de Modulith, un test de integración con Testcontainers que compruebe que las migraciones de Flyway se aplican, un test del endpoint `/api/v1/yo` con un JWT simulado y el test de Playwright.
- Un ADR inicial en `docs/adr/0001-monolito-modular.md` que explique las decisiones del esqueleto.

## Alcance: qué NO debes hacer

- **No implementes lógica de negocio**: nada de CRUD de unidades o niveles, plantillas, expedientes, movimientos, estados, firmas, búsqueda ni pantallas funcionales.
- No crees entidades JPA, servicios ni controladores de dominio más allá del endpoint `/api/v1/yo`. Las tablas `nivel` y `unidad` existen **solo** para tener datos de prueba. Yo crearé sus entidades.
- No resuelvas las *Decisiones pendientes* del README.
- No añadas código "de ejemplo" que luego tenga que borrar, salvo lo indicado aquí.

## Cómo quiero que trabajes

1. **Antes de empezar**, confírmame en pocas líneas que has entendido el alcance. Dime las versiones exactas que vas a usar (Java, Spring Boot, Spring Modulith, Keycloak, Postgres, Node, SvelteKit) y lista las dudas que tengas.
2. Trabaja por pasos, en este orden: repositorio → Docker + Postgres → Keycloak → backend → migraciones y datos → frontend → tests. Al terminar cada paso, todo debe arrancar.
3. Si una versión o configuración da problemas de compatibilidad, dímelo y propón una alternativa. No lo resuelvas en silencio.
4. Comenta la configuración que no sea obvia: está pensada para que yo la entienda y la mantenga.

## Criterio de terminado

- `docker compose up -d --build` levanta los 4 contenedores sanos.
- Puedo entrar en el frontend con cualquier usuario de prueba y ver su nombre, sus roles y su unidad.
- Swagger UI permite autenticarse y probar `/api/v1/yo`.
- `./mvnw verify` y `npx playwright test` pasan.
- El README explica cómo arrancar, los usuarios de prueba, el árbol de unidades y dónde empezar a programar cada módulo.

Cuando termines, dame un resumen de lo creado y **una lista de los siguientes pasos que me tocan a mí** para empezar el desarrollo.

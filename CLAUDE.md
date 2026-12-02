# Cauce: instrucciones para el asistente

## Tarea actual: fase 0 (esqueleto)

Actúa como arquitecto y DevOps senior. Prepara el esqueleto del proyecto siguiendo
`docs/PROMPT_INICIAL.md` (alcance, qué hacer y qué NO hacer, criterio de terminado).
`README.md` describe el dominio y el diseño objetivo. **No implementes lógica de negocio.**

Orden de trabajo: repositorio → Docker + Postgres → Keycloak → backend → migraciones y datos
→ frontend → tests. Al terminar cada paso todo debe arrancar; compruébalo ejecutándolo.
Si una versión da problemas de compatibilidad, avisa y propón alternativa: no lo resuelvas en silencio.
Comenta la configuración que no sea obvia.

## Decisiones ya tomadas (confirmadas por el usuario)

### Versiones

| Pieza | Versión |
|---|---|
| Java | 25 (imágenes `eclipse-temurin:25-jdk` / `25-jre`) |
| Spring Boot | 4.2.0 |
| Spring Modulith | 2.2.0 (GA) |
| springdoc-openapi | 3.2.1 (`springdoc-openapi-starter-webmvc-ui`; Boot 4.2.x ↔ springdoc 3.2.x) |
| MapStruct | 1.6.3 (la 1.7 sigue en beta; vigilar compatibilidad con Java 25) |
| Keycloak | 26.8.2 (`quay.io/keycloak/keycloak:26.8.2`) |
| PostgreSQL | **18** (`postgres:18`), también en Testcontainers. La 19 es demasiado reciente |
| Node | 26 LTS |
| SvelteKit | 3.1.x + TypeScript estricto |

### Backend

- Proyecto generado con Spring Initializr. Paquete raíz: **`fr1sbee.dev.cauce`** (no `es.gestorexpedientes`
  como dice la sección 8 original del prompt). Clase principal: `CauceApplication`.
- Dependencias: webmvc, validation, oauth2-resource-server, data-jpa, flyway (+ `flyway-database-postgresql`),
  postgresql, actuator, devtools, spring-modulith-starter-core / starter-test, testcontainers, springdoc, MapStruct.
- **Actuator**: solo se expone `health`. Lo usan los healthchecks de Docker.
- **Sin Lombok.** DTOs como `record`.
- **MapStruct**: procesador configurado en un único `maven-compiler-plugin` junto a
  `spring-boot-configuration-processor`. Opciones: `defaultComponentModel=spring`, `unmappedTargetPolicy=ERROR`.
  Los mappers DTO↔entidad irán en `web/` de cada módulo. En el esqueleto no se crea ningún mapper.
- `spring-modulith-docs` (Documenter) ya llega por `spring-modulith-starter-test`.
- Se quitaron los extras de Modulith que añadió Initializr (`starter-jpa`, `actuator`, `runtime`, `observability-*`).
  `starter-jpa` necesita la tabla del registro de eventos y con `ddl-auto=validate` sin migración rompería el arranque.
  Se añadirán cuando haya eventos (fase de auditoría), con su migración Flyway.

### Estructura del repositorio

- **A confirmar con el usuario al empezar:** ahora el proyecto Maven está en la raíz. Como el frontend y Docker
  van en el mismo repositorio, la propuesta es moverlo a `backend/` (como prevé la sección 8 del README).

### Base de datos y datos de prueba

- Todo en el schema `public`, sin prefijos por módulo (decisión aplazada).
- `db/migration` siempre; los datos de prueba en una ubicación aparte (p. ej. `db/dev-data`) que solo se añade
  a `spring.flyway.locations` en los perfiles `dev` y `docker`.
- Árbol de prueba: **una sola raíz** con varias ramas y ≥ 4 niveles. `padre_id` admite nulo, así que no se
  cierra la Decisión pendiente n.º 4.

### Frontend

- **`adapter-static` + Nginx** (SPA), como solución **provisional**. La Decisión pendiente n.º 10 sigue abierta;
  anótalo así en el ADR.
- Librerías aprobadas: `oidc-client-ts` (OIDC + PKCE, renovación del token), Paraglide JS (i18n es/en),
  `openapi-typescript` (`npm run api:generate`) y `openapi-fetch` (cliente con Bearer). Más ESLint, Prettier y Playwright.
- El test de Playwright se lanza contra el stack levantado con `docker compose up`.

### Keycloak (no obvio)

- El navegador ve Keycloak en `http://localhost:8180`, pero el backend dentro de Docker lo ve en `http://keycloak:8080`.
  Hay que fijar el hostname de Keycloak y separar issuer y JWKS en el backend para que el `iss` del token cuadre.

## No hacer

- No resolver las *Decisiones pendientes* del README (sección 15) salvo lo indicado arriba como provisional.
- No añadir librerías relevantes sin proponerlas antes.

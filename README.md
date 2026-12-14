# Compter

Gestión documental, financiera y contable.

## Estructura

- `backend/`: API con Spring Boot 4.2.0, Java 21 y Maven Wrapper.
- El frontend se incorporará después, en `frontend/`.
- `compose.yaml`: PostgreSQL 17 para desarrollo local.

## Alcance de esta entrega

Proyecto base con API web, validación, Spring Data JPA, PostgreSQL, Flyway y
Actuator. Todavía no incluye endpoints de negocio ni autenticación. El endpoint
`GET /actuator/health` comprueba el estado de la aplicación y su conexión a la BD.
Esta configuración es para desarrollo local, no para publicar en Internet.

El MVP usará HNL, criterio de caja y reportes mensuales y anuales. Se implementará
una base independiente por despacho. Esta entrega configura una sola BD de
desarrollo; el enrutamiento por despacho y sus permisos son el siguiente trabajo.

## Requisitos

- JDK 21 (`java -version`). Java 8 no es compatible con este proyecto.
- Docker Desktop con Docker Compose, o una instalación local de PostgreSQL.
- No hace falta instalar Maven: se incluye `mvnw` y `mvnw.cmd`.

## Arranque en Windows (PowerShell)

Desde la raíz del repositorio:

```powershell
Copy-Item .env.example .env
# Edita .env y cambia POSTGRES_PASSWORD antes de continuar.
docker compose up -d --wait

# Usa el mismo valor de POSTGRES_PASSWORD que configuraste en .env.
$env:DB_PASSWORD = 'tu-clave-local'
cd backend
.\mvnw.cmd spring-boot:run
```

`.env` lo lee Docker Compose; Spring Boot NO lo carga automáticamente. La
contraseña del backend se pasa mediante `DB_PASSWORD`. Si cambias nombre de BD o
usuario en `.env`, configura también `DB_URL` y `DB_USERNAME` en el backend.
Las variables también se pueden definir en la configuración de ejecución del IDE.

En otra terminal:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

Resultado esperado: `status: UP`.

## Linux / macOS

```bash
cp .env.example .env
# Edita .env y cambia POSTGRES_PASSWORD.
docker compose up -d --wait
export DB_PASSWORD='tu-clave-local'
cd backend
./mvnw spring-boot:run
```

## Compilar y probar

Con PostgreSQL en ejecución y `DB_PASSWORD` configurada, desde `backend/`:

```powershell
.\mvnw.cmd clean verify
```

En Linux/macOS: `./mvnw clean verify`.
Las pruebas de integración requieren PostgreSQL; no se sustituye por una BD en
memoria. El JAR se genera en `backend/target/compter-backend-0.0.1-SNAPSHOT.jar`.

## Variables del backend

| Variable | Valor predeterminado |
| --- | --- |
| `DB_URL` | `jdbc:postgresql://localhost:5432/compter_dev` |
| `DB_USERNAME` | `compter_dev` |
| `DB_PASSWORD` | Obligatoria, sin valor predeterminado |
| `SERVER_PORT` | `8080` |

## Migraciones y datos locales

Las migraciones SQL futuras vivirán en
`backend/src/main/resources/db/migration/`, con nombres como
`V1__create_companies.sql`. No se modifica una migración ya aplicada.
Hibernate valida la estructura; no crea ni actualiza tablas automáticamente.
Todavía no hay tablas de negocio ni migraciones iniciales.

`docker compose down` detiene PostgreSQL y conserva sus datos. Las variables de
inicialización de PostgreSQL solo se aplican al crear un volumen vacío: cambiar
la contraseña en `.env` no cambia la de una base ya creada.

Nunca se deben subir contraseñas, documentos de clientes ni respaldos al repositorio.

GitHub Actions incluye una verificación del backend con PostgreSQL 17 en cada
cambio del backend o del workflow.

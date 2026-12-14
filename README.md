# Compter

Gestión documental, financiera y contable.

## Proyecto

Monorepositorio: el backend vive en `backend/`; el frontend se incorporará más adelante.
Java 21, Spring Boot 4.2.0, Maven Wrapper y PostgreSQL 17. La API usa Spring JDBC
con consultas parametrizadas, Spring Security y migraciones Flyway.

El MVP usará HNL, criterio de caja y reportes mensuales/anuales. Esta entrega
implementa accesos y empresas; documentos, operaciones y reportes quedan pendientes.

## Qué funciona

- Login de contador y cliente, identidad actual y logout.
- Contraseñas BCrypt; tokens aleatorios con vencimiento de 8 horas, guardados solo como hash.
- Alta de empresas con nombre, RTN de 14 dígitos y moneda HNL.
- Invitación y activación de clientes; asignación y retiro de acceso a empresas.
- Contadores ven todas las empresas de su despacho; clientes solo las asignadas.
- Una base independiente por despacho. Cada petición API lleva `X-Despacho`;
  la sesión se consulta únicamente en la base de ese despacho.
- Historial de altas, asignaciones, invitaciones, activaciones, login y logout.
- Bloqueo de cuenta durante 15 minutos después de 5 intentos incorrectos.

## Arranque local en Windows / PowerShell

Requisitos: JDK 21, Git y Docker Desktop con Compose. Java 8 no sirve para este proyecto.
No necesitas instalar Maven ni PostgreSQL directamente.

Desde la raíz:

```powershell
Copy-Item .env.example .env
notepad .env
# Cambia POSTGRES_PASSWORD y guarda.
docker compose up -d --wait

$env:DB_PASSWORD = 'la-misma-clave-de-POSTGRES_PASSWORD'
$env:BOOTSTRAP_ENABLED = 'true'
$env:BOOTSTRAP_EMAIL = 'contador@tudespacho.com'
$env:BOOTSTRAP_PASSWORD = 'elige-una-clave-de-al-menos-12-caracteres'
cd backend
.\mvnw.cmd spring-boot:run
```

El código del primer despacho es `principal`. El bootstrap crea un contador solo
si ese correo no existe; no cambia contraseñas ni roles existentes. En siguientes
arranques desactívalo: `$env:BOOTSTRAP_ENABLED = 'false'`. No hay cuentas ni claves
predeterminadas. La contraseña admite como máximo 72 bytes UTF-8 (límite de BCrypt).

`.env` lo lee Compose, no Spring Boot. Las variables del backend deben configurarse
en PowerShell o en el IDE. Si cambias POSTGRES_DB/POSTGRES_USER configura DB_URL y
DB_USERNAME también. La contraseña de un volumen ya creado no cambia por editar .env.

Comprueba: http://localhost:8080/actuator/health → `{"status":"UP"}`.

**Continúa con [la prueba completa de accesos y empresas](docs/pruebas-accesos.md).**

## Dos despachos locales

En `.env`, configura también `SECOND_DB_PASSWORD`. Luego, desde la raíz:

```powershell
docker compose --profile demo up -d --wait
$env:DB_PASSWORD = 'clave-del-primer-postgres'
$env:SECOND_DB_PASSWORD = 'clave-del-segundo-postgres'
$env:SPRING_PROFILES_ACTIVE = 'demo'
$env:BOOTSTRAP_ENABLED = 'true'
$env:BOOTSTRAP_EMAIL = 'contador@tudespacho.com'
$env:BOOTSTRAP_PASSWORD = 'elige-una-clave-de-al-menos-12-caracteres'
cd backend
.\mvnw.cmd spring-boot:run
```

Se habilitan `principal` (5432) y `segundo` (5433), con bases, usuarios y volúmenes
independientes. El bootstrap explícito crea el mismo correo inicial en cada base;
las cuentas y sesiones siguen siendo independientes. Usa login en cada despacho
para obtener sus tokens. El código de despacho no es un secreto ni reemplaza los permisos.

Para volver a un solo despacho: detén el backend y elimina `SPRING_PROFILES_ACTIVE`
de la terminal con `Remove-Item Env:SPRING_PROFILES_ACTIVE`, luego reinicia.

## Compilar y verificar

Desde `backend/`, con PostgreSQL disponible y DB_PASSWORD configurada:

```powershell
.\mvnw.cmd clean verify
```

En Linux/macOS: `./mvnw clean verify`. Las variables se definen con `export`.

La prueba crea dos bases temporales, arranca una API real y verifica login,
activación, logout, expiración, bloqueo y permisos entre empresas y despachos.
Después elimina solo esas bases temporales. La cuenta de prueba necesita permiso
CREATEDB (la cuenta local de Compose y la de CI lo tienen); no uses datos productivos
para ejecutar pruebas. GitHub Actions ejecuta esta misma verificación con PostgreSQL 17.

JAR: `backend/target/compter-backend-0.0.1-SNAPSHOT.jar`.

## Configuración

| Variable | Valor predeterminado |
| --- | --- |
| DB_URL | jdbc:postgresql://localhost:5432/compter_dev |
| DB_USERNAME | compter_dev |
| DB_PASSWORD | Obligatoria |
| SERVER_PORT | 8080 |
| BOOTSTRAP_ENABLED | false |
| BOOTSTRAP_EMAIL / BOOTSTRAP_PASSWORD | Sin valores predeterminados |
| SECOND_DB_URL | jdbc:postgresql://localhost:5433/compter_second (perfil demo) |
| SECOND_DB_USERNAME | compter_second (perfil demo) |
| SECOND_DB_PASSWORD | Obligatoria con perfil demo |

Para otros despachos se añaden entradas a `compter.extra-tenants` mediante
configuración externa, con URL, usuario y contraseña de su base. El alta automática
de despachos no forma parte de esta entrega. Las migraciones se aplican a cada base
al arrancar. El sistema rechaza configurar dos despachos con la misma base.

## Límites de esta entrega

Las invitaciones se entregan como token al contador para compartirlas manualmente;
no se envía correo. No hay recuperación de contraseña, refresh tokens ni interfaz web.
El entorno local usa HTTP; un despliegue real debe servir la API mediante HTTPS y
configurar credenciales, respaldos y límites de peticiones en su infraestructura.
Los tokens se envían en Authorization: Bearer, nunca en cookies; por eso no se usa
CSRF para esta API. No hay CORS abierto ni registro público de contadores.

`docker compose down` conserva los volúmenes. No subas .env, contraseñas, tokens ni
respaldos al repositorio. Las migraciones SQL aplicadas no se editan.

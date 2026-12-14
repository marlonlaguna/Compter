# Prueba manual: accesos y empresas

Arranca el backend con el bootstrap del README. En **otra terminal PowerShell**:

## 1. Login del contador

```powershell
$api = 'http://localhost:8080'
$login = @{ email = 'contador@tudespacho.com'; password = 'la-clave-que-elegiste' } | ConvertTo-Json
$sesion = Invoke-RestMethod -Method Post -Uri "$api/api/auth/login" -ContentType 'application/json' -Headers @{ 'X-Despacho' = 'principal' } -Body $login
$contador = @{ 'X-Despacho' = 'principal'; Authorization = "Bearer $($sesion.accessToken)" }
Invoke-RestMethod "$api/api/auth/me" -Headers $contador
```

Respuesta: tu ID, correo y rol CONTADOR. Una clave incorrecta devuelve 401.

## 2. Crear y consultar una empresa

```powershell
$datos = @{ name = 'Mi empresa de prueba'; rtn = '08011991000001' } | ConvertTo-Json
$empresa = Invoke-RestMethod -Method Post -Uri "$api/api/companies" -Headers $contador -ContentType 'application/json' -Body $datos
Invoke-RestMethod "$api/api/companies" -Headers $contador
```

El RTN debe ser único dentro del despacho. Si repites la creación, obtendrás 409;
puedes usar otro RTN de prueba de 14 dígitos. La moneda de la respuesta será HNL.

## 3. Invitar al cliente y asignarle la empresa

```powershell
$datosCliente = @{ email = 'cliente@example.test' } | ConvertTo-Json
$invitacion = Invoke-RestMethod -Method Post -Uri "$api/api/clients" -Headers $contador -ContentType 'application/json' -Body $datosCliente
$asignacion = "$api/api/companies/$($empresa.id)/clients/$($invitacion.clientId)"
Invoke-RestMethod -Method Post -Uri $asignacion -Headers $contador
```

La invitación vence en 48 horas, es de un solo uso y se devuelve únicamente al
contador. Se comparte por un canal privado; no la guardes en Git. Reinvitar un
cliente pendiente invalida su invitación anterior. Si ya está activo, devuelve 409.

## 4. Activar la cuenta y hacer login como cliente

```powershell
$activacion = @{ token = $invitacion.invitationToken; password = 'elige-otra-clave-de-12-caracteres' } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "$api/api/auth/activate" -Headers @{ 'X-Despacho' = 'principal' } -ContentType 'application/json' -Body $activacion

$datosLogin = @{ email = 'cliente@example.test'; password = 'elige-otra-clave-de-12-caracteres' } | ConvertTo-Json
$sesionCliente = Invoke-RestMethod -Method Post -Uri "$api/api/auth/login" -Headers @{ 'X-Despacho' = 'principal' } -ContentType 'application/json' -Body $datosLogin
$cliente = @{ 'X-Despacho' = 'principal'; Authorization = "Bearer $($sesionCliente.accessToken)" }
Invoke-RestMethod "$api/api/companies" -Headers $cliente
```

El cliente verá únicamente sus empresas asignadas. Sin asignaciones, recibirá `[]`.

## 5. Probar los límites de acceso

```powershell
# Sin token: 401
Invoke-RestMethod "$api/api/companies" -Headers @{ 'X-Despacho' = 'principal' }

# Cliente intentando crear una empresa: 403
Invoke-RestMethod -Method Post -Uri "$api/api/companies" -Headers $cliente -ContentType 'application/json' -Body $datos

# Retirar acceso y consultar de nuevo: 404
Invoke-RestMethod -Method Delete -Uri $asignacion -Headers $contador
Invoke-RestMethod "$api/api/companies/$($empresa.id)" -Headers $cliente
```

PowerShell muestra los estados de error en rojo; en estas comprobaciones es lo esperado.

Con el perfil demo, prueba el mismo token contra otra base:

```powershell
$otroDespacho = @{ 'X-Despacho' = 'segundo'; Authorization = "Bearer $($sesion.accessToken)" }
Invoke-RestMethod "$api/api/companies" -Headers $otroDespacho
```

Resultado: 401. Si inicias sesión por separado en `segundo`, su contador ve solo
las empresas de esa base. Intentar consultar un ID perteneciente a otra base devuelve 404.
Un despacho inexistente o sin cabecera devuelve 400.

## 6. Cerrar sesión

```powershell
Invoke-RestMethod -Method Post -Uri "$api/api/auth/logout" -Headers $cliente
Invoke-RestMethod "$api/api/auth/me" -Headers $cliente
```

La segunda petición devuelve 401: el token quedó revocado inmediatamente.

## Endpoints

Todas las rutas /api requieren X-Despacho. Excepto login y activate, requieren Bearer.

| Método | Ruta | Quién puede usarla |
| --- | --- | --- |
| POST | /api/auth/login | Sin sesión |
| POST | /api/auth/activate | Sin sesión, con invitación |
| GET | /api/auth/me | Contador y cliente |
| POST | /api/auth/logout | Contador y cliente |
| GET | /api/companies | Contador: todas; cliente: asignadas |
| GET | /api/companies/{id} | Contador del despacho o cliente asignado |
| POST | /api/companies | Contador |
| GET | /api/clients | Contador |
| POST | /api/clients | Contador; devuelve invitación |
| POST | /api/companies/{id}/clients/{clientId} | Contador |
| DELETE | /api/companies/{id}/clients/{clientId} | Contador |
| GET | /actuator/health | Público, sin X-Despacho |

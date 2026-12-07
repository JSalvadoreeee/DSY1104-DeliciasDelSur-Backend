# Pruebas de permisos y reglas de negocio contra el gateway (puerto 8080)
$base = "http://localhost:8080/delicias/v1"
$ok = 0
$fallos = 0

function Login($correo, $password) {
    $cuerpo = @{ correo = $correo; password = $password } | ConvertTo-Json
    (Invoke-RestMethod -Method Post -Uri "$base/cuentas/acceso/login" -ContentType "application/json" -Body $cuerpo).token
}

function Llamar($metodo, $ruta, $token, $cuerpo) {
    $p = @{ Method = $metodo; Uri = "$base$ruta"; UseBasicParsing = $true }
    if ($token) { $p.Headers = @{ Authorization = "Bearer $token" } }
    if ($cuerpo) { $p.Body = $cuerpo; $p.ContentType = "application/json" }
    try {
        return [int](Invoke-WebRequest @p).StatusCode
    } catch {
        if ($_.Exception.Response) { return [int]$_.Exception.Response.StatusCode.value__ }
        return 0
    }
}

function Verificar($descripcion, $esperado, $obtenido) {
    if ($esperado -eq $obtenido) {
        $script:ok++
        Write-Host "OK     $descripcion (HTTP $obtenido)" -ForegroundColor Green
    } else {
        $script:fallos++
        Write-Host "FALLO  $descripcion (esperado $esperado, obtenido $obtenido)" -ForegroundColor Red
    }
}

$admin = Login "admin@deliciasdelsur.cl" "admin123"
$vendedor = Login "vendedor@deliciasdelsur.cl" "vendedor123"
$cliente = Login "cliente@deliciasdelsur.cl" "cliente123"

$compra = '{"items":[{"productoId":1,"cantidad":1}]}'
$compraExcesiva = '{"items":[{"productoId":1,"cantidad":99999}]}'

Write-Host "--- Sin sesión ---"
$rutaReal = $base.Replace("/delicias/v1", "/api/v1")
try {
    $codigoReal = [int](Invoke-WebRequest -UseBasicParsing -Method GET -Uri "$rutaReal/productos").StatusCode
} catch {
    $codigoReal = 0
    if ($_.Exception.Response) { $codigoReal = [int]$_.Exception.Response.StatusCode.value__ }
}
Verificar "La ruta real /api/v1 no está expuesta en el gateway" 404 $codigoReal
Verificar "El nombre real /delicias/v1/productos ya no existe (solo la máscara)" 404 (Llamar "GET" "/productos" $null $null)
Verificar "Listar productos (máscara catálogo/articulos)" 200 (Llamar "GET" "/catalogo/articulos" $null $null)
Verificar "Listar categorías" 200 (Llamar "GET" "/catalogo/rubros" $null $null)
Verificar "Crear categoría sin token" 401 (Llamar "POST" "/catalogo/rubros" $null '{"nombre":"X"}')
Verificar "Ver boletas sin token" 401 (Llamar "GET" "/ventas/pedidos" $null $null)

Write-Host "--- Vendedor ---"
Verificar "Listar productos" 200 (Llamar "GET" "/catalogo/articulos" $vendedor $null)
Verificar "Ver detalle de producto" 200 (Llamar "GET" "/catalogo/articulos/1" $vendedor $null)
Verificar "Listar órdenes" 200 (Llamar "GET" "/ventas/pedidos" $vendedor $null)
Verificar "Crear producto" 403 (Llamar "POST" "/catalogo/articulos" $vendedor '{"nombre":"X"}')
Verificar "Editar producto" 403 (Llamar "PUT" "/catalogo/articulos/1" $vendedor '{"nombre":"X"}')
Verificar "Eliminar producto" 403 (Llamar "DELETE" "/catalogo/articulos/1" $vendedor $null)
Verificar "Ver usuarios" 403 (Llamar "GET" "/cuentas/personas" $vendedor $null)
Verificar "Crear una compra" 403 (Llamar "POST" "/ventas/pedidos" $vendedor $compra)

Write-Host "--- Cliente ---"
Verificar "Listar productos" 200 (Llamar "GET" "/catalogo/articulos" $cliente $null)
Verificar "Crear una compra" 201 (Llamar "POST" "/ventas/pedidos" $cliente $compra)
Verificar "Compra con stock insuficiente" 400 (Llamar "POST" "/ventas/pedidos" $cliente $compraExcesiva)
Verificar "Ver sus boletas" 200 (Llamar "GET" "/ventas/pedidos/propios" $cliente $null)
Verificar "Ver todas las boletas" 403 (Llamar "GET" "/ventas/pedidos" $cliente $null)
Verificar "Ver usuarios" 403 (Llamar "GET" "/cuentas/personas" $cliente $null)
Verificar "Crear categoría" 403 (Llamar "POST" "/catalogo/rubros" $cliente '{"nombre":"X"}')

Write-Host "--- Administrador ---"
$nombreCategoria = "Prueba-" + (Get-Date -Format "HHmmss")
$cuerpoCategoria = '{"nombre":"' + $nombreCategoria + '","descripcion":"temporal"}'
Verificar "Ver usuarios" 200 (Llamar "GET" "/cuentas/personas" $admin $null)
Verificar "Ver todas las boletas" 200 (Llamar "GET" "/ventas/pedidos" $admin $null)
Verificar "Crear categoría" 201 (Llamar "POST" "/catalogo/rubros" $admin $cuerpoCategoria)
$idCategoria = ((Invoke-RestMethod "$base/catalogo/rubros") | Where-Object { $_.nombre -eq $nombreCategoria }).id
Verificar "Eliminar la categoría creada" 204 (Llamar "DELETE" "/catalogo/rubros/$idCategoria" $admin $null)

Write-Host "--- Devoluciones, reportes y renovación de token ---"
$compraDev = Invoke-RestMethod -Method Post -Uri "$base/ventas/pedidos" -Headers @{ Authorization = "Bearer $cliente" } -ContentType "application/json" -Body '{"items":[{"productoId":1,"cantidad":2}]}'
$cuerpoDev = '{"boletaId":' + $compraDev.id + ',"motivo":"Producto en mal estado","items":[{"productoId":1,"cantidad":1}]}'
Verificar "Cliente solicita una devolución" 201 (Llamar "POST" "/ventas/postventa" $cliente $cuerpoDev)
Verificar "Cliente ve sus devoluciones" 200 (Llamar "GET" "/ventas/postventa/propias" $cliente $null)
Verificar "Cliente no ve todas las devoluciones" 403 (Llamar "GET" "/ventas/postventa" $cliente $null)
Verificar "Vendedor no ve devoluciones" 403 (Llamar "GET" "/ventas/postventa" $vendedor $null)
Verificar "Administrador ve todas las devoluciones" 200 (Llamar "GET" "/ventas/postventa" $admin $null)
Verificar "Cliente no puede ver el reporte de ventas" 403 (Llamar "GET" "/ventas/informes/ventas" $cliente $null)
Verificar "Vendedor no puede ver el reporte de ventas" 403 (Llamar "GET" "/ventas/informes/ventas" $vendedor $null)
Verificar "Administrador ve el reporte de ventas" 200 (Llamar "GET" "/ventas/informes/ventas" $admin $null)
$sesion = Invoke-RestMethod -Method Post -Uri "$base/cuentas/acceso/login" -ContentType "application/json" -Body '{"correo":"cliente@deliciasdelsur.cl","password":"cliente123"}'
Verificar "El login entrega token de renovación" 200 $(if ($sesion.refreshToken) { 200 } else { 0 })
Verificar "Renovar con el token de renovación" 200 (Llamar "POST" "/cuentas/acceso/refresh" $null ('{"refreshToken":"' + $sesion.refreshToken + '"}'))
Verificar "Un token de acceso no sirve para renovar" 401 (Llamar "POST" "/cuentas/acceso/refresh" $null ('{"refreshToken":"' + $sesion.token + '"}'))
Verificar "Un token de renovación no sirve para llamar a la API" 401 (Llamar "GET" "/ventas/pedidos/propios" $sesion.refreshToken $null)

Write-Host ""
Write-Host "Resultado: $ok correctas, $fallos con fallo"
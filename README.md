# Delicias del Sur - Backend y API Gateway (DSY1104)

API REST de la tienda Delicias del Sur, hecha con Java 21, Spring Boot 3, Spring Security con JWT, MySQL y Swagger. El acceso desde el frontend pasa siempre por un API Gateway.

## Estructura del proyecto

- `backend/`: API REST (puerto 8081). Entidades, servicios, controladores, seguridad y pruebas unitarias.
- `gateway/`: Spring Cloud Gateway (puerto 8080). Único punto de entrada: maneja el CORS y expone la ruta pública `/delicias/v1/**`, que traduce por dentro a `/api/v1/**` del backend. El frontend solo conoce esta dirección y esta ruta.
- `scripts/probar-api.ps1`: pruebas de permisos y reglas de negocio contra el gateway.

## Arquitectura del proyecto

    Frontend React (5173)  ->  Gateway (8080)  ->  Backend (8081)  ->  MySQL (3306)

El backend no debe quedar expuesto públicamente: en el despliegue solo el gateway puede llegar al puerto 8081.

## Requisitos del proyecto

- Java 21
- MySQL (Laragon en local: usuario `root`, sin contraseña, puerto 3306)

## Cómo ejecutar en local

Con MySQL encendido, en dos terminales distintas:

    cd backend
    .\mvnw spring-boot:run

    cd gateway
    .\mvnw spring-boot:run

La base `delicias_del_sur` se crea sola y el `DataSeeder` carga usuarios, categorías y productos si está vacía.

Swagger UI (solo local, directo al backend): http://localhost:8081/swagger-ui.html. No se expone a través del gateway.

## Variables de entorno

| Variable | Dónde | Uso | Valor por defecto |
|---|---|---|---|
| `DB_URL` | backend | URL JDBC de MySQL | Laragon local |
| `DB_USER` | backend | Usuario de MySQL | `root` |
| `DB_PASS` | backend | Contraseña de MySQL | vacía |
| `JWT_SECRET` | backend | Clave para firmar los tokens | clave de desarrollo, cambiarla en producción |
| `JWT_EXPIRATION` | backend | Duración del token en ms | 86400000 (24 h) |
| `BACKEND_URL` | gateway | Dirección del backend | `http://localhost:8081` |
| `CORS_ORIGINS` | gateway | Origen del frontend permitido | `http://localhost:5173` |

## Usuarios de prueba (solo desarrollo)

| Rol | Correo | Contraseña |
|---|---|---|
| ADMINISTRADOR | admin@deliciasdelsur.cl | admin123 |
| VENDEDOR | vendedor@deliciasdelsur.cl | vendedor123 |
| CLIENTE | cliente@deliciasdelsur.cl | cliente123 |

## Endpoints y permisos

Las rutas del backend están versionadas bajo `/api/v1`. Desde el frontend se llaman como `/delicias/v1/...` a través del gateway (por ejemplo `/delicias/v1/productos`).

| Ruta | Método | Quién puede |
|---|---|---|
| `/auth/login`, `/auth/registro` | POST | Público |
| `/productos`, `/productos/{id}` | GET | Público |
| `/categorias`, `/categorias/{id}` | GET | Público |
| `/productos`, `/categorias` | POST, PUT, DELETE | ADMINISTRADOR |
| `/usuarios` | GET, POST, PUT, DELETE | ADMINISTRADOR |
| `/boletas` | POST | CLIENTE y ADMINISTRADOR |
| `/boletas/mis-boletas` | GET | Cualquier usuario autenticado (solo ve las suyas) |
| `/boletas`, `/boletas/{id}` | GET | ADMINISTRADOR y VENDEDOR |
| `/devoluciones` | POST | CLIENTE y ADMINISTRADOR (solo sobre sus compras y dentro de 10 días) |
| `/devoluciones/mis-devoluciones` | GET | Cualquier usuario autenticado (solo ve las suyas) |
| `/devoluciones`, `/devoluciones/{id}` | GET | ADMINISTRADOR |
| `/devoluciones/{id}/aprobar`, `/devoluciones/{id}/rechazar` | PUT | ADMINISTRADOR |
| `/devoluciones/{id}` | DELETE | Dueño de la solicitud o ADMINISTRADOR (solo si sigue SOLICITADA) |
| `/reportes/ventas?desde=AAAA-MM-DD&hasta=AAAA-MM-DD` | GET | ADMINISTRADOR |

El vendedor solo puede consultar productos y órdenes. Cualquier otra operación recibe 403.

## Regla de negocio principal

Al crear una boleta el servidor valida el stock, calcula el total (aplicando la oferta de cada producto) y descuenta el stock, todo dentro de una transacción. El cliente solo envía productos y cantidades.

## Devoluciones y reporte de ventas

**Devoluciones.** El cliente solicita desde una compra propia (máximo 10 días) indicando productos, cantidades y motivo. No puede devolver más unidades de las compradas, descontando las que ya tiene pedidas o aprobadas. El reembolso se calcula con el precio que pagó. El administrador la aprueba (se repone el stock y la boleta pasa a `DEVOLUCION_PARCIAL` o `DEVUELTA`) o la rechaza indicando el motivo. El cliente puede retirar la solicitud mientras siga `SOLICITADA`.

**Reporte de ventas.** Entrega, para el rango de fechas, la cantidad de boletas, unidades vendidas, total vendido, total devuelto (devoluciones aprobadas), venta neta, ticket promedio, ventas por día y los 5 productos más vendidos. Sin fechas usa los últimos 30 días.

## Gateway: máscaras de rutas

El frontend no usa los nombres reales del backend. El Gateway (puerto 8080) publica sinónimos agrupados por módulo y los traduce con `RewritePath`. Las rutas reales (`/api/v1/...`) no se exponen por el Gateway.

| Módulo | Ruta pública (frontend) | Ruta real (backend) |
|---|---|---|
| Catálogo | `/delicias/v1/catalogo/articulos` | `/api/v1/productos` |
| Catálogo | `/delicias/v1/catalogo/rubros` | `/api/v1/categorias` |
| Ventas | `/delicias/v1/ventas/pedidos` | `/api/v1/boletas` |
| Ventas | `/delicias/v1/ventas/pedidos/propios` | `/api/v1/boletas/mis-boletas` |
| Ventas | `/delicias/v1/ventas/postventa` | `/api/v1/devoluciones` |
| Ventas | `/delicias/v1/ventas/postventa/propias` | `/api/v1/devoluciones/mis-devoluciones` |
| Ventas | `/delicias/v1/ventas/informes` | `/api/v1/reportes` |
| Cuentas | `/delicias/v1/cuentas/acceso` | `/api/v1/auth` |
| Cuentas | `/delicias/v1/cuentas/personas` | `/api/v1/usuarios` |

Swagger documenta el backend con sus rutas reales en http://localhost:8081/swagger-ui.html.

## Renovación del token JWT

El login entrega dos tokens: el de **acceso** (30 minutos, se envía en `Authorization: Bearer`) y el de **renovación** (7 días). Cuando el de acceso vence, el frontend llama a `POST /cuentas/acceso/refresh` con `{"refreshToken": "..."}` y recibe un par nuevo. El token de renovación no sirve para llamar a la API y el de acceso no sirve para renovar. Si el usuario fue desactivado, la renovación falla con 401 y debe iniciar sesión otra vez.

## Pruebas

Pruebas unitarias (JUnit 5 y Mockito) de los servicios:

    cd backend
    .\mvnw test

Pruebas de permisos contra la API en ejecución (backend y gateway encendidos):

    .\scripts\probar-api.ps1

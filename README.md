# Farmacia Maya — Punto de venta

Aplicación de escritorio (Java 21 + JavaFX + SQLite) para la caja de Farmacia Maya.

## Funciones

- **Punto de venta**: búsqueda por código de barras (compatible con lector), nombre o sustancia activa;
  cálculo de subtotal, IVA, total y cambio; ticket de venta que se puede imprimir.
- **Formas de pago**: efectivo, tarjeta, transferencia o mixto (por ejemplo, parte con tarjeta y el resto
  en efectivo). Tarjeta y transferencia llevan una referencia opcional. El cambio solo se da en efectivo.
- **Inventario por lotes**: cada entrada de mercancía se registra con su lote y caducidad.
  Las ventas descuentan primero del lote que caduca antes (FEFO) y nunca venden lotes caducados.
  Cada venta guarda de qué lote salió cada pieza, por si hay que rastrear un lote retirado.
- **Compras**: proveedores (nombre, RFC, contacto) y entradas de mercancía por factura o remisión, con
  varios productos por entrada. Cada renglón crea un lote con su caducidad y **costo por pieza sin IVA**.
  No se puede registrar dos veces la misma factura del mismo proveedor. El inventario muestra el último
  costo y el margen de cada producto.
- **Alertas**: existencia baja (amarillo) y caducidad en menos de 90 días o lotes caducados (rojo).
- **Medicamentos con receta (℞)**: piden confirmación antes de cobrar.
- **Devoluciones y cancelaciones**: parciales o de toda la venta (botón *Devolver todo*). Las autoriza
  un administrador (si atiende un cajero, se piden usuario y contraseña del administrador) y llevan motivo.
  Los productos en buen estado regresan a su lote original; los que no se pueden revender se dan de baja.
  No se puede devolver más de lo vendido. Se elige la forma de reembolso (se sugiere la misma con que
  se pagó). Se imprime una nota de devolución.
- **Corte de caja**: cada cajero puede ver e imprimir el corte de sus ventas del día, separado por forma
  de pago. El efectivo esperado es lo cobrado en efectivo menos los reembolsos en efectivo; tarjeta y
  transferencia aparecen aparte para cuadrarlas con la terminal y el banco.
- **Reportes** (administrador): ventas por día, productos más vendidos y ventas por cajero, con
  total, devoluciones, venta neta, IVA, ticket promedio, totales por forma de pago y **utilidad bruta**
  para cualquier rango de fechas. La utilidad usa el costo real del lote del que salió cada pieza; las
  piezas de lotes sin costo registrado (anteriores a la versión 0.5) se excluyen y se avisa cuántas son.
- **Respaldos automáticos**: al abrir la app (si el último tiene más de 12 horas) y al cerrarla.
  Se conservan los 14 más recientes. El administrador también puede respaldar a mano.
- **Usuarios y roles**: el administrador ve todo; el cajero solo el punto de venta.
  Contraseñas cifradas con bcrypt. Siempre debe quedar un administrador activo.

## Atajos del punto de venta

| Tecla | Acción |
|---|---|
| F2 | Ir al buscador |
| ↓ | Pasar del buscador a los resultados |
| Enter | Agregar el producto |
| + / − | Cambiar la cantidad del producto seleccionado |
| Supr | Quitar el producto seleccionado |
| F5 / F6 / F7 / F8 | Cobrar en efectivo / tarjeta / transferencia / mixto |
| F12 | Cobrar |

## Instalación en la computadora de la farmacia (Linux)

```bash
./gradlew packageDeb
```

Genera `build/dist/farmacia-maya_<versión>_amd64.deb`, que ya incluye Java. En la computadora de la farmacia:

```bash
sudo apt install ./farmacia-maya_0.5.0_amd64.deb
```

Queda en el menú de aplicaciones como **Farmacia Maya**. Para actualizar, instala el `.deb` nuevo
de la misma forma: los datos se conservan y la base de datos se actualiza sola al abrir la app.

### Raspberry Pi

Funciona en Raspberry Pi 4 o 5 con **Raspberry Pi OS de 64 bits con escritorio** (`uname -m` debe decir
`aarch64`; la versión de 32 bits no sirve). Se recomiendan 4 GB de RAM o más.

El instalador `.deb` se genera para el procesador de la computadora donde se compila, así que en la
Raspberry hay que compilarlo ahí mismo:

```bash
sudo apt install -y git fakeroot binutils
git clone git@github.com:FernandoRe0309/FarmaciaMaya.git farmacia-maya
cd farmacia-maya
curl https://mise.run | sh && ~/.local/bin/mise trust && ~/.local/bin/mise install   # instala Java 21
~/.local/bin/mise exec -- ./gradlew packageDeb
sudo apt install ./build/dist/farmacia-maya_*_arm64.deb
```

Para actualizar: `git pull`, vuelve a generar el paquete e instálalo igual.

Si la ventana se ve negra o con fallas gráficas, ábrela con dibujo por software:
`JAVA_TOOL_OPTIONS=-Dprism.order=sw /opt/farmacia-maya/bin/farmacia-maya`

### Datos y respaldos

- Base de datos: `~/.farmacia-maya/farmacia.db` (en la cuenta de Linux que usa la caja)
- Respaldos: `~/.farmacia-maya/respaldos/`

Los respaldos están en el mismo disco, así que **cópialos también a una memoria USB o a la nube**.

Para **restaurar** un respaldo: cierra la app, borra `farmacia.db-wal` y `farmacia.db-shm` si existen,
y copia el respaldo encima de `farmacia.db`.

### Impresora de tickets

La app imprime con las impresoras del sistema. Una impresora térmica de 58 u 80 mm funciona si
está agregada en **Configuración → Impresoras** con su controlador. El texto se ajusta solo al
ancho del papel.

## Desarrollo

Requisito: Java 21 (`mise install` en esta carpeta lo instala). Gradle no hace falta: lo descarga `./gradlew`.

```bash
./gradlew run          # abre la aplicación
./gradlew test         # ejecuta las pruebas
./gradlew packageDeb   # genera el instalador .deb
```

Para probar sin tocar tus datos, usa otra base de datos:

```bash
./gradlew run -Pdb=/ruta/prueba.db
```

### Estructura

```
src/main/java/com/farmaciamaya/
├── db/        Conexión a SQLite y migraciones
├── model/     Datos: productos, lotes, carrito, ticket, reportes, dinero
├── service/   Reglas de negocio: usuarios, inventario, ventas, devoluciones, compras, reportes, respaldos
└── ui/        Pantallas JavaFX e impresión
src/main/resources/
├── db/        Scripts SQL del esquema (V1, V2, …)
├── icons/     Icono de la app
└── app.css    Estilo visual
src/packaging/linux/   Lanzador del menú para el .deb
```

Para cambiar el esquema de la base de datos, crea el siguiente script (por ejemplo `V5__descripcion.sql`) y agrégalo a
`Database.MIGRATIONS`. Nunca edites una migración que ya se ejecutó en la farmacia.

## Ideas para siguientes versiones

- Copia automática de los respaldos a una memoria USB o a la nube

# Farmacia Maya — Punto de venta

Aplicación de escritorio (Java 21 + JavaFX + SQLite) para la caja de Farmacia Maya.

## Funciones de la versión 0.1

- **Punto de venta**: búsqueda por código de barras (compatible con lector), nombre o sustancia activa;
  cálculo de subtotal, IVA, total y cambio; ticket de venta.
- **Inventario por lotes**: cada entrada de mercancía se registra con su lote y caducidad.
  Las ventas descuentan primero del lote que caduca antes (FEFO) y nunca venden lotes caducados.
  Cada venta guarda de qué lote salió cada pieza, por si hay que rastrear un lote retirado.
- **Alertas**: existencia baja (amarillo) y caducidad en menos de 90 días o lotes caducados (rojo).
- **Medicamentos con receta (℞)**: piden confirmación antes de cobrar.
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
| F12 | Cobrar |

## Desarrollo

Requisito: Java 21 (`mise install` en esta carpeta lo instala). Gradle no hace falta: lo descarga `./gradlew`.

```bash
./gradlew run      # abre la aplicación
./gradlew test     # ejecuta las pruebas
```

La base de datos se guarda en `~/.farmacia-maya/farmacia.db`. Para usar otra:

```bash
./gradlew run -Pdb=/ruta/prueba.db
```

### Estructura

```
src/main/java/com/farmaciamaya/
├── db/        Conexión a SQLite y migraciones
├── model/     Datos: productos, lotes, carrito, ticket, dinero
├── service/   Reglas de negocio: usuarios, inventario, ventas
└── ui/        Pantallas JavaFX
src/main/resources/
├── db/        Scripts SQL del esquema (V1, V2, …)
└── app.css    Estilo visual
```

Para cambiar el esquema de la base de datos, crea `V2__descripcion.sql` y agrégalo a
`Database.MIGRATIONS`. Nunca edites una migración que ya se ejecutó en la farmacia.

## Pendiente para siguientes versiones

- Impresión del ticket en impresora térmica
- Reportes y corte de caja
- Instalador para Windows (jpackage)
- Respaldo automático de la base de datos

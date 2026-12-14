# KipEgg — flujos y casos de uso

## Flujo principal

```mermaid
flowchart LR
    S[Iniciar sesión] --> L[Seleccionar lote]
    L --> R[Registrar jornada]
    R --> V{¿Datos válidos?}
    V -- No --> E[Mostrar error y corregir]
    E --> R
    V -- Sí --> I[Actualizar inventario]
    I --> D[Actualizar indicadores]
    D --> P[Dashboard]
    P --> Q[Consultar asistente]
```

## Casos de uso

### CU-01 — Crear lote

El dueño o administrador registra código, fecha de ingreso y cantidad inicial de aves. El sistema crea el lote como activo y registra auditoría.

### CU-02 — Registrar jornada diaria

El operador selecciona el lote y registra alimento, producción, clasificación, mortalidad y notas. El sistema valida la jornada, actualiza inventario y guarda auditoría.

### CU-03 — Registrar venta

El administrador selecciona una clasificación, indica cubetas, cliente y precio. El sistema verifica stock, registra la venta y descuenta inventario.

### CU-04 — Registrar gasto

El administrador registra categoría, fecha, valor y descripción. El sistema asigna el gasto a la granja y lo incluye en el cálculo de costos.

### CU-05 — Consultar rendimiento

El usuario filtra por lote y período. El sistema calcula postura, mortalidad, consumo por huevo, ventas, gastos y margen.

### CU-06 — Consultar asistente

El usuario pregunta en lenguaje natural. El sistema recupera datos relevantes, genera una explicación basada en métricas y muestra las fuentes utilizadas.

## Historias de usuario

Cada historia debe incluir criterios de aceptación, reglas de negocio, pruebas y definición de terminado. La lista ejecutable se mantiene en GitHub Issues.

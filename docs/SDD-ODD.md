# KipEgg — ODD + SDD

Este proyecto usa dos niveles complementarios de definición:

- **ODD (Outcome-Driven Development):** define qué resultado del negocio queremos obtener y cómo sabremos que ocurrió.
- **SDD (Specification-Driven Development):** convierte ese resultado en una especificación verificable para producto, móvil, API, datos y panel.

El SDD debe dejar evidencia durable en el repositorio: decisiones, contratos, reglas, pruebas y resultados de validación. Una conversación o una instrucción de un agente no es una especificación hasta que queda registrada aquí o en el issue asociado.

## Flujo de trabajo

```mermaid
flowchart LR
    O[Outcome ODD] --> I[Issue de producto]
    I --> S[Especificación SDD]
    S --> D[Diseño y contrato]
    D --> C[Código]
    C --> T[Pruebas y evaluación]
    T --> E[Evidencia y telemetría]
    E --> O
```

## ODD: resultado esperado

Cada iniciativa debe registrar:

| Campo | Pregunta |
|---|---|
| Outcome ID | ¿Cómo identificamos el resultado? |
| Problema | ¿Qué situación del avicultor queremos mejorar? |
| Hipótesis | ¿Qué cambio de KipEgg debería producir el resultado? |
| Métrica | ¿Cómo se mide? |
| Línea base | ¿Desde qué valor partimos? |
| Meta | ¿Qué valor objetivo esperamos? |
| Evidencia | ¿Qué datos, reporte o prueba lo demuestra? |
| Riesgos | ¿Qué puede invalidar la conclusión? |

Ejemplo: `OUT-01` — reducir el tiempo de registro de una jornada a menos de dos minutos, medido con registros de sesión y pruebas de usabilidad.

## SDD: especificación verificable

Una especificación de KipEgg debe contener como mínimo:

1. Contexto y alcance.
2. Historia de usuario y actor.
3. Reglas de negocio y casos límite.
4. Contrato de API o evento, si aplica.
5. Cambios del modelo de datos, si aplica.
6. Criterios de aceptación comprobables.
7. Pruebas requeridas por capa.
8. Riesgos, decisiones y preguntas abiertas.
9. Evidencia de ejecución: pruebas, build, migración, captura o traza.

## Estructura documental

```text
docs/
├── outcomes/       Resultados, métricas y evidencia ODD
├── specs/          Especificaciones funcionales y técnicas SDD
├── decisions/      ADR y decisiones reversibles o permanentes
├── OBSERVABILITY.md
└── SDD-ODD.md
```

Los templates se encuentran en `docs/specs/TEMPLATE.md` y en `.github/ISSUE_TEMPLATE/`.

## Definition of Ready

Una issue está lista para desarrollo cuando tiene outcome relacionado, alcance, actor, criterios de aceptación, contrato o modelo afectado y riesgos conocidos.

## Definition of Done

Una issue está terminada cuando el código, las pruebas, la documentación SDD, las migraciones y la evidencia de validación están actualizados. Si interviene un agente, también debe existir una traza o resumen de ejecución sin secretos.

## Reglas para agentes

- Leer la especificación y las decisiones antes de modificar código.
- No inventar contratos ni reglas que no estén en la issue o en `docs/`.
- Proponer cambios de alcance como una actualización SDD antes de implementarlos.
- Registrar comandos, pruebas y resultado en el PR o en la evidencia asociada.
- No guardar prompts, tokens, contraseñas ni datos personales sin una política explícita.


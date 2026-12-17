# KipEgg · Cómo llevar una historia de usuario a producción

**SDD** (desarrollo guiado por especificaciones) es el método de trabajo del equipo. Antes de implementar, acuerden qué debe hacer la historia y cómo demostrar que funciona. **ODD** (desarrollo guiado por resultados) ayuda a decidir qué mejora aporta ese trabajo y cómo medirla.

Para un cambio puntual, la issue y el PR suelen ser suficientes. Usen una especificación versionada cuando otros módulos necesiten consultar las reglas o cuando el cambio afecte contratos, permisos, datos o casos límite. Actualicen la fuente compartida y enlácenla desde la issue.

## Flujo de trabajo

1. **Entender el resultado.** Indica quién tiene el problema, qué quiere lograr y cómo se verá la mejora. Por ejemplo, un operador registra una jornada en menos de dos minutos. Si se mide la mejora, anota la situación de partida, la meta y cómo se compararán. [Resultados ODD](outcomes/README.md)
2. **Acordar el comportamiento.** Escribe un ejemplo válido, qué debe pasar ante el error más probable y qué rol puede realizar la acción. Si Flutter, React y la API comparten el cambio, revisa con sus responsables los campos, permisos y respuestas antes de programar. [Plantilla SDD](specs/TEMPLATE.md)
3. **Implementar desde `develop`.** Trae los cambios publicados, abre la rama de trabajo, actualiza los contratos o migraciones afectados y prueba los resultados esperados con datos de prueba.
4. **Validar con Ward y abrir el PR.** Ejecuta las comprobaciones que correspondan al cambio. En el PR hacia `develop`, enlaza la issue y deja los resultados y la ejecución de CI. Si usaste un agente, conserva un resumen verificable de sus acciones y pruebas. [Ward y GitHub Actions](implementacion/ward-ci.md) · [Observabilidad de agentes](OBSERVABILITY.md)
5. **Comprobar la entrega integrada.** Si el cambio afecta el flujo de la granja o el despliegue, repite el caso de aceptación en el ambiente acordado. Registra los pendientes y cierra la issue cuando se cumplan sus criterios. Para una publicación, valida primero en staging, promueve la versión aprobada y comprueba su salud. [Despliegue en AWS](implementacion/despliegue-aws.md)

## Cuándo está lista una issue para empezar

- Indica quién usa la función y qué resultado espera.
- Describe el alcance y los criterios que se pueden comprobar.
- Identifica roles, dependencias y reglas relevantes. Si otro módulo depende del cambio, enlaza el contrato, el modelo o el ejemplo acordado.
- Registra las dudas que todavía afectan la implementación.

## Evidencia mínima para completar una issue

| Qué registrar | Dónde verlo |
| --- | --- |
| Criterio comprobado y resultado esperado frente al observado | En el PR o en la issue. Para un cambio de interfaz, una captura o los pasos para repetir el caso suelen bastar. |
| Pruebas ejecutadas y resultado | En el PR, con comandos o enlace a Ward CI. Indica el ambiente y los datos de prueba si influyen en el resultado. |
| Contrato, migración o decisión que cambió | En el archivo versionado correspondiente, enlazado desde el PR. |
| Validación después de integrar, cuando corresponda | En la issue, con el ambiente, la versión y el resultado del caso. |
| Trabajo con agente, cuando corresponda | En el PR o la evidencia asociada, con resumen o enlace a una traza revisada. Mantén fuera credenciales, prompts con información sensible y datos personales. |

Un PR fusionado a `develop` registra la integración del código. Si la issue sigue abierta y cumple sus criterios, el responsable la cierra manualmente y deja el enlace al PR. Si queda trabajo dentro del alcance, indica qué falta por validar o implementar.

## Un ejemplo completo

Para registrar una jornada, el operador elige un lote con 500 aves y reporta 410 huevos, 7 rotos y 1 baja. La prueba espera 403 huevos buenos y 499 aves vivas. Cuando simula una caída de red y reenvía la misma solicitud, los saldos y el número de jornadas se mantienen. El PR enlaza la prueba, Ward CI y el [caso de uso](WORKFLOWS.md#cu-02--registrar-la-jornada). El objetivo de registrar la jornada en menos de dos minutos se mide por separado con una prueba de uso. [OUT-01](outcomes/OUT-01-jornada-movil.md)

## Dónde guardar cada cosa

- [GitHub Issues](https://github.com/Camilo868/KIPEGG/issues) para el alcance y el estado de cada historia.
- [Plantilla SDD](specs/TEMPLATE.md) para reglas compartidas, contratos y casos que otras personas deben consultar.
- [Resultados ODD](outcomes/README.md) para métricas, línea base y evidencia de impacto.
- [Decisiones de arquitectura](decisions/README.md) para acuerdos que cambian el diseño del proyecto.

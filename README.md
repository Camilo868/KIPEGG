# KipEgg

KipEgg es una plataforma para pequeños avicultores. Centraliza la operación diaria de la granja: lotes, aves, alimento, producción de huevos, mortalidad, inventario, gastos, costos y ventas. En una segunda etapa incorpora un asistente virtual que interpreta los indicadores y acompaña las decisiones del productor.

## Arquitectura objetivo

- **Aplicación móvil:** Flutter + Dart para Android y iOS.
- **Backend:** Java 21 + Spring Boot, API REST y reglas de negocio.
- **Base de datos:** PostgreSQL con migraciones Flyway.
- **Panel administrativo:** React + Vite para administración, reportes y configuración.
- **Infraestructura local:** Docker Compose.

```text
apps/mobile        Aplicación Flutter
admin              Panel web React
backend            API Spring Boot
docs               Producto, procesos, casos de uso y contratos
```

## Inicio rápido

```bash
docker compose up -d postgres
cd backend && mvn spring-boot:run
cd admin && npm install && npm run dev
cd apps/mobile && flutter pub get && flutter run

# Desde la raíz, con Flutter preparado y Ward y Python en PATH
ward check
```

### Usuarios de desarrollo

El seed con granjas, usuarios y roles de prueba no se carga automáticamente con Flyway. Después de que el backend haya aplicado las migraciones, cárgalo manualmente desde la raíz:

```bash
docker exec -i kipegg-postgres psql -U kipegg -d kipegg < backend/src/main/resources/db/seed/dev_seed.sql
```

Es idempotente, así que puedes re-ejecutarlo sin duplicar datos. Contraseña común para los usuarios de prueba: `KipEggDev123!` (`owner_a`, `admin_a`, `operator_a`, `owner_b`).

- API: `http://localhost:8080`
- Panel administrativo: `http://localhost:5173`

## Documentación

- [Producto y MVP](docs/PRODUCT.md) explica qué resuelve KipEgg, qué entra en cada etapa y cómo se valida.
- [Procesos y casos de uso](docs/WORKFLOWS.md) muestra quién hace cada paso y qué ocurre si algo falla.
- [Cómo preparar y entregar una historia](docs/SDD-ODD.md) describe el flujo de trabajo y la evidencia para cerrar la issue.
- [Arquitectura, modelo de datos y API](docs/ARCHITECTURE.md)
- [Modelo PostgreSQL](docs/DATA_MODEL.md) y [contratos REST con OpenAPI](docs/API.md)
- [Guía de implementación del equipo y guías individuales](docs/implementacion/README.md)
- [Despliegue y recuperación en AWS](docs/implementacion/despliegue-aws.md)
- [Especificación SDD](docs/specs/TEMPLATE.md)
- [Observabilidad de agentes](docs/OBSERVABILITY.md)
- [Cómo ejecutar Ward y leer el CI de GitHub Actions](docs/implementacion/ward-ci.md)
- [Configuración de Ward](ward.toml)

El trabajo funcional se desglosa en [issues de GitHub](https://github.com/Camilo868/KIPEGG/issues) y se desarrolla en la rama `develop`.

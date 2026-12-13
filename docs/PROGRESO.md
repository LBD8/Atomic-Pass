# PROGRESO — Atomic Pass

Estado actualizado para retomar el proyecto en otra sesión.

Última actualización: 2026-12-13.

## Estado general

- Plan aprobado por el usuario.
- Documentación base creada.
- Todavía no se ha iniciado la fase 0 de implementación.
- Todavía no existe estructura de proyecto Android.

## Fase actual

**Pendiente de confirmación del usuario para iniciar Fase 0.**

## Decisiones aprobadas

- Nombre de la app: **Atomic Pass**.
- Dirección visual: **Atómica**.
- Arquitectura: MVVM por capas, Kotlin, Compose, Material 3, Hilt, corrutinas y Flow.
- Base de datos: Room con SQLCipher.
- `minSdk 34`, `targetSdk 36`.
- Sin backend, sin cuentas, sin analíticas y sin permiso `INTERNET`.
- Biometría fuerte como acceso diario.
- Contraseña maestra como recuperación mediante Argon2id.
- AES-256-GCM a nivel de campos y archivos.
- Respaldo automático cifrado, restaurable con contraseña maestra.
- Exportación cifrada manual con contraseña independiente de la maestra.
- Bloqueo al salir: inmediato por defecto.
- Portapapeles: sensible y borrado diferido por defecto a 30 segundos.
- Respaldo: conservar por defecto 5 versiones.
- Coincidencia web en autocompletado: dominio exacto por defecto.
- Git local; no publicar sin permiso.

## Entorno conocido

- PC: CachyOS.
- Herramientas ya presentes según el usuario:
  - Android Studio;
  - SDK;
  - `adb`.
- Teléfono de pruebas: Samsung Galaxy A26 5G con Android 16.

## Versiones verificadas en documentación oficial

Verificado el 2026-12-13:

- Compose BOM: `2026.12.00`.
- Material 3: `1.5.0`.
- Navigation Compose: `2.10.2`.
- AndroidX Hilt: `1.4.0`.
- Room: `2.8.5`.
- SQLCipher para Android: `4.21.0`, Community.
- AndroidX Biometric: `1.4.0`.
- Bouncy Castle: `1.87`.
- CameraX: `1.7.0`.
- WorkManager: `2.12.0`.

Pendiente en fase 0:

- versión compatible de AGP;
- versión compatible de Kotlin;
- versión compatible de KSP;
- JDK necesario;
- build-tools;
- verificación conjunta de dependencias.

## Historial

### 2026-12-13 — Documentación base

Hecho:

- Leído y aprobado el plan.
- Creados:
  - `AGENTS.md`;
  - `docs/PLAN.md`;
  - `docs/SEGURIDAD.md`;
  - `docs/PROGRESO.md`.

Siguiente paso:

- Iniciar Fase 0 tras confirmación del usuario.

## Fases

| Fase | Estado |
|---|---|
| 0. Entorno y “Hola mundo” | Pendiente de inicio |
| 1. Criptografía y base de datos | Pendiente |
| 2. Contraseña maestra, biometría y bloqueo | Pendiente |
| 3. Bóveda y sistema de diseño | Pendiente |
| 4. TOTP y QR | Pendiente |
| 5. Generador | Pendiente |
| 6. Respaldo y restauración | Pendiente |
| 7. Importación y exportación | Pendiente |
| 8. Autocompletado | Pendiente |
| 9. Pulido, rendimiento y accesibilidad | Pendiente |
| 10. Revisión de seguridad y release | Pendiente |

## Notas para retomar

1. Leer `AGENTS.md` antes de tocar código.
2. No empezar una fase nueva sin confirmación del usuario.
3. No usar `sudo` ni borrar archivos sin permiso.
4. No aceptar secretos reales; usar siempre datos ficticios.
5. Antes de fijar versiones, verificar la documentación oficial vigente.
6. Al cerrar cada fase, actualizar esta tabla y el historial.

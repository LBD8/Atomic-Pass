# PROGRESO — Atomic Pass

Estado actualizado para retomar el proyecto en otra sesión.

Última actualización: 2026-12-13.

## Estado general

- Plan aprobado por el usuario.
- Fase 0 terminada y confirmada.
- Fase 1 terminada y confirmada.
- Fase 2 completada (código, pruebas, compilación, lint).
- Pendiente: instalar en el teléfono y commit final de la fase 2.

## Fase actual

**Fase 2 — Contraseña maestra, biometría y bloqueo.**

## Estado de las fases previas

### Fase 0 — Entorno y “Hola mundo” — Terminada

- APK instalado y abierto en el Samsung Galaxy A26.
- Pantalla “Atomic Pass — Entorno verificado” visible en el celular.
- Sin permiso `INTERNET`.

### Fase 1 — Criptografía y base de datos — Terminada

- Módulo `core:crypto` creado (Kotlin puro, sin Android).
- AES-256-GCM, HKDF-SHA-256, PBKDF2WithHmacSHA256 (210k iteraciones), VaultKeyWrapper.
- 18 pruebas unitarias en verde (cifrado/descifrado, clave incorrecta, texto manipulado, AAD incorrecto, texto vacío, misma entrada = misma clave, sal diferente = clave diferente, contraseña diferente = clave diferente, longitud de salida, longitud de sal, borrado de contraseña, round-trip de envoltura, contraseña incorrecta, contenido manipulado, versión desconocida).
- Nota: Argon2id es el objetivo final; PBKDF2 es el paso intermedio funcional por compatibilidad con Bouncy Castle 1.87.

### Fase 2 — Contraseña maestra, biometría y bloqueo — Completada (código)

**Código creado:**

- `AtomicPassApplication.kt` — carga `libsqlcipher` al iniciar el proceso.
- `db/VaultDatabaseHelper.kt` — base de datos SQLCipher con clave binaria derivada de la bóveda. Solo metadatos consultables (título, dominio, carpeta, favorito, estado).
- `security/KeystoreHelper.kt` — clave AES-256-GCM en Android Keystore con `BIOMETRIC_STRONG`, autenticación en cada uso, invalidación al cambiar huellas, StrongBox si disponible.
- `security/VaultManager.kt` — gestor principal: estado bloqueado/desbloqueado, creación de bóveda, desbloqueo con contraseña maestra, desbloqueo con biometría, cambio de contraseña, bloqueo automático por inactividad (5 min), cierre de base de datos al bloquear.
- `ui/unlock/UnlockScreen.kt` — pantalla de desbloqueo en Compose con botón de biometría y campo de contraseña maestra.
- `MainActivity.kt` — extiende `FragmentActivity`, `FLAG_SECURE` en ventana, inicializa `VaultManager`, muestra pantalla de desbloqueo si está bloqueada.

**Dependencias agregadas:**
- SQLCipher para Android 4.21.0
- AndroidX Biometric 1.4.0
- AndroidX DataStore Preferences 1.1.1
- `core:crypto` como dependencia del módulo `app`

**Estado de compilación y seguridad:**

- `:app:assembleDebug`: correcto.
- `:app:testDebugUnitTest`: correcto.
- `:app:lintDebug`: correcto.
- `:core:crypto:test`: correcto.
- APK debug sin permiso `INTERNET`.
- Permisos del APK: `USE_BIOMETRIC`, `USE_FINGERPRINT` (solo los necesarios para biometría).
- `allowBackup=false`.
- `FLAG_SECURE` en todas las pantallas.

**Pendiente:**

- Instalar el APK en el teléfono.
- Abrir la app y verificar la pantalla de desbloqueo.
- Commit final de la fase 2.

## Decisiones aprobadas

- Nombre de la app: **Atomic Pass**.
- Dirección visual: **Atómica**.
- Arquitectura: MVVM por capas, Kotlin, Compose, Material 3, corrutinas y Flow. (Hilt pospuesto por problemas de versión del plugin).
- Base de datos: SQLCipher directo en fase 2; Room se agregará en una fase posterior.
- `minSdk 34`, `targetSdk 36`.
- Sin backend, sin cuentas, sin analíticas y sin permiso `INTERNET`.
- Biometría fuerte como acceso diario.
- Contraseña maestra como recuperación mediante PBKDF2 (objetivo: Argon2id).
- AES-256-GCM a nivel de campos y archivos.
- Bloqueo al salir: inmediato por defecto (vía `onResume` → `lock()`).
- Bloqueo por inactividad: 5 minutos.
- Git local; no publicar sin permiso.

## Entorno conocido

- PC: CachyOS.
- Herramientas disponibles:
  - Android Studio 2026.2.2;
  - JBR OpenJDK 25.0.4.1;
  - SDK en `~/Android/Sdk`;
  - `adb`;
  - Gradle 9.6.0.
- Android Gradle Plugin estable usado: 9.5.3.
- SDK actual del proyecto:
  - `compileSdk = 37`;
  - `compileSdkMinor = 1`;
  - `targetSdk = 36`;
  - `minSdk = 34`.
- Teléfono de pruebas: Samsung Galaxy A26 5G con Android 16.

## Versiones verificadas en documentación oficial

Verificado el 2026-12-13:

- Android Gradle Plugin estable: `9.5.3`.
- Kotlin Gradle Plugin: `2.5.0`.
- Compose BOM: `2026.12.00`.
- Material 3: `1.5.0`.
- Activity Compose: `1.13.0`.
- Room: `2.8.5` (no usado aún; pendiente de fase posterior).
- SQLCipher para Android: `4.21.0`, Community.
- AndroidX Biometric: `1.4.0`.
- AndroidX DataStore Preferences: `1.1.1`.
- Bouncy Castle: `1.87`.
- CameraX: `1.7.0` (pendiente de fase 4).
- WorkManager: `2.12.0` (pendiente de fase 6).

## Historial

### 2026-12-13 — Documentación base

Creados: `AGENTS.md`, `docs/PLAN.md`, `docs/SEGURIDAD.md`, `docs/PROGRESO.md`.

### 2026-12-13 — Fase 0 terminada

Entorno verificado, estructura mínima creada, APK instalado y abierto en el teléfono.

### 2026-12-13 — Fase 1 terminada

Módulo `core:crypto` con AES-GCM, HKDF, PBKDF2, VaultKeyWrapper. 18 pruebas unitarias en verde.

### 2026-12-13 — Fase 2 completada (código)

Criptaografía integrada con base de datos SQLCipher, Android Keystore con biometría, pantalla de desbloqueo en Compose, `FLAG_SECURE`, bloqueo al salir y por inactividad.

## Fases

| Fase | Estado |
|---|---|
| 0. Entorno y “Hola mundo” | Terminada |
| 1. Criptografía y base de datos | Terminada |
| 2. Contraseña maestra, biometría y bloqueo | Completada (código) |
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

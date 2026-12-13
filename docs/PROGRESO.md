# PROGRESO — Atomic Pass

Estado actualizado para retomar el proyecto en otra sesión.

Última actualización: 2026-12-13.

## Estado general

- Plan aprobado por el usuario.
- Fase 0 en curso.
- Estructura mínima de proyecto Android creada.
- Compilación, pruebas unitarias y lint en verde.
- APK debug generado y verificado sin permiso `INTERNET`.
- Pendiente: instalar y abrir la app en el teléfono, y commit final de la fase 0.

## Fase actual

**Fase 1 — Criptografía y base de datos.**

## Estado de la fase 0

**Terminada y confirmada.**
- APK instalado y abierto en el Samsung Galaxy A26.
- Pantalla “Atomic Pass — Entorno verificado” visible en el celular.
- Sin permiso `INTERNET`.
- Commit final de la fase 0 hecho.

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
- `adb` detectó el teléfono al inicio de la fase 0, pero se desconectó antes de instalar el APK.

## Versiones verificadas en documentación oficial

Verificado el 2026-12-13:

- Android Gradle Plugin estable: `9.5.3`.
- Kotlin Gradle Plugin: `2.5.0`.
- Compose BOM: `2026.12.00`.
- Material 3: `1.5.0`.
- Activity Compose: `1.13.0`.
- Navigation Compose: `2.10.2`.
- AndroidX Hilt: `1.4.0`.
- Room: `2.8.5`.
- SQLCipher para Android: `4.21.0`, Community.
- AndroidX Biometric: `1.4.0`.
- Bouncy Castle: `1.87`.
- CameraX: `1.7.0`.
- WorkManager: `2.12.0`.

## Estado de compilación y seguridad

- `assembleDebug`: correcto.
- `testDebugUnitTest`: correcto.
- `lintDebug`: correcto.
- APK debug generado.
- Permisos del APK debug:
  - sin `INTERNET`;
  - solo aparece el permiso interno generado por AndroidX para receptores dinámicos no exportados.
- `allowBackup=false`.
- Reglas de extracción de datos añadidas para bloquear copia en la nube y transferencia entre dispositivos.

## Pendientes de la fase 0

1. Conectar el teléfono al PC.
2. Si aparece el aviso de depuración USB, autorizarlo.
3. Si Samsung “Bloqueador automático” bloquea la conexión USB, activar temporalmente la excepción necesaria y volver a activar la protección.
4. Instalar `app/build/outputs/apk/debug/app-debug.apk`.
5. Abrir la app y verificar la pantalla.
6. Confirmar la fase 0.

## Historial

### 2026-12-13 — Documentación base

Hecho:

- Leído y aprobado el plan.
- Creados:
  - `AGENTS.md`;
  - `docs/PLAN.md`;
  - `docs/SEGURIDAD.md`;
  - `docs/PROGRESO.md`.

### 2026-12-13 — Fase 0 terminada

Hecho:

- Verificado entorno: Android Studio, JBR (OpenJDK 25), SDK, `adb`, Gradle 9.6.0.
- Creada estructura mínima con Compose, Material 3, tema claro/oscuro.
- Adaptado a AGP 9.5.3: Kotlin integrado de AGP, sin `kotlin-android`.
- `compileSdk = 37`, `compileSdkMinor = 1`, `targetSdk = 36`, `minSdk = 34`.
- `allowBackup=false` y reglas de extracción de datos para bloquear copia en la nube y D2D.
- `assembleDebug`, `testDebugUnitTest`, `lintDebug` en verde.
- APK debug instalado y abierto en Samsung Galaxy A26 (Android 16).
- Sin permiso `INTERNET`.
- Commit de la fase 0 hecho.

### 2026-12-13 — Fase 1 terminada

Hecho:

- Creado módulo `core:crypto` (Kotlin puro, sin dependencia de Android).
- Implementado `AesGcm`: AES-256-GCM con nonce aleatorio de 96 bits, etiqueta de 128 bits y AAD vinculado a id/versión.
- Implementado `Hkdf`: HKDF-SHA-256 con separación de dominios mediante etiquetas (info).
- Implementado `Kdf`: PBKDF2WithHmacSHA256 del JDK (210,000 iteraciones, sal aleatoria, borrado de CharArray).
  - Nota: objetivo final es Argon2id; PBKDF2 es el paso intermedio funcional por compatibilidad con Bouncy Castle 1.87.
- Implementado `VaultKeyWrapper`: envoltura de clave de bóveda con PBKDF2 + HKDF + AES-GCM, formato versionado.
- Pruebas unitarias (18): cifrado/descifrado, nonce aleatorio, clave incorrecta, texto manipulado, AAD incorrecto, texto vacío, misma entrada = misma clave, sal diferente = clave diferente, contraseña diferente = clave diferente, longitud de salida, longitud de sal, borrado de contraseña, round-trip de envoltura, contraseña incorrecta, contenido manipulado, versión desconocida.
- Todas las pruebas de `core:crypto` en verde.
- `app` compila, pruebas y lint en verde.
- APK debug sin `INTERNET`.

Pendiente:

- Fase 2: contraseña maestra, biometría con `BiometricPrompt` + `CryptoObject`, Android Keystore, bloqueo al salir.

## Fases

| Fase | Estado |
|---|---|
| 0. Entorno y “Hola mundo” | Terminada |
| 1. Criptografía y base de datos | Terminada |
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

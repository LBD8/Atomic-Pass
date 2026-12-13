# AGENTS.md — Atomic Pass

Este archivo define las reglas obligatorias para cualquier agente, asistente o persona que trabaje en este proyecto. Su objetivo es evitar decisiones improvisadas que reduzcan la seguridad.

## 1. Contexto

- App Android personal y offline: **Atomic Pass**.
- Objetivo: gestor de contraseñas y códigos TOTP sin backend, sin cuentas y sin telemetría.
- Usuario final y aprobador del plan: el dueño del proyecto.
- Entorno de desarrollo: CachyOS con Android Studio, SDK y `adb` ya instalados, salvo que `docs/PROGRESO.md` indique lo contrario.
- Dispositivo de pruebas: Samsung Galaxy A26 5G con Android 16.
- Idioma de la app: español, con todos los textos en recursos.
- Documentación viva:
  - `docs/PLAN.md`: alcance, fases y criterios de aceptación.
  - `docs/SEGURIDAD.md`: modelo criptográfico y modelo de amenazas.
  - `docs/PROGRESO.md`: estado exacto para retomar el trabajo en otra sesión.

## 2. Reglas no negociables

1. **Un máximo de una fase a la vez.** No se empieza la fase siguiente sin:
   - compilación correcta;
   - pruebas en verde;
   - instrucciones para probar la fase en el teléfono;
   - confirmación explícita del usuario.
2. **No se escribe código fuera del alcance de la fase actual.** Puede prepararse la estructura mínima, pero no implementar funciones futuras.
3. **Nunca pedir ni aceptar contraseñas, semillas TOTP ni secretos reales.** Todas las pruebas usan datos ficticios.
4. **No desactivar pruebas, lint, `FLAG_SECURE`, validaciones criptográficas ni comprobaciones de seguridad** solo para que compile. Si hay un fallo, buscar la causa y corregirla.
5. **No usar `sudo`, borrar archivos ni eliminar datos del usuario sin pedir permiso primero.**
6. **La app no debe declarar `android.permission.INTERNET`**, ni directa ni indirectamente. Se verifica en cada fase con el manifiesto fusionado o el APK final.
7. **Sin analíticas, crash reporting, publicidad ni componentes que se comuniquen con la red.** Las librerías se eligen para operar offline.
8. **No registrar secretos en logs.** No registrar contraseñas, claves, contenido de campos, URIs `otpauth://`, QR, respaldos ni errores con contenido sensible.
9. **No usar librerías obsoletas ni APIs de memoria.** Antes de fijar o subir una versión, consultar la documentación oficial.
10. **No usar versiones alpha, beta ni RC** salvo decisión explícita y documentada del usuario.
11. **No introducir criptografía propia.** Usar primitivas estándar y librerías mantenidas.
12. **No mover secretos a String innecesariamente.** Preferir `ByteArray` o `CharArray` y limpiarlos al terminar. Se acepta la limitación de que algunos componentes de Android usan `String` internamente.
13. **Todo texto visible va en recursos**, no hardcodeado.
14. **Cada commit debe dejar el proyecto compilable.**

## 3. Decisiones fijas aprobadas

- Nombre de la app: **Atomic Pass**.
- Dirección visual aprobada: **Atómica**.
  - Base oscura grafito.
  - Acentos cian y violeta.
  - Tarjetas limpias, jerarquía clara y transiciones sobrias.
  - Tema claro y oscuro.
  - Color dinámico Material You opcional, con paleta propia alternativa.
- Exportaciones cifradas manuales: **contraseña independiente**, distinta de la maestra.
- Arquitectura: MVVM por capas, Kotlin, Jetpack Compose, Material 3, Hilt, corrutinas y Flow.
- Base de datos: Room sobre SQLCipher.
- `minSdk 34`, `targetSdk 36`.
- Repositorio Git local. No publicar ni crear remotos sin permiso.
- Bloqueo al salir de la app: **inmediato por defecto**, configurable después.
- Portapapeles: marcado como sensible y borrado diferido, por defecto 30 segundos.
- Respaldo automático: conservar por defecto 5 versiones.
- Coincidencia web en autocompletado: dominio exacto por defecto; subdominios solo si el usuario los autoriza para esa entrada.

## 4. Arquitectura prevista

```text
UI Compose
   ↓
ViewModel + StateFlow
   ↓
Casos de uso y modelos de dominio
   ↓
Repositorios
   ↓
Room + SQLCipher / SAF / Android Keystore / archivos cifrados
```

Módulos previstos:

- `core:crypto`: módulo Kotlin puro con formatos versionados, Argon2id, HKDF, AES-GCM, envoltura de claves y TOTP.
- `app`: módulo Android con Compose, ViewModels, repositorios, Room, biometría, SAF, autocompletado y flujos de usuario.

Principios:

- La capa de dominio no conoce Compose ni tipos Android.
- Los ViewModels exponen estado inmutable y eventos claros.
- Los secretos viven en memoria el menor tiempo posible.
- Al bloquear la bóveda:
  - se cierra la base de datos;
  - se borran referencias y buffers con claves o secretos;
  - la app vuelve al estado bloqueado;
  - un proceso terminado siempre reinicia bloqueado.
- Ningún secreto va en argumentos de navegación, `SavedStateHandle`, preferencias ni logs.
- Las preferencias no secretas usan DataStore.
- Toda operación de escritura relevante es transaccional y deja el estado consistente si falla.

## 5. Matriz técnica de referencia

Versiones verificadas en documentación oficial el 2026-12-13. Antes de fijarlas en el proyecto, revalidar compatibilidad conjunta.

| Área | Selección inicial |
|---|---|
| Interfaz | Compose BOM `2026.12.00`, Material 3 `1.5.0` |
| Navegación | Navigation Compose `2.10.2` |
| Inyección | Hilt / integración AndroidX Hilt `1.4.0`; coordinar versión principal en fase 0 |
| Base de datos | Room `2.8.5` |
| Cifrado de BD | SQLCipher para Android `4.21.0`, Community, repositorio moderno mantenido |
| Biometría | AndroidX Biometric `1.4.0` |
| Argon2id | Bouncy Castle `1.87`, API ligera |
| Cámara | CameraX `1.7.0` |
| QR | ZXing empaquetado en la app, sin servicios online |
| Serialización | Kotlin Serialization |
| CSV | Apache Commons CSV, versión estable verificada en fase 7 |
| Migración de Google Authenticator | Protobuf Lite, validado en fase 7 |
| Ajustes no secretos | DataStore Preferences |
| Pruebas | JUnit, AndroidX Test, Compose UI Test, coroutines-test, Turbine |
| Rendimiento | Baseline Profile y Macrobenchmark en fase 9 |

Notas:

- No usar el proveedor JCE de Bouncy Castle ni reemplazar proveedores del sistema.
- No usar librerías que requieran descarga dinámica ni servicios de red.
- Comprobar siempre el manifiesto fusionado: una dependencia puede añadir permisos indeseados.

## 6. Comandos base

Estos comandos se ejecutan desde la raíz del proyecto una vez exista el wrapper de Gradle. En fase 0 se verificarán y ajustarán.

```bash
# Verificar herramienta de compilación
./gradlew --version

# Compilar debug
./gradlew assembleDebug

# Pruebas unitarias
./gradlew testDebugUnitTest

# Pruebas instrumentadas en el teléfono o emulador
./gradlew connectedDebugAndroidTest

# Lint
./gradlew lintDebug

# Compilación completa de verificación
./gradlew clean assembleDebug testDebugUnitTest lintDebug

# Ver dispositivos conectados
adb devices

# Instalar debug en el teléfono
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Inspeccionar permisos del APK con build-tools instalados
# Ajustar la ruta de build-tools a la versión usada en fase 0.
$ANDROID_HOME/build-tools/<version>/aapt2 dump permissions \
  app/build/outputs/apk/debug/app-debug.apk
```

Comandos de Git:

```bash
git status
git diff
git add <archivos>
git commit
```

Convención de commits:

```text
fase(N): acción breve

- detalle opcional
```

Ejemplos:

```text
fase(0): preparar entorno y verificar hola mundo
fase(1): añadir pruebas de formato de clave y AES-GCM
```

## 7. Flujo por fase

Cada fase sigue este ciclo:

1. Leer el estado actual en `docs/PROGRESO.md`.
2. Revalidar versiones o APIs nuevas si se van a usar.
3. Diseñar el trabajo concreto de la fase.
4. Implementar el mínimo necesario.
5. Añadir o actualizar pruebas.
6. Ejecutar compilación, pruebas y lint.
7. Verificar el manifiesto fusionado.
8. Actualizar `docs/PROGRESO.md`.
9. Hacer commit.
10. Dar instrucciones concretas para probar la fase en el teléfono.
11. Esperar confirmación del usuario.

## 8. Criterios para considerar terminada una fase

Una fase no está terminada si falta alguno de estos puntos:

- Compilación sin errores.
- Pruebas nuevas y existentes en verde.
- Lint sin errores bloqueantes.
- Manejo de errores visible y razonable.
- Sin secretos en logs ni texto plano inesperado.
- Sin permiso `INTERNET`.
- Sin analíticas ni componentes de red innecesarios.
- Interfaz usable en tema claro y oscuro.
- Accesibilidad básica: labels, contraste, tamaño táctil y TalkBack razonable.
- Probada en el dispositivo.
- Commit hecho.
- `docs/PROGRESO.md` actualizado.

## 9. Manejo de errores

Si algo falla:

1. Copiar el error real completo.
2. Identificar la línea o dependencia implicada.
3. Explicar la causa en lenguaje simple.
4. Proponer la corrección más segura.
5. Aplicarla sin desactivar protecciones.
6. Añadir una prueba o comprobación que evite la regresión.

Si un error exige cambiar una decisión del plan, detenerse, explicar las opciones y pedir decisión al usuario.

## 10. Seguridad antes de comodidad

Ante cualquier conflicto entre comodidad y seguridad:

- Detenerse.
- Explicar las dos opciones y su riesgo.
- Dejar que el usuario decida.
- Documentar la decisión en `docs/PROGRESO.md` o `docs/SEGURIDAD.md`.

Ejemplos típicos:

- Tiempo de bloqueo más largo frente a mayor ventana de exposición.
- Coincidencia más flexible en autocompletado frente a riesgo de phishing.
- Exportar sin cifrar frente a riesgo de fuga.
- Conservar más respaldos frente a más copias en disco.

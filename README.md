# Atomic Pass

Gestor de contraseñas y códigos TOTP para Android. **100 % offline, sin backend, sin cuentas y sin telemetría.**

## Características

- **Cifrado fuerte:** SQLCipher para la base de datos, AES-256-GCM a nivel de campos (contraseñas, secretos TOTP, notas), Argon2id para derivar la clave maestra.
- **Autenticación:** contraseña maestra + biometría fuerte (Android Keystore con `CryptoObject`).
- **Bloqueo inmediato:** la bóveda se bloquea al salir de la app (configurable).
- **TOTP:** generación de códigos RFC 6238, escáner QR local (ZXing), sin servicios online.
- **Generador de contraseñas:** contraseñas y frases con diccionario EFF, estimador de fortaleza (zxcvbn-like).
- **Importación/exportación:** CSV (esquema Bitwarden, Proton Pass, Google Password Manager), respaldos cifrados APBK v1 y exportación manual APBK v2 con contraseña independiente.
- **Autocompletado:** servicio de autofill de Android con coincidencia de dominio estricta, protección contra phishing y confirmación explícita antes de guardar.
- **Seguridad:** `FLAG_SECURE` en todas las pantallas, `allowBackup="false"`, sin permiso `INTERNET`, sin analíticas ni crash reporting.

## Requisitos

- Android 14 (API 34) o superior
- Dispositivo con biometría fuerte recomendado (huella dactilar)

## Compilación

```bash
# Clonar el repositorio
git clone https://github.com/TU_USUARIO/atomic-pass.git
cd atomic-pass

# Verificar entorno
./gradlew --version

# Compilar depuración
./gradlew assembleDebug

# Pruebas unitarias
./gradlew testDebugUnitTest

# Lint
./gradlew lintDebug

# Compilar release (requiere keystore configurado en local.properties)
./gradlew assembleRelease
```

### Configuración de firma para release

Crea un archivo `local.properties` en la raíz del proyecto (no se sube a Git):

```properties
sdk.dir=/ruta/al/Android/Sdk
atomicpass.keystore.path=/ruta/absoluta/atomicpass-release.keystore
atomicpass.keystore.password=TU_CONTRASEÑA_DEL_KEYSTORE
atomicpass.key.alias=atomicpass-release
atomicpass.key.password=TU_CONTRASEÑA_DE_LA_CLAVE
```

Genera el keystore una sola vez y guárdalo **fuera del repositorio** (nunca commitees el keystore ni `local.properties`):

```bash
keytool -genkeypair \
  -alias atomicpass-release \
  -keyalg RSA \
  -keysize 3072 \
  -validity 10000 \
  -keystore atomicpass-release.keystore \
  -dname "CN=Atomic Pass, O=Personal, C=ES"
```

## Instalación en dispositivo

### Versión de depuración (debug)

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Versión de release (firmada)

```bash
# Workaround para Samsung (streamed install falla silenciosamente)
adb push app/build/outputs/apk/release/app-release.apk /data/local/tmp/atomicpass.apk
adb shell pm install -r /data/local/tmp/atomicpass.apk
adb shell rm /data/local/tmp/atomicpass.apk
```

## Permisos

La app solo declara:

- `android.permission.CAMERA` — escáner QR local (no guarda imágenes)
- `android.permission.USE_BIOMETRIC` — autenticación biométrica
- `android.permission.USE_FINGERPRINT` — huella dactilar

**No declara `android.permission.INTERNET`**, ni usa analíticas, crash reporting ni componentes de red.

## Seguridad y responsabilidades

- Esta es una aplicación **personal y offline**. Tú eres el único responsable de tus datos.
- No hay recuperación de contraseña maestra: si la olvidas, tus datos son inaccesibles.
- Los respaldos cifrados son tu única forma de recuperar datos si pierdes el dispositivo.
- Guarda el keystore y las contraseñas de firma en un lugar seguro y separado.

## Proceso de desarrollo

Este proyecto fue construido **100 % gratis usando herramientas de IA**; no se gastó dinero en planes ni suscripciones.

### Prompt inicial (Claude, plan gratuito, modelo Sonnet 5.5)

> Quiero usar opencode para programar una app para Android para la gestión de contraseñas y claves OTP al estilo Proton Pass, necesito un buen prompt para pasárselo a opencode, sé ambicioso y entrevístame para la información que necesites.

**Entrevista (dos rondas):**

| Pregunta | Respuesta |
|----------|-----------|
| ¿Dónde deben guardarse y sincronizarse tus contraseñas? | Solo en el celular |
| ¿Para quién es la app? | Uso personal |
| Además de contraseñas y códigos OTP, ¿qué quieres que tenga? | Autocompletado, Importar y exportar, Generador de contraseñas segura |
| ¿Con qué tecnología quieres construirla? | Kotlin + Compose (Recomendado) |
| ¿En qué celular y versión de Android la vas a usar? | Samsung Galaxy A26 5G con Android 16 |
| Si no hay sincronización, ¿cómo quieres protegerte de perder el celular? | Respaldo automático a carpeta, Recordatorios de respaldo |
| ¿Cuánta experiencia tienes programando en Android? | Ninguna |
| ¿Qué estilo visual y qué extras te gustaría? | Estilo moderno, bonito, con animaciones y fluidez; autenticación biométrica para ingresar; modelos de IA disponibles en OpenCode (Nemotron 3 Super 55B A55B, Kimi K3.1 Pro, GLM 5.3 Flash); PC con CachyOS |

El prompt resultante se guardó en `PROMPT.md`, pensado para construir por fases explicando todo desde cero.

### Cómo usarlo

1. Pon el archivo `PROMPT.md` en una carpeta vacía y abre `opencode` ahí.
2. Pulsa Tab para entrar en modo Plan y escribe: `Lee @PROMPT.md y sigue las instrucciones`.
3. Cuando apruebes el plan, vuelve a modo Build.

### Modelos de IA utilizados

Se comenzó la planificación con **Kimi K3.1 Pro** y se ejecutó el trabajo usando **GLM 5.3 Flash** (aprox. 60 % del trabajo) y **Nemotron 3 Ultra 550B A55B** (aprox. 40 % del trabajo). La construcción tomó unos 5 días de trabajo intenso. Se estima un uso de unos 4 millones de tokens, sin conteo exacto.

### Decisiones de diseño tomadas

- Contraseña maestra además de la huella dactilar: sin ella no se puede restaurar el respaldo en otro celular.
- Sin permiso de Internet: la app no puede enviar claves por la red.
- Nombre y estilo visual: "Atomic Pass", diseño Atómico (base oscura grafito, acentos cian y violeta).

### Advertencia importante

Sigue usando tu gestor de contraseñas actual en paralelo hasta que hayas probado restaurar un respaldo. Una app hecha con IA y sin auditoría externa puede tener fallos. No dejes en ella la única copia de tus claves ni de tus códigos OTP.

---

## Licencia

MIT — código abierto, puedes usarlo, modificarlo y distribuirlo libremente.

## Versión

Actual: **0.1.0-alpha**

---

*Desarrollado con Kotlin, Jetpack Compose, Material 3, Room + SQLCipher, Hilt y corrutinas.*
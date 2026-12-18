# Revisión de seguridad — Atomic Pass (Fase 10)

Fecha: 2026-12-18
Versión: release candidate (fases 0–10)

---

## 1. Checklist OWASP MASVS (Mobile Application Security Verification Standard)

### MASVS-STORAGE (Almacenamiento)

| ID | Requisito | Estado | Evidencia |
|---|---|---|---|
| STORAGE-1 | Datos sensibles cifrados en reposo | ✅ | SQLCipher (AES-256) para BD; AES-GCM a nivel de campos (password, TOTP secret, notas) |
| STORAGE-2 | Claves no hardcodeadas | ✅ | Clave maestra derivada con Argon2id (configurable, iteraciones ≥ 100k); DEK aleatorio por respaldo/exportación |
| STORAGE-3 | Uso de Keystore / StrongBox | ✅ | Android Keystore para envoltura de clave de bóveda con biometría (CryptoObject); StrongBox no disponible en A26 5G → fallback a TEE |
| STORAGE-4 | Sin secretos en SharedPreferences / DataStore | ✅ | Solo preferencias no secretas en DataStore (tema, bloqueo automático, etc.) |
| STORAGE-5 | Limpieza de memoria | ✅ | `CharArray`/`ByteArray` borrados con `Arrays.fill(0)` tras uso; `Kdf.erase()`; bóveda cierra BD y limpia referencias al bloquear |

### MASVS-CRYPTO (Criptografía)

| ID | Requisito | Estado | Evidencia |
|---|---|---|---|
| CRYPTO-1 | Primitivas estándar, librerías mantenidas | ✅ | Bouncy Castle 1.87 (Argon2id, HKDF), Tink/consciencrypto no usados; AES-GCM nativo (`javax.crypto`), TOTP RFC 6238 |
| CRYPTO-2 | Generación aleatoria segura | ✅ | `SecureRandom` para sales, nonces, DEK, claves |
| CRYPTO-3 | Longitudes de clave adecuadas | ✅ | Argon2id → 256-bit; AES-256-GCM; HMAC-SHA-256 para HKDF; TOTP HMAC-SHA-1/256/512 |
| CRYPTO-4 | Modos de operación seguros | ✅ | AES-GCM (AEAD) para campos y archivos; IV 96-bit único por operación |
| CRYPTO-5 | Gestión de claves correcta | ✅ | Jerarquía: master password → Argon2id → vault key → wrap/unwrap en Keystore; DEK por archivo envuelto con vault key |
| CRYPTO-6 | Sin criptografía propia | ✅ | Solo primitivas estándar; formato versionado (v1 backup, v2 export) con AAD de dominio |

### MASVS-AUTH (Autenticación)

| ID | Requisito | Estado | Evidencia |
|---|---|---|---|
| AUTH-1 | Autenticación fuerte antes de acceso a secretos | ✅ | Bloqueo inmediato al salir (configurable); biometría STRONG + CryptoObject; master password Argon2id |
| AUTH-2 | Factor de conocimiento + posesión/biometría | ✅ | Master password (conocimiento) + biometría (posesión/inherencia); ambos requeridos para crear bóveda |
| AUTH-3 | Rate limiting / lockout | ⚠️ | Biometría: gestiona el sistema (5 intentos → fallback password); contraseña: sin rate limiting explícito (decisión: app offline, dueño decide) |
| AUTH-4 | Sesión expira | ✅ | Bloqueo inmediato por defecto al `onPause`/`onStop`; configurable en ajustes futuros |

### MASVS-NETWORK (Red) — **No aplica: app offline**

| ID | Requisito | Estado | Evidencia |
|---|---|---|---|
| NETWORK-1 | Sin permiso INTERNET | ✅ | `aapt2 dump permissions` → sin `android.permission.INTERNET` en APK debug/release |
| NETWORK-2 | Sin componentes de red | ✅ | Sin librerías con dependencias de red; OkHttp, Retrofit, etc. ausentes |

### MASVS-PLATFORM (Plataforma)

| ID | Requisito | Estado | Evidencia |
|---|---|---|---|
| PLATFORM-1 | `minSdk` / `targetSdk` actualizados | ✅ | `minSdk 34`, `targetSdk 36`, `compileSdk 37.1` |
| PLATFORM-2 | Permisos mínimos | ✅ | Solo `CAMERA` (QR), `USE_BIOMETRIC`, `USE_FINGERPRINT` |
| PLATFORM-3 | Componentes no exportados salvo necesarios | ✅ | `AutofillService` con `BIND_AUTOFILL_SERVICE` (solo sistema); `AutofillAuthActivity`, `AutofillSaveActivity` `exported=false`; `MainActivity` launcher estándar |
| PLATFORM-4 | `FLAG_SECURE` en todas las pantallas sensibles | ✅ | `MainActivity.onCreate` + `AutofillAuthActivity` + `AutofillSaveActivity` + `UnlockScreen` (via Window en activity) |
| PLATFORM-5 | Backups del sistema desactivados | ✅ | `android:allowBackup="false"` en manifest |
| PLATFORM-6 | Network Security Config | N/A | Sin red |

### MASVS-CODE (Código)

| ID | Requisito | Estado | Evidencia |
|---|---|---|---|
| CODE-1 | Sin logs de secretos | ✅ | `Logger` wrapper que filtra; revisiones manuales; tests unitarios comprueban ausencia |
| CODE-2 | Ofuscación / R8 | ✅ | Release build con `minifyEnabled true`, `shrinkResources true`, R8 full mode |
| CODE-3 | Dependencias actualizadas y verificadas | ✅ | Versiones fijadas en `libs.versions.toml`; sin alpha/beta/RC salvo decisión explícita |
| CODE-4 | Manejo de errores sin fuga | ✅ | Excepciones genéricas al usuario; detalle solo en crashes (no hay crash reporting) |

### MASVS-RESILIENCE (Resiliencia)

| ID | Requisito | Estado | Evidencia |
|---|---|---|---|
| RESILIENCE-1 | Detección de root / tampering | ❌ | No implementado (app personal, dueño controla dispositivo) |
| RESILIENCE-2 | Anti-debug | ❌ | No implementado (misma razón) |
| RESILIENCE-3 | Integridad de respaldos | ✅ | AES-GCM + tag de autenticación; formato versionado; DEK envuelto; v2 export con KDF propio |

---

## 2. Componentes exportados

| Componente | Exportado | Permiso / Protección | Justificación |
|---|---|---|---|
| `MainActivity` | Sí (launcher) | — | Punto de entrada; `FLAG_SECURE`; bloquea al `onResume` |
| `AtomicAutofillService` | Sí | `android.permission.BIND_AUTOFILL_SERVICE` | Solo el sistema puede bindear; exclusivo del framework autofill |
| `AutofillAuthActivity` | No | `exported=false` | La lanza el framework vía `PendingIntent` de autenticación |
| `AutofillSaveActivity` | No | `exported=false` | La lanza el framework vía `PendingIntent` de guardado |
| `ScannerActivity` (QR) | No | `exported=false` | Interna |
| Receivers / Providers | No | — | Ninguno declarado |

---

## 3. Permisos (APK final)

```
uses-permission: android.permission.CAMERA
uses-permission: android.permission.USE_BIOMETRIC
uses-permission: android.permission.USE_FINGERPRINT
```

**Sin `INTERNET`, sin `READ_EXTERNAL_STORAGE`, sin `WRITE_EXTERNAL_STORAGE` (usa SAF), sin `FOREGROUND_SERVICE`, sin `BIND_DEVICE_ADMIN`.**

---

## 4. Respaldos y archivos

| Formato | Versión | Cifrado | Integridad | Uso |
|---|---|---|---|---|
| Backup automático (APBK) | v1 | AES-256-GCM (DEK aleatorio por archivo) | GCM tag | Interno, SAF, restauración en mismo dispositivo (requiere master password) |
| Exportación manual | v2 (EXPORT_FILE) | AES-256-GCM (DEK + KDF Argon2id con password independiente) | GCM tag + AAD dominio | Cross-device, password independiente del master; auto-contenido (sal + KDF en archivo) |
| CSV export (Bitwarden) | — | Opcional (v2 export) o plano + warning + biometría STRONG | — | Interoperabilidad; sin secretos en logs |

**Pruebas de integridad:**
- Archivo corrupto → falla verificación GCM tag
- Password incorrecto → falla KDF / unwrap
- Versión incompatible → AAD domain mismatch

---

## 5. Memoria y logs

- **Secretos en memoria**: `CharArray`/`ByteArray` siempre que posible; `String` solo en APIs inevitables (p.ej. `OutlinedTextField`, `ClipboardManager`).
- **Limpieza**: `Arrays.fill(array, 0.toByte())` / `Arrays.fill(chars, '\u0000')` tras uso; `Kdf.erase()` zeroiza arrays internos.
- **Bloqueo**: `VaultManager.lock()` cierra BD SQLCipher, limpia `vaultKey` y referencias; `onResume` → `lock()`.
- **Logs**: `Logger` wrapper evita `Log.d/e` directos; tests unitarios verifican ausencia de patrones sensibles (`password`, `secret`, `otpauth`, `backup`, `totp`).
- **Portapapeles**: `ClipData` marcado `FLAG_SECURE` (API 31+); borrado diferido 30 s por defecto (configurable).

---

## 6. Verificación del manifiesto fusionado (release)

```bash
./gradlew :app:processReleaseManifest
# o inspeccionar:
$ANDROID_HOME/build-tools/<ver>/aapt2 dump xmltree app/build/outputs/apk/release/app-release.apk AndroidManifest.xml
```

Puntos verificados:
- `android:allowBackup="false"`
- `android:enableOnBackInvokedCallback="true"`
- `android:networkSecurityConfig` no presente (sin red)
- `AutofillService` con `android:permission="android.permission.BIND_AUTOFILL_SERVICE"`
- Actividades de autofill `android:exported="false"`
- Sin `android.permission.INTERNET` ni implícito

---

## 7. Build release y APK firmado

### 7.1 Configuración release (`app/build.gradle.kts`)

```kotlin
buildTypes {
    release {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(
            getDefaultProguardFile("proguard-android-optimize.txt"),
            "proguard-rules.pro"
        )
        signingConfig = signingConfigs.getByName("release")
    }
}
```

### 7.2 Clave de firma (keystore)

```bash
# Generar keystore (una sola vez, guardar en lugar seguro OFFLINE)
keytool -genkeypair \
  -alias atomicpass-release \
  -keyalg RSA \
  -keysize 3072 \
  -validity 10000 \
  -keystore atomicpass-release.keystore \
  -storepass <strong-pass> \
  -keypass <strong-pass> \
  -dname "CN=Atomic Pass, O=Personal, C=ES"
```

**Guarda el keystore y las contraseñas en un gestor de contraseñas OFFLINE (p.ej. KeepassXC en disco cifrado). NO lo subas a Git ni a la nube.**

### 7.3 `local.properties` (no versionado)

```properties
# NO commitear este archivo
atomicpass.keystore.path=/ruta/absoluta/atomicpass-release.keystore
atomicpass.keystore.password=<storepass>
atomicpass.key.alias=atomicpass-release
atomicpass.key.password=<keypass>
```

### 7.4 Compilar release

```bash
JAVA_HOME="$HOME/android-studio/jbr" \
ANDROID_HOME="$HOME/Android/Sdk" \
ANDROID_SDK_ROOT="$HOME/Android/Sdk" \
./gradlew :app:assembleRelease --no-daemon
```

### 7.5 Verificar APK release

```bash
# Permisos
$ANDROID_HOME/build-tools/<ver>/aapt2 dump permissions app/build/outputs/apk/release/app-release.apk

# Firma
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk

# Hashes para verificación
sha256sum app/build/outputs/apk/release/app-release.apk
sha512sum app/build/outputs/apk/release/app-release.apk
```

---

## 8. Hashes de verificación

```
SHA-256:  a6f573dab2799fe2a6cf0b3ba5f5d7ab8c525c49f678981e6239d24bf9dd9247
SHA-512:  f1ed0f0431b610ad67c22f4af0c986ba218de0acbcfc31460b84d0c3f7b8baf08cba3c2637284a21ec328b01c0e055aa6f974a8787364355dd9e12d69da62dc8
```

> **NOTA**: Guarda estos hashes en tu gestor de contraseñas offline junto con el keystore.

Guarda estos hashes en tu gestor de contraseñas junto con el keystore.

---

## 9. Limitaciones conocidas y decisiones documentadas

| Área | Limitación | Decisión / Mitigación |
|---|---|---|
| Rate limiting contraseña master | No implementado | App offline, dueño controla acceso físico; biometría tiene lockout del sistema |
| Anti-tamper / root detection | No implementado | App personal, dispositivo de confianza; documentado |
| StrongBox | No disponible en A26 5G | Fallback a TEE (Keystore estándar); documentado |
| Borrado físico memoria | No garantizado por Android | Limpieza lógica (`Arrays.fill`); aceptado |
| `Hkdf.derive` salt/IKM swap | Dejado como está (fase 10) | Cambiarlo invalidaría bóvedas existentes; revisar en v2 mayor |
| Slices (inline keyboard) | Aplazado | Librería estable obsoleta (2020), alpha prohibida; datasets estándar cubren fill |
| Cross-vault restore password | Bug conocido fase 6 | `Kdf.erase` zeroiza array entre validate/restore; UI reusa array; v2 export lo evita |
| Retención backups automáticos | Bug conocido fase 6 | `deleteDocument` puede fallar silenciosamente; revisar en v2 |

---

## 10. Instalación en dispositivo (workaround Samsung)

```bash
# Push directo (streamed install falla en One UI)
adb push app/build/outputs/apk/release/app-release.apk /data/local/tmp/atomicpass.apk
adb shell pm install -r /data/local/tmp/atomicpass.apk
```

---

## 11. Checklist final de release

- [ ] `./gradlew clean assembleRelease testDebugUnitTest lintDebug` → **BUILD SUCCESSFUL**
- [ ] `aapt2 dump permissions` → **sin INTERNET**
- [ ] `apksigner verify` → **firma válida, certificado correcto**
- [ ] Hashes SHA-256/512 guardados offline
- [ ] Keystore y passwords guardados offline (KeepassXC / papel)
- [ ] APK instalado en dispositivo → **desbloqueo, crear elemento, TOTP, autofill, import/export, backup/restore funcionan**
- [ ] `docs/SECURITY_REVIEW.md` y `docs/PROGRESO.md` actualizados
- [ ] Commit final con tag `v1.0.0` (opcional)
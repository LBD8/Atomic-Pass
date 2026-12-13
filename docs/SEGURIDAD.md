# SEGURIDAD — Atomic Pass

Documento de referencia criptográfica y de modelo de amenazas.

Última revisión: 2026-12-13.

## 1. Principios

1. **Seguridad antes que estética o comodidad.**
2. **No inventar criptografía.** Solo primitivas estándar y librerías mantenidas.
3. **Cifrado autenticado por defecto.** Si un dato puede haber sido alterado, se rechaza.
4. **Menor exposición posible.** Menos permisos, menos superficie, menos tiempo en memoria.
5. **Fallos cerrados.** Si no se puede verificar el origen o la integridad, no se revela el secreto.
6. **El usuario es la última autoridad**, pero las decisiones de riesgo se explican antes de aplicarse.

## 2. Superficie de la app

Atomic Pass es una app local:

- sin backend;
- sin cuentas;
- sin sincronización propia;
- sin analíticas;
- sin reportes de fallos externos;
- sin permiso `INTERNET`.

Puede usar:

- cámara para QR;
- SAF para elegir carpetas de respaldo;
- Photo Picker para leer imágenes;
- Android Keystore para proteger claves;
- `AutofillService` para autocompletar en otras apps.

No usará servicios de accesibilidad para autocompletado.

## 3. Modelo criptográfico

### 3.1 Clave de bóveda

Se genera una clave aleatoria de 256 bits con `SecureRandom`:

```text
VK = clave de bóveda
```

`VK` nunca se guarda en claro. Se guarda envuelta de dos maneras:

1. con una clave derivada de la contraseña maestra mediante Argon2id;
2. con una clave de Android Keystore protegida por biometría fuerte.

### 3.2 Derivación interna

A partir de `VK`, se derivan claves separadas con HKDF-SHA-256 y etiquetas de dominio distintas:

```text
DBK = HKDF(VK, info = "atomic-pass/database/v1")
CEK = HKDF(VK, info = "atomic-pass/content/v1")
```

- `DBK`: clave binaria usada por SQLCipher.
- `CEK`: clave para cifrar contenido sensible a nivel de campo.

Separar dominios evita reutilizar la misma clave para usos distintos.

### 3.3 Contraseña maestra y Argon2id

La contraseña maestra:

- no se guarda;
- no se registra;
- no viaja a ningún servidor;
- se usa solo en memoria durante el proceso de derivación o reenvoltura.

Argon2id se usará con:

- sal aleatoria por envoltura;
- parámetros versionados;
- memoria, iteraciones y paralelismo calibrados en el dispositivo;
- salida de 32 bytes;
- validación estricta de parámetros antes de asignar memoria.

La clave derivada envuelve `VK` con AES-256-GCM.

Advertencia obligatoria en la app:

> Si olvidas la contraseña maestra y la biometría deja de funcionar, no hay forma de recuperar la bóveda.

Casos importantes:

- Si se reinstala la app, los datos locales se pierden salvo que exista respaldo.
- Para restaurar en otro teléfono se necesita el archivo de respaldo y la contraseña maestra usada al crearlo.
- Si cambian las huellas, la clave de Keystore se invalida y la contraseña permite reenvolver una nueva clave biométrica.
- Si el usuario todavía puede entrar con biometría, podrá cambiar una contraseña maestra olvidada tras autenticarse recientemente.

### 3.4 Android Keystore y biometría

La clave de Keystore será AES-256-GCM con:

- `setUserAuthenticationRequired(true)`;
- autorización biométrica fuerte por uso;
- `BiometricPrompt` con `CryptoObject`;
- invalidación si cambian las biometrías registradas;
- dispositivo desbloqueado requerido cuando aplique;
- StrongBox si está disponible y funciona;
- alternativa al Keystore hardware normal si StrongBox no existe.

No se usará el PIN del teléfono como sustituto silencioso de la biometría fuerte.

### 3.5 AES-256-GCM

Todo contenido sensible a nivel de campo usará:

- AES-256-GCM;
- nonce aleatorio nuevo de 96 bits por operación;
- etiqueta de autenticación de 128 bits;
- AAD que vincule el texto cifrado con su id, tipo y versión;
- formato versionado.

Si la autenticación falla, el dato se considera corrupto o manipulado y no se muestra.

### 3.6 SQLCipher

Room se apoyará en SQLCipher para cifrar toda la base de datos.

SQLCipher, según su diseño oficial, usa:

- AES-256-CBC por página;
- HMAC-SHA512 por página;
- IV aleatorio por página;
- derivación interna cuando se usa contraseña;
- soporte para clave binaria.

Atomic Pass buscará usar clave binaria derivada de `VK`, no una contraseña directa. Así SQLCipher recibe una clave de alta entropía y la derivación lenta se aplica solo a la contraseña maestra.

La base de datos cifrada protege también:

- tablas;
- índices;
- metadatos consultables;
- archivos journal y WAL, cuando aplique.

### 3.7 Formato versionado

Los contenedores cifrados tendrán versión explícita. Esto permite:

- migrar formatos sin romper datos antiguos;
- rechazar formatos desconocidos;
- mantener compatibilidad con respaldos antiguos;
- actualizar parámetros criptográficos en el futuro.

Un formato desconocido no se abre automáticamente.

### 3.8 Cambio de contraseña maestra

El cambio de contraseña:

1. desbloquea la bóveda;
2. desenvuelve `VK`;
3. crea una nueva envoltura con Argon2id;
4. elimina la envoltura antigua de forma segura a nivel lógico;
5. no recifra todo el contenido si no es necesario;
6. actualiza el formato versionado.

Los respaldos antiguos siguen ligados a la contraseña con la que fueron creados. La app debe advertirlo.

## 4. Respaldo cifrado

### 4.1 Clave de respaldo

Para permitir respaldos automáticos sin guardar la contraseña maestra:

1. Se genera una clave aleatoria de respaldo, `BK`.
2. `BK` se guarda envuelta:
   - con una clave derivada de la contraseña maestra;
   - con la clave de bóveda `VK`.
3. Cada archivo de respaldo usa una clave aleatoria propia.
4. La clave del archivo se envuelve con `BK`.

Resultado:

- La app puede respaldar tras desbloqueo biométrico.
- Otro teléfono puede restaurar con el archivo y la contraseña maestra.
- La contraseña maestra nunca se guarda.
- No se deja clave en claro para procesos en segundo plano.

### 4.2 Reglas del respaldo

- Respaldo después de cada cambio confirmado.
- Carpeta elegida por el usuario con SAF.
- Retención configurable, por defecto 5 versiones.
- Escritura segura antes de declarar éxito.
- Si la bóveda se bloquea antes de completar el respaldo, se marca pendiente y se hace al siguiente desbloqueo.
- Recordatorio si el respaldo falla o está viejo.
- No se toca la bóveda actual antes de validar un respaldo a restaurar.

### 4.3 Restauración

La restauración:

1. valida cabecera, versión y parámetros;
2. verifica límites de Argon2id;
3. deriva la clave con la contraseña maestra;
4. verifica AES-GCM;
5. muestra vista previa;
6. solo entonces reemplaza o importa datos;
7. registra el resultado.

Un archivo corrupto o manipulado se rechaza antes de modificar datos.

## 5. Autocompletado

### 5.1 Reglas de coincidencia

Para evitar phishing:

- Web:
  - dominio exacto por defecto;
  - subdominios solo si el usuario los autoriza para esa entrada;
  - normalización segura de dominios internacionales.
- Apps nativas:
  - paquete exacto;
  - firma exacta de la app.
- Navegadores:
  - paquete y firma del navegador verificados;
  - dominio web exacto.
- Si no hay coincidencia verificable, no se ofrece credencial.

No se autocompleta basándose en:

- nombre de la app;
- icono;
- texto visible;
- apariencia;
- dominio parecido.

### 5.2 Guardar o actualizar

Guardar o actualizar desde autocompletado exige:

- desbloqueo biométrico;
- confirmación explícita del usuario;
- revisión del origen;
- rechazo de orígenes no verificables.

La app no debe guardar contraseñas silenciosamente porque una app maliciosa podría inyectar datos.

## 6. Portapapeles

Reglas:

- Solo copiar tras acción explícita.
- Marcar el clip como sensible con `ClipDescription.EXTRA_IS_SENSITIVE`.
- Excluir de sincronización remota cuando la API lo permita.
- Programar borrado diferido, por defecto 30 segundos.
- Borrar solo si el portapapeles sigue conteniendo el clip copiado por Atomic Pass.
- Borrar también al bloquear la app.

Limitaciones honestas:

- El marcado sensible es una indicación visual, no cifrado.
- Android puede retrasar o impedir tareas en segundo plano.
- Otras apps pueden intentar leer el portapapeles durante la ventana de exposición.
- El borrado automático es best-effort, no garantía absoluta.

## 7. Memoria

Reglas:

- Preferir `ByteArray` o `CharArray` para contraseñas y claves.
- Limpiar buffers cuando ya no se necesiten.
- Evitar copias innecesarias.
- Evitar pasar secretos por logs, excepciones o texto de UI.
- Mantener la bóveda cerrada y las claves fuera de alcance cuando esté bloqueada.
- Un proceso terminado siempre reinicia bloqueado.

Limitación honesta:

- En Android/JVM no puede garantizarse el borrado físico inmediato de todas las copias de memoria, especialmente si un componente usa `String` internamente.

## 8. Bloqueo

Reglas:

- Bloqueo inmediato al salir de la app por defecto.
- Bloqueo por inactividad configurable.
- Al bloquear:
  - se cierra la base de datos;
  - se limpian claves y secretos;
  - se borra el portapapeles si sigue siendo de la app;
  - la UI vuelve a estado bloqueado.
- Si el proceso muere, no hay sesión persistente.
- La pantalla de bloqueo y las pantallas con secretos usan `FLAG_SECURE`.

## 9. Copias de seguridad del sistema

El manifiesto debe impedir que Android u OEMs extraigan los datos:

- `allowBackup=false`;
- reglas de exclusión para copia en la nube y transferencia entre dispositivos cuando aplique;
- verificación en el manifiesto fusionado;
- ninguna dependencia debe cambiar esto.

## 10. Permisos

Permisos esperados:

- `CAMERA`: solo para escanear QR.
- `POST_NOTIFICATIONS`: solo si se usan recordatorios de respaldo.

Permisos prohibidos:

- `INTERNET`;
- almacenamiento amplio;
- accesibilidad;
- contactos;
- ubicación;
- teléfono;
- sensores innecesarios.

El servicio de autocompletado usa el permiso del sistema `BIND_AUTOFILL_SERVICE`; no es un permiso normal solicitado al usuario.

## 11. Logs y errores

Reglas:

- No usar `Log` para secretos.
- No imprimir contraseñas, claves, semillas TOTP, URIs `otpauth://`, contenido de bóveda ni rutas con nombres de archivos sensibles.
- Los errores visibles deben explicar qué pasó sin revelar secretos.
- No hay analíticas ni crash reporting.
- En release, no se deja logging detallado activado.

## 12. Modelo de amenazas

| Amenaza | Protección | Límite |
|---|---|---|
| Robo del teléfono | SQLCipher, AES-GCM, Argon2id, Keystore | Una contraseña maestra débil sigue siendo vulnerable a fuerza bruta |
| Cambio de huellas | Clave biométrica invalidada | Se necesita contraseña maestra para reenvolver |
| Contraseña olvidada | Recuperación solo si biometría sigue válida | Sin biometría no hay recuperación |
| Reinstalación | Datos locales se pierden | Necesita respaldo externo |
| Cambio de teléfono | Respaldo cifrado | Necesita archivo y contraseña |
| Apps maliciosas | Permisos mínimos, sin `INTERNET`, superficie reducida | No protege contra sistema comprometido |
| Phishing en autocompletado | Dominio, paquete y firma exactos | No autocompleta si no puede verificar origen |
| Capturas | `FLAG_SECURE` | No protege contra fotos externas con otra cámara |
| Portapapeles | Marca sensible y borrado | La limpieza es best-effort |
| Manipulación de BD | AES-GCM y HMAC de SQLCipher | Detecta modificación; no evita restaurar copia antigua |
| Archivo de importación malicioso | Límites, validación, vista previa y transacción | Puede rechazar el archivo completo |
| CSV malicioso | Parser probado y neutralización de fórmulas | Requiere revisión en fase 7 |
| Root / memoria | Menor tiempo en memoria y limpieza | No protege contra atacante con acceso al sistema |
| Firmware comprometido | Fuera de alcance | No puede mitigarse desde la app |

## 13. Limitaciones declaradas

Esta app no promete protección total en estos escenarios:

- dispositivo con root;
- malware con privilegios de sistema;
- captura de memoria mientras la bóveda está desbloqueada;
- firmware o hardware comprometido;
- usuario que revela voluntariamente la contraseña maestra;
- usuario que exporta sin cifrar y comparte el archivo;
- usuario que guarda el respaldo en una carpeta controlada por un servicio en la nube no confiable.

Aunque la app no tenga permiso `INTERNET`, si el usuario elige una carpeta de un proveedor como Drive mediante SAF, el proveedor puede subir el archivo cifrado. La app no controla esa transmisión.

## 14. Verificación continua

En cada fase se verificará:

- manifiesto fusionado;
- permisos;
- componentes exportados;
- logs;
- pruebas;
- respaldos;
- comportamiento al bloquear;
- comportamiento al matar el proceso;
- dependencias nuevas y sus permisos.

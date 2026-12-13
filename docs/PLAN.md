# PLAN — Atomic Pass

Plan aprobado el 2026-12-13.

## 1. Objetivo

Construir una app Android personal, offline y segura para gestionar:

- inicios de sesión;
- contraseñas;
- notas secretas;
- campos personalizados;
- códigos TOTP;
- respaldos cifrados.

Atomic Pass no tendrá backend, cuentas, analíticas ni permiso `INTERNET`.

## 2. Producto final

### Funciones mínimas

- Bóveda cifrada con Room + SQLCipher.
- Desbloqueo diario con biometría fuerte.
- Recuperación con contraseña maestra mediante Argon2id.
- Alta, edición, búsqueda, favoritos, carpetas y papelera.
- TOTP RFC 6238 con SHA-1, SHA-256 y SHA-512, 6 u 8 dígitos y periodo configurable.
- Alta de TOTP por cámara, imagen o entrada manual.
- Generador seguro de contraseñas y frases de contraseña.
- Autocompletado en apps y navegadores con coincidencia estricta.
- Importación desde Proton Pass, Bitwarden, Google Password Manager, Google Authenticator y CSV genérico.
- Exportación cifrada por defecto.
- Respaldo automático cifrado con contraseña maestra para restauración en otro teléfono.
- Interfaz moderna en español, con tema claro, oscuro y color dinámico Material You.

### Fuera de alcance

- Sincronización con servidor.
- Compartición entre usuarios.
- Passkeys, salvo decisión futura explícita.
- Extensiones de navegador.
- Analíticas o reportes de fallos externos.
- Compatibilidad con versiones de Android anteriores a 14.

## 3. Decisiones visuales

Nombre aprobado:

- **Atomic Pass**

Dirección visual aprobada:

- **Atómica**

Características:

- Base oscura tipo grafito.
- Acentos cian y violeta.
- Tarjetas limpias y jerarquía clara.
- Tipografía legible y tamaños accesibles.
- Iconos Material Symbols.
- Tema claro y oscuro.
- Color dinámico Material You opcional.
- Paleta propia alternativa cuando el usuario prefiera identidad fija.
- Animaciones con intención:
  - transición de lista a detalle;
  - microinteracciones al copiar o generar;
  - animación de desbloqueo;
  - respuesta háptica discreta;
  - gesto de retroceso predictivo.
- Respeto por la opción del sistema de reducir animaciones.
- Fluidez a 120 Hz.
- Accesibilidad: TalkBack, contraste, texto grande y objetivos táctiles suficientes.

## 4. Arquitectura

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

### Módulos

- `core:crypto`
  - Kotlin puro.
  - Argon2id, HKDF, AES-GCM, formatos versionados y TOTP.
  - Pruebas sin dependencias de Android.
- `app`
  - Compose, Material 3, ViewModels, Hilt.
  - Room + SQLCipher.
  - Android Keystore y BiometricPrompt.
  - SAF, WorkManager, AutofillService, cámara y QR.

### Reglas de estado

- Los ViewModels exponen estado inmutable.
- Los secretos no se guardan en estado que sobreviva a la destrucción del proceso.
- Si el proceso muere, la app vuelve bloqueada.
- Al bloquear:
  - se cierra la base de datos;
  - se limpian buffers con secretos;
  - se cancelan temporizadores y flujos sensibles;
  - la UI vuelve a la pantalla de bloqueo.
- DataStore solo guarda ajustes no secretos.

## 5. Modelo de datos conceptual

### Bóveda

- Elemento:
  - id;
  - tipo;
  - título;
  - usuario;
  - contraseña;
  - URLs;
  - notas;
  - campos personalizados;
  - semilla TOTP y parámetros;
  - favorito;
  - carpeta;
  - estado papelera;
  - fecha de creación y modificación.
- Carpeta:
  - id;
  - nombre;
  - orden.
- Asociación de autocompletado:
  - dominio o paquete;
  - huella de firma cuando aplique;
  - autorización del usuario.

### Metadatos consultables

Para permitir búsqueda instantánea, Room puede consultar metadatos ligeros:

- título;
- dominio normalizado;
- usuario, si se decide en fase 3;
- carpeta;
- favorito;
- estado papelera;
- fechas.

Los secretos y campos sensibles permanecen cifrados a nivel de campo con AES-GCM, además del cifrado global de SQLCipher.

## 6. Fases

### Fase 0 — Entorno y “Hola mundo”

**Objetivo:** verificar el entorno y compilar la app mínima en el teléfono.

Trabajo:

- Auditar Android Studio, JDK, SDK, build-tools, `adb` y variables de entorno.
- Elegir versiones compatibles de AGP, Kotlin, KSP y librerías.
- Crear estructura mínima con Gradle, Kotlin, Compose y Material 3.
- Configurar Git y exclusiones.
- Crear app mínima sin permiso `INTERNET`.
- Explicar depuración USB y autorización RSA.
- Resolver posibles bloqueos de Samsung “Bloqueador automático”.

Criterios:

- `assembleDebug` funciona.
- La app se instala y abre en el teléfono.
- `aapt2 dump permissions` no muestra `INTERNET`.
- Pruebas vacías mínimas en verde.
- Commit hecho.

**Estado: pendiente de inicio tras crear la documentación base.**

---

### Fase 1 — Criptografía y base de datos

**Objetivo:** tener el núcleo criptográfico y la base cifrada, sin interfaz de bóveda completa.

Trabajo:

- Crear `core:crypto`.
- Implementar formatos versionados.
- Argon2id con parámetros calibrados.
- HKDF con separación de dominios.
- AES-256-GCM con nonce aleatorio y AAD.
- Envoltura de clave de bóveda con contraseña y Keystore.
- Integrar Room con SQLCipher usando clave binaria.
- Pruebas de:
  - vectores Argon2id;
  - cifrado/descifrado;
  - claves incorrectas;
  - manipulación de datos;
  - migraciones Room;
  - apertura con clave incorrecta;
  - rendimiento en el teléfono.

Criterios:

- Todas las pruebas en verde.
- Archivo de base de datos ilegible sin clave.
- Datos manipulados se rechazan.
- Sin secretos en logs.

---

### Fase 2 — Contraseña maestra, biometría y bloqueo

**Objetivo:** desbloqueo diario seguro y recuperación.

Trabajo:

- Crear bóveda con contraseña maestra.
- Desbloqueo biométrico con `CryptoObject`.
- Invalidación al cambiar huellas y reenvoltura con contraseña.
- Cambio de contraseña maestra.
- Bloqueo al salir, inmediato por defecto.
- Bloqueo por inactividad configurable.
- `FLAG_SECURE`.
- Portapapeles sensible y borrado diferido.
- Advertencias claras de pérdida irreversible.

Criterios:

- Biometría fuerte funciona.
- Cambiar huellas invalida la clave biométrica.
- Contraseña correcta permite reenvolver.
- Contraseña incorrecta no abre la bóveda.
- Proceso terminado reinicia bloqueado.
- Capturas bloqueadas.
- Pruebas y commit completos.

---

### Fase 3 — Bóveda y sistema de diseño

**Objetivo:** CRUD y identidad visual.

Trabajo:

- Sistema de diseño Atómica.
- Temas claro y oscuro.
- Color dinámico opcional y paleta propia.
- Lista, búsqueda, favoritos, carpetas y papelera.
- Alta y edición de inicios de sesión.
- Campos personalizados, URLs y notas.
- Detalle seguro con revelación controlada.
- Accesibilidad básica desde el inicio.

Criterios:

- CRUD completo probado.
- Búsqueda instantánea.
- Papelera con restaurar y borrar definitivo.
- Sin secretos visibles por defecto donde no corresponda.
- Temas correctos.
- TalkBack razonable.

---

### Fase 4 — TOTP y QR

**Objetivo:** códigos de un solo uso completos.

Trabajo:

- TOTP RFC 6238.
- SHA-1, SHA-256 y SHA-512.
- 6 u 8 dígitos.
- Periodo configurable.
- Cuenta regresiva animada.
- Alta manual y por `otpauth://`.
- Escáner QR con CameraX + ZXing.
- Lectura de QR desde imagen.
- Validación estricta de parámetros.

Criterios:

- Vectores oficiales RFC 4226 y RFC 6238 en verde.
- QR de prueba funciona.
- Código no se genera si la semilla es inválida.
- Cámara no añade permisos de red.

---

### Fase 5 — Generador

**Objetivo:** generación aleatoria segura y usable.

Trabajo:

- `SecureRandom`.
- Contraseñas con longitud y tipos configurables.
- Frases de contraseña con lista incorporada.
- Indicador de fortaleza explicado como estimación.
- Copia segura y respuesta háptica.
- Pruebas de sesgo, longitud y casos límite.

Criterios:

- Generación reproducible solo con vectores de prueba controlados.
- Sin fórmulas propias de criptografía.
- Opciones claras.
- Sin conexión a red.

---

### Fase 6 — Respaldo y restauración

**Objetivo:** respaldo automático restaurable en otro teléfono.

Trabajo:

- Formato de archivo cifrado versionado.
- Clave de respaldo envuelta con contraseña maestra y con clave de bóveda.
- Cada archivo usa clave aleatoria propia.
- Respaldo tras cada cambio confirmado.
- Elección de carpeta con SAF.
- Retención configurable, por defecto 5 versiones.
- Escritura segura y atomicidad.
- Restauración con vista previa y validación.
- Recordatorios de fallo o respaldo viejo.
- Prueba automática de ida y vuelta con datos ficticios.
- Guía para copiar el respaldo fuera del teléfono.

Criterios:

- Respaldo y restauración completos.
- Contraseña incorrecta rechazada.
- Archivo manipulado rechazado.
- No se borra la bóveda actual antes de validar el respaldo.
- Prueba de ida y vuelta en verde.

---

### Fase 7 — Importación y exportación

**Objetivo:** mover datos desde otros gestores y exportar de forma segura.

Trabajo:

- Verificar formatos actuales de:
  - Proton Pass;
  - Bitwarden;
  - Google Password Manager CSV;
  - Google Authenticator QR de migración;
  - CSV genérico.
- Si hace falta, pedir archivos de muestra con datos ficticios.
- Importar con vista previa.
- Detección de duplicados.
- Importación transaccional.
- Exportación cifrada por defecto con contraseña independiente.
- Exportación sin cifrar solo tras biometría reciente y advertencia explícita.
- Neutralizar CSV que pueda interpretarse como fórmulas.

Criterios:

- Cada formato probado con muestra ficticia.
- Errores por fila visibles sin guardar datos incompletos a medias.
- Exportación cifrada restaurable.
- Exportación sin cifrar exige confirmación fuerte.

---

### Fase 8 — Autocompletado

**Objetivo:** rellenar credenciales sin abrir la puerta al phishing.

Trabajo:

- `AutofillService` declarado correctamente.
- Desbloqueo biométrico antes de revelar.
- Sugerencias en teclado.
- Coincidencia estricta:
  - web: dominio exacto por defecto;
  - app nativa: paquete y firma exactos;
  - navegador: paquete y firma del navegador + dominio web.
- Asociaciones confirmadas por el usuario.
- Guardar o actualizar exige desbloqueo y confirmación.
- Guía para One UI y Chrome.

Criterios:

- Autocompletado funciona en apps de prueba.
- No sugiere credenciales con dominio parecido o paquete no autorizado.
- No guarda credenciales silenciosamente.
- Sin permisos innecesarios ni acceso por accesibilidad.

---

### Fase 9 — Pulido, rendimiento y accesibilidad

**Objetivo:** experiencia fluida y accesible.

Trabajo:

- Animaciones y transiciones con intención.
- Elementos compartidos.
- Retroceso predictivo.
- Háptica discreta.
- Respeto a animaciones reducidas.
- Medición a 120 Hz.
- Baseline Profile y Macrobenchmark.
- Revisión de recomposición.
- TalkBack, contraste, texto grande y navegación completa.
- Revisión final de textos en recursos.

Criterios:

- Sin tirones evidentes en listas y búsqueda.
- Accesible con TalkBack.
- Texto grande no rompe pantallas clave.
- Animaciones reducidas funcionan.

---

### Fase 10 — Revisión de seguridad y release

**Objetivo:** verificar MASVS y generar APK firmado.

Trabajo:

- Checklist OWASP MASVS aplicable.
- Revisión de componentes exportados.
- Revisión de permisos.
- Revisión de respaldos y archivos.
- Revisión de memoria y logs.
- Verificación del manifiesto fusionado.
- Verificación del APK final sin `INTERNET`.
- Build release con R8.
- APK firmado.
- Hash de verificación.
- Guía para guardar la clave de firma.

Criterios:

- APK release probado.
- Sin `INTERNET`.
- Firma y clave gestionadas correctamente.
- Informe de seguridad y limitaciones documentado.

## 7. Estrategia de pruebas

Por cada fase:

- Pruebas unitarias para lógica y formatos.
- Pruebas instrumentadas para base de datos, criptografía dependiente de Android, biometría y flujos completos.
- Pruebas de Compose para pantallas clave.
- Pruebas manuales en el teléfono.
- Vectores oficiales para:
  - Argon2id;
  - AES-GCM cuando existan vectores aplicables;
  - TOTP RFC 6238 y HOTP RFC 4226.
- Pruebas negativas obligatorias:
  - clave incorrecta;
  - archivo corrupto;
  - campo manipulado;
  - QR inválido;
  - CSV inválido;
  - permiso o servicio no disponible.

Ninguna prueba se desactiva para que compile.

## 8. Riesgos conocidos

- SQLCipher no usa AES-GCM internamente: se añade AES-GCM a nivel de campos y archivos.
- Android no garantiza borrado físico inmediato de memoria.
- Portapapeles solo puede limpiarse de forma best-effort.
- Un respaldo antiguo íntegro podría sustituir a uno nuevo si el usuario lo elige.
- Con root o sistema comprometido, no puede prometerse protección total.
- Los formatos de importación pueden cambiar; se verificarán en fase 7.
- Samsung puede restringir conexiones USB con “Bloqueador automático”; se tratará en fase 0 sin desactivar más protecciones de lo necesario.

## 9. Criterios de decisión

Cuando haya duda entre comodidad y seguridad, el agente debe:

1. Explicar el problema en lenguaje simple.
2. Presentar opciones y riesgos.
3. Permitir decidir al usuario.
4. Documentar la decisión.

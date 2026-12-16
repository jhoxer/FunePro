# Instrucciones para agentes — FunePro

## Qué es
App Android nativa **Kotlin + XML** (sin androidx, sin Compose) para gestionar ingresos y servicios funerarios.
- Paquete `com.funeingresos.app` · versión `1.5.33` (versionCode 66) · `minSdk 24` / `targetSdk 36` / `compileSdk 37`
- Única dependencia: `junit:junit:4.13.2` (tests). **No añadir dependencias externas.**
- Entry point: `MainActivity.kt` (~3.850 líneas, toda la lógica de UI). Layouts en `res/layout`, textos en `res/values/strings.xml`.
- `app/src/test/.../DatosIOTest.kt` es el único test; cubre la lógica pura de `DatosIO.kt` (CSV/JSON de respaldos).
- `INSTRUCCIONES_OPENCODE.md` = instantánea del estado del 3-dic-2026 (diseño y reglas originales). Útil como contexto histórico, pero **desactualizado** en datos y versiones; el código y este archivo mandan.

## Build en Termux (obligatorio aquí, no hay PC)
```bash
cd ~/projects/FunePro_restaurado
export JAVA_HOME=/data/data/com.termux/files/usr/lib/jvm/java-17-openjdk   # obligatorio
./gradlew assembleRelease          # → app/build/outputs/apk/release/app-release.apk
./gradlew assembleDebug
./gradlew testDebugUnitTest        # una clase: --tests "com.funeingresos.app.DatosIOTest"
```
- **`JAVA_HOME` a Java 17 siempre**: el paquete `apksigner` de Termux cambia el `java` por defecto a OpenJDK 21 y el build falla.
- `gradle.properties` ya fija `android.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2` (aapt2 nativo aarch64; el de Maven es x86_64 → "Exec format error"). El warning "experimental" es normal.
- Compilar en `$HOME/projects/FunePro_restaurado`, **nunca** en `/storage/emulated/0` (FUSE rompe locks/permisos → el build expira sin salida).
- `gradlew` se ejecuta con `bash gradlew`; `/tmp` no es escribible → usar `$HOME` para extractos y builds.

## Firma de release
- Clave estable: `~/fune-keystore/fune-release.jks` + `~/fune-keystore/keystore.properties` (fuera del repo, `chmod 600`).
- `app/build.gradle.kts` lee ese `keystore.properties` (o `-Pfunepro.signing.properties=<ruta>`) y **cae a la firma debug si no existe** → el repo sigue compilable en cualquier máquina.
- SHA-256 del certificado: `afa3498398bb051b2eedf79a28c3fb673672860ed901a0e2dc6d67d2964f37ef`.
  Si cambia la clave, `adb install -r` falla con `INSTALL_FAILED_UPDATE_INCOMPATIBLE` y habría que desinstalar (perdiendo datos). **No regenerar la keystore.**
- Verificar firma: `apksigner verify --print-certs <apk>` (el APK solo tiene firma v2/v3; `keytool -printcert -jarfile` no sirve).

## Instalar en el dispositivo — ACTUALIZAR, nunca reinstalar
```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```
- **Regla del usuario: actualizar con `-r`. NO hacer `adb uninstall` + install** en una actualización: borra los datos de la app.
- El endpoint ADB cambia por sesión (wireless debugging caduca). **Pedirlo al usuario** si `adb devices` está vacío; nunca adivinarlo.
- `adb shell pm install` / `settings get global` fallan con `SecurityException` en MIUI/XSpace (el shell de Termux no es shell de sistema) → usar `adb`.
- `run-as com.funeingresos.app` falla ("package not debuggable"): la release no es debuggable. Leer datos por UI o por los exports CSV/ZIP.

## Verificar en pantalla (el usuario usa el teléfono a la vez)
```bash
adb shell 'am force-stop com.funeingresos.app; am start -W -n com.funeingresos.app/.MainActivity'
adb shell 'dumpsys window | grep -m1 mCurrentFocus'   # confirmar que el foco es FunePro
adb exec-out screencap -p > captura.png                 # NO existe "adb screencap"
adb shell 'uiautomator dump /sdcard/u.xml' && adb exec-out cat /sdcard/u.xml
```
- `adb screencap` **no es un comando válido** → usar `exec-out screencap -p`.
- El foco puede volver a Termux/TikTok en cualquier momento: encadenar launch + sleep + dump en un solo `adb shell` y comprobar `mCurrentFocus` antes de concluir.
- Si el volcado UI sale vacío (`Broken pipe`), el panel de notificaciones está abierto: `input keyevent 4` / `cmd statusbar collapse` y repetir.
- Pantalla física 1280x2772; `screencap` entrega 1080x2400; `uiautomator dump` usa coordenadas físicas.

## Datos y respaldos
- La app publica en Descargas **dos copias de nombre estable** (`FunePro-actual-respaldo.csv` y `FunePro-actual-completo.zip`) que se **reescriben** en cada respaldo: nunca se crea un archivo nuevo por copia y nunca se borran. La **rotación con fecha se eliminó** (decisión del usuario, 2026-12-13).
- La única excepción es la **instantánea manual** ("Guardar copia con fecha", Ajustes → Datos): crea `FunePro-respaldo-<AAAAMMDD-HHmmss>.csv` y `FunePro-completo-<AAAAMMDD-HHmmss>.zip` solo cuando el usuario lo pide.
- Patrón de publicación en MediaStore (`MainActivity.destinoEnDescargas()` + `publicarArchivo()` / `publicarBytes()`): buscar la fila por `DISPLAY_NAME` y **escribir encima** (`openOutputStream(uri,"wt")`); si no existe, `insert` con `IS_PENDING=1` y, si la escritura falla, **borrar la fila insertada** para no dejar archivos `.pending-*`. Al arrancar, `limpiarRespaldosPendientes()` barre las pendientes propias con más de 1 hora.
- **Columnas de MediaStore**: en `content://media/external/downloads` la columna de fecha es `MediaStore.Files.FileColumns.DATE_MODIFIED` (`"date_modified"`). `MediaStore.MediaColumns.DATE_MODIFIED` (`"datemodified"`) **lanza `IllegalArgumentException: Invalid column`** y el fallo queda swallowed en un `catch`. El `DATE_MODIFIED` de la tabla `files` va en **epoch-segundos**.
- **Borrar una fila de MediaStore la manda a la papelera** de MIUI (`.trashed-<timestamp>-<nombre>`). Esos archivos son la única copia de los datos del usuario: **no borrarlos**, ni los `.trashed-*` ni las copias limpias.
- El usuario decidió **no restaurar sus datos** ("no restaures los datos, déjala así"): la app conserva su registro vivo (1 servicio, verificado el 2026-12-13). No importar desde los respaldos sin pedido explícito.
- `FacturasProvider` (ContentProvider propio, authority `${applicationId}.facturas`) sirve `filesDir/facturas` y `filesDir/compartidos` → mecanismo para compartir PDFs sin androidx FileProvider.
- `limpiarFacturasHuerfanas()` borra de `filesDir/facturas` todo archivo no referenciado por una fila de la tabla `facturas` → un archivo generado ahí se pierde en la siguiente importación de ZIP.

## Funciones implementadas (no tocar sin pedido)
- **T6 - Respaldos**: `Respaldos.kt` (copias estables, `resumenExterno`, `abrirCopiaExterna`), `MainActivity.restaurarDesdeCopiaExterna()` cableado a botón "Restaurar desde la copia externa" en Ajustes→Datos.
- **T7 - Recordatorios**: `Recordatorios.kt` + `RecordatorioReceiver` (AlarmManager + BOOT_COMPLETED). Notificación diaria 9:00 con icono propio, lista pendientes (más antiguo + "y N más").
- **T8 - Compartir PDF**: `Comprobantes.kt` (PdfDocument framework), `FacturasProvider` extendido a `filesDir/compartidos`. Diálogo "Compartir" en servicio → "Compartir comprobante en PDF". Botón compartir en tarjetas facturas.
- **Tema + Selector**: Paleta **Grafito** (`#37474F`) por defecto. 11 variantes (Azul, Verde, Naranja, Morado, Rojo, Rosa, Turquesa, Lima, Dorado, Grafito, Burdeos), cada una con sus colores (`<paleta>`, `_claro`, `_suave`, `_texto`) y sus estilos `Theme.IngresosFunerarios.<Paleta>` y `Theme.DialogoFunerarios.<Paleta>`. Selector en Ajustes→Apariencia: modo (auto/claro/oscuro), tamaño texto, paleta. Guarda en `SharedPreferences` → `TemaApp.estiloActividad()` aplicado en `MainActivity.onCreate`. La clave de paleta por omisión es `grafito`; la migración `paleta_grafito_migrada` reescribe una vez el valor antiguo `burdeos`, que se guardaba sin que existiera la paleta.
- **Ajustes→Apariencia** (`AjustesDialog.mostrarApariencia()`) tiene **vista previa en vivo**: la rejilla de paletas se genera en código con `android.widget.GridLayout` y la muestra (`view_preview_apariencia.xml`) se re-infla con un `ContextThemeWrapper` sobre `Theme.DialogoFunerarios.<Paleta>` y una `Configuration` con `uiMode` (noche) y `fontScale` (1.0/1.15/1.30). El diálogo **no se cierra ni se reinicia la app** al cambiar la selección: los cambios viven en variables locales y se persisten solo al pulsar **Aplicar** (`cerrarConAccion("tema")` → `MainActivity.recrearApp()`). **Restablecer** vuelve a Grafito + sistema + normal (también solo en el estado pendiente).

## Reglas de trabajo
- Responder en **español**, de forma concisa.
- Cambios mínimos; no rediseñar ni "mejorar" sin pedido.
- Verificar en pantalla antes de reportar; al terminar, resumir archivos tocados, pruebas ejecutadas y resultado.
- **No** hacer commit, tag ni push, ni cambiar `versionCode`/`versionName` sin pedido explícito.
- **No** ejecutar `git checkout .`, `git reset --hard` ni `git clean -fd`: el árbol tiene cambios aprobados sin commitear. Revisar antes: `git status --short` y `git diff --stat`.
- No borrar datos del usuario ni sus respaldos.
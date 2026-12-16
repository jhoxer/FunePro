# Instrucciones para OpenCode — FunePro

> Pídele a OpenCode: **“Lee `INSTRUCCIONES_OPENCODE.md` y revisa el proyecto.”**
> Este archivo resume el estado real al 3 de diciembre de 2026.

## Qué es el proyecto
- App Android nativa en Kotlin + XML para gestionar ingresos y servicios funerarios.
- Paquete: `com.funeingresos.app`.
- Versión actual: `1.5.33` (versionCode 66). No cambiar versión, no hacer commit/tag/push sin pedido explícito.
- Sin androidx, sin Compose y sin dependencias externas (solo JUnit para tests).
- `minSdk 24`, `compileSdk 37`, `targetSdk 36`.

## Dónde está y cómo abrirlo
- Backup: `/sdcard/Download/FunePro_1.5.33_20261203_2136`.
- Recomendado copiarlo a Termux antes de trabajar, porque `/sdcard` pierde permisos de ejecución y Git puede marcar “dubious ownership”:

```bash
mkdir -p ~/FunePro_restaurado
cd /sdcard/Download/FunePro_1.5.33_20261203_2136
tar -cf - . | tar -xf - -C ~/FunePro_restaurado
cd ~/FunePro_restaurado
chmod +x gradlew
```

- `local.properties` apunta a `sdk.dir=/data/data/com.termux/files/home/Android/Sdk`. Si el SDK está en otra ruta, actualizarlo.
- APK listo para instalar: `FunePro-1.5.33-release.apk`.

## Estado verificado
- `./gradlew assembleRelease` funciona.
- `./gradlew testDebugUnitTest` funciona.
- Instalado y probado en dispositivo; refresco de tasas automático y manual funcionando.
- Al momento del backup: **65.00 por cobrar** y **1 servicio hoy**. Son datos reales del usuario: no borrar bases de datos, preferencias ni archivos del dispositivo.

## Cambios sin commitear (importante)
- El árbol de trabajo tiene cambios aprobados que **no** están en el último commit.
- Antes de tocar nada ejecutar:

```bash
git status --short
git diff --stat
```

- **No** ejecutar `git checkout .`, `git reset --hard`, `git clean -fd` ni revertir archivos sin confirmar con el usuario.
- Los cambios incluyen:
  - Optimización de tasas en `TasasServicio.kt`, `MainActivity.kt`, `CalculadoraTasaDialog.kt`, `view_calculadora_home.xml` y `strings.xml`.
  - Revert del rediseño editorial: el Home actual es el diseño anterior (hero burgundy + tarjetas), no el editorial. **No reintroducir el rediseño editorial.**
  - Ajustes previos aprobados: los CTAs no llevan signo `+`; no volver a ponérselo.
  - Limpieza de sombras/outline y ajustes de layouts ya aprobados.
- Si el usuario pide commit, revisar el diff completo y usar un mensaje acorde al estilo del repositorio (`1.5.33: ...`).

## Qué se mejoró en tasas (no deshacer)
- `TasasServicio.actualizar(contexto, forzar, callback)`:
  - `forzar=true` desde el botón manual; evita quedarse en el caché de 15 minutos.
  - Auto-refresh si los datos tienen más de 15 minutos; no reintenta antes de 5 minutos.
  - Una sola consulta concurrente: si se cruzan el refresco automático y el manual, no se duplican peticiones.
  - HTTP con validación de código de respuesta, lectura de `errorStream`, UTF-8, timeouts de 10 s, `useCaches=false` y cierre en `finally`.
  - Validación de tasas anómalas.
  - Persistencia como string (con fallback a los `float` antiguos) y bandera `usdt_p2p`.
- Interfaz:
  - Título **Tasas de cambio**.
  - Etiquetas **Dólar BCV**, **Euro BCV**, **USDT P2P**.
  - Estado relativo: **Ahora**, **Hace X minutos/horas**, **Desactualizadas**.
  - Indicador de progreso y botón deshabilitado mientras actualiza.
  - Línea **BCV: fecha/hora** y descripciones accesibles.
- La calculadora usa `TasasServicio.leer(contexto)`, no lee preferencias por su cuenta.

## Build, tests e instalación
```bash
./gradlew assembleRelease
./gradlew testDebugUnitTest
adb install -r app/build/outputs/apk/release/app-release.apk
```

- No existe `BuildConfig.VERSION_NAME`; no usarlo.
- El backup no incluye las carpetas `build/`, `.gradle/` ni `.kotlin/`. El primer build puede tardar y necesita red para Gradle.
- El APK del backup ya está compilado, pero si se revisa código conviene recompilar.

## Reglas de trabajo
- Responder en español y de forma concisa.
- Hacer cambios mínimos; no rediseñar sin pedido.
- Verificar en pantalla antes de reportar.
- No hacer commit, tag, push ni cambiar la versión sin pedido explícito.
- No borrar datos del usuario.
- Al terminar, resumir archivos tocados, pruebas ejecutadas y resultado.

## Verificación en dispositivo (si aplica)
- Pantalla física: 1280x2772. `screencap` entrega 1080x2400; `uiautomator dump` usa coordenadas físicas.
- Comprobar foco:

```bash
adb shell dumpsys window | grep mCurrentFocus
```

- Relanzar la app:

```bash
adb shell am force-stop com.funeingresos.app
adb shell am start -n com.funeingresos.app/.MainActivity
```

- El usuario suele estar en Termux; no asumir que una captura muestra la app.

## Pendiente menor
- Persiste una línea blanca vertical tipo scrollbar en el borde derecho de Inicio. No es crítico y no debe confundirse con un error de layout.

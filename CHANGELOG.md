# Changelog

## Sin publicar — Tema Grafito, respaldos externos, recordatorios y PDF
- Rediseño visual con la paleta **Grafito** (`#37474F`) como tema por defecto: fondos, tarjetas, botones y acentos pasan a grises azulados.
- Ajustes → Apariencia: **vista previa en vivo** de la paleta, el modo claro/oscuro y el tamaño del texto antes de aplicarlos (sin cerrar el diálogo ni reiniciar la app en cada toque), rejilla de paletas generada en código, resumen del estado y botón **Restablecer** (Grafito + sistema + normal).
- La paleta **Burdeos** deja de ser un botón sin efecto: ahora tiene sus propios colores y estilos de actividad y de diálogo. Las instalaciones que tenían guardada esa clave por omisión pasan a Grafito, que es el aspecto que ya mostraban.
- Modo oscuro coherente con el rediseño: los neutros rosados heredados del tema anterior se sustituyen por sus equivalentes Grafito.
- El color de acento sigue a la paleta elegida en toda la interfaz, incluida la barra de progreso de la calculadora de tasas.
- Copia externa estable en Descargas (`FunePro-actual-respaldo.csv` y `FunePro-actual-completo.zip`) que se sobrescribe en cada respaldo y nunca cae en la papelera, con "Restaurar desde la copia externa" en Ajustes → Datos, que ahora muestra los datos de la copia (fecha y tamaño) en lugar de "copia inexistente".
- **Ya no se crea un archivo por copia**: se retiran la rotación con fecha y el CSV de marca de tiempo; el CSV y el ZIP de Descargas se reescriben siempre sobre los mismos dos nombres estables. El botón **"Guardar copia con fecha"** crea la instantánea con fecha y hora solo cuando se pide.
- Ajustes → Datos reorganizado por secciones (Crear copia / Restaurar / Importar / Otros), con la importación unificada en un solo botón (CSV o JSON) y el estado de las dos copias estables a la vista.
- El respaldo completo diario (`FunePro-completo-AAAAMMDD.zip`) deja de publicarse: solo quedan la copia estable reescribible y la instantánea manual.
- Publicación de respaldos sin dejar archivos a medias: si la escritura en Descargas falla, la fila pendiente se elimina y al arrancar se barren las pendientes antiguas que quedaran huérfanas. La copia estable se reutiliza en vez de duplicarse con nombres "(1)".
- Recordatorio diario de cobros pendientes con icono propio y hasta 5 servicios en la notificación.
- Compartir comprobantes en PDF (A4) desde el detalle del servicio y desde las tarjetas de facturas, con un `ContentProvider` propio para pasar el archivo a otras apps.

## 1.5.33 (code 66) — Facturas autocontenidas y respaldo completo
- Al adjuntar una factura se copia el archivo a almacenamiento interno (`files/facturas`): ya no depende del archivo original ni de permisos de URI. Si se borra o renombra la foto/PDF original, la factura sigue abriéndose.
- Límite de 25 MB por factura y detección de duplicados por nombre y tamaño; la copia se hace en segundo plano para no bloquear la interfaz.
- Vista previa y "Abrir con otra app" usan un `ContentProvider` propio; al quitar una factura se borra también su archivo interno.
- Migración automática de facturas antiguas basadas en URI: se copian al almacenamiento interno al abrir la app.
- Respaldo completo diario `FunePro-completo-AAAAMMDD.zip` en Descargas con servicios, facturas, metadatos y todos los archivos adjuntos; rotación de 14 copias. Sustituye al CSV externo de facturas.
- Nuevo Ajustes → Datos → Importar respaldo completo (ZIP): restaura servicios y facturas con sus archivos, con validación de rutas y límites de tamaño.
- El CSV interno de facturas incluye las columnas `archivo` y `tamano`; se sigue leyendo el formato anterior.

## 1.5.32 (code 65) — Facturas sueltas y respaldo propio
- Al adjuntar una factura ya no se elige un servicio: el botón abre directamente el selector de archivo y la factura queda en la lista general.
- Las facturas se guardan en una tabla propia (imagen/PDF, nombre, tipo y fecha) y se muestran con su fecha de alta, sin etiqueta "De: servicio".
- Respaldo e importación de facturas: se genera `FunePro-facturas-AAAAMMDD.csv` junto al respaldo diario (rotación de 14) y se puede importar desde Ajustes → Datos → Importar CSV.
- La restauración interna ("Restaurar respaldo") recupera también las facturas.
- Migración automática: cualquier adjunto antiguo guardado en un servicio pasa a la lista general.

## 1.5.31 (code 64) — Facturas corregidas y reactivadas
- Corregido el cierre inesperado al abrir Facturas: el `ScrollView` tenía dos hijos directos; ahora el contenido va dentro de un contenedor único.
- Pestaña Facturas reactivada: adjuntar imágenes o PDF a un servicio, vista previa dentro de la app, apertura externa y eliminación con liberación del permiso.
- Los adjuntos se conservan entre sesiones mediante permisos persistentes de lectura.

## 1.5.30 (code 63) — Respaldo externo diario y línea estable
- Respaldo automático en Descargas (`FunePro-respaldo-AAAAMMDD.csv`): se actualiza al abrir la app y al tocar “Respaldar ahora”, conserva las últimas 14 copias y nunca escribe un respaldo vacío.
- La pestaña Facturas queda oculta en esta línea estable hasta corregir el cierre inesperado; el código se conserva para retomarla en una rama aparte.
- Se eliminan duplicados de la recuperación y el proyecto queda bajo control de versiones git.

## 1.5.28 (code 61) — Apartado de facturas
- Nueva pestaña “Facturas” en el dock inferior, como sección independiente de la ficha del servicio.
- Selector de servicio y del archivo para adjuntar facturas en imagen (JPG, PNG y otras) o PDF; solo se aceptan imágenes y PDF.
- Vista previa dentro de la app: las imágenes se decodifican con orientación EXIF y los PDF se renderizan con `PdfRenderer`, sin salir de FunePro; además “Abrir con otra app”.
- Listado de todas las facturas con el servicio al que pertenecen, contador y acciones Ver/Quitar; los adjuntos se conservan al cerrar la app.
- Permisos de lectura persistentes para los documentos adjuntos y liberación al quitar la factura.

## 1.5.27 (code 60) — Rediseño y rendimiento
- Icono de Ajustes en tres puntos verticales, con ripple y sin pastilla, coherente con el dock.
- Ajustes rediseñados: tarjetas con icono y chevron, botón Volver solo con flecha, pie “FunePro · v1.5.27” y sin textos redundantes.
- Apariencia: 11 paletas como círculos de 56dp con degradado y anillo de selección; el dock conserva solo el estilo píldora.
- Seguridad: cabecera con escudo, estado del PIN con punto de color, biometría con icono de huella y chevrons en cada opción.
- Nuevo servicio: cuatro tarjetas por sección (Fallecido, Servicio, Cobro, Notas) con icono, encabezado y mejor jerarquía visual.
- Facturado: barras apiladas de cobrado y pendiente por semana, tooltips al tocar, tres tarjetas de estadísticas con totales históricos y colores semánticos; se eliminó la sección Distribución.
- Paleta más viva con degradados en barra, tarjetas y círculos, y sombras de color en todas las vistas elevadas.
- Animación de entrada con fade y escala; las sombras se restauran con la elevación original de cada vista.
- Inicio: Actividad reciente se sitúa debajo de Tasas BCV; el orden de carga de la base y el render se unifican.
- Tasas BCV: caché de 10 minutos, reutilización de formatos, etiqueta de desactualización y WebView de reporte reutilizable.
- Calidad: se conservan el monto abonado y el tipo de servicio al editar, índice de semana normalizado a medianoche, CSV con campos entrecomillados, respaldo JSON con fecha `yyyy-MM-dd`, estado de pantalla y desbloqueo persistidos al rotar, impresión dentro de `onPageFinished` y cierre seguro de la base en el receptor de recordatorios.

- Validación visible al guardar: banner de errores, marca en cada campo y foco en el primer dato faltante (nombre, monto, fecha y empresa).
- Ficha del servicio al tocar una fila: monto y saldo, datos completos por tipo de servicio, notas, y acciones de editar, cobrar, imprimir recibo, compartir y eliminar.
- Servicios: chips rápidos (Todos, Pagados, Pendientes, Este mes), filtro por empresa y orden por saldo pendiente.
- Recordatorio de cobros: hora configurable, título con el total pendiente y detalle del servicio más antiguo; abre la pantalla de Cobros.
- Datos: estado del último respaldo y botón “Respaldar ahora”; el respaldo automático diario solo se rehace si pasó más de 24 horas.
- Apariencia: modo claro/oscuro/sistema y tamaño de texto Normal/Grande/Muy grande.
- Modo oscuro completo con paleta propia para fondos, tarjetas, textos y diálogos.
- Lógica de CSV, JSON, fechas e índice de semana extraída a `DatosIO` y cubierta por 16 pruebas unitarias.

- Contraste de textos y iconos en modo oscuro: nuevo color de acento legible por paleta (`colorPrimarioTexto`), con variantes claras para fondos oscuros y oscuras para fondos claros; cumple WCAG AA (≥4.5) en todas las paletas.
- Revisión visual: tarjetas de Facturado reordenadas, gráfico con espacio para etiquetas, chips con más área táctil, punto de estado del PIN con color real, meta de servicios sin separadores sobrantes y elipsis en nombres largos.
- Diálogos unificados con el mismo fondo y tarjetas (Abono con montos rápidos, PIN, Recuperación, bienvenida con pasos numerados).
- El campo de búsqueda ya no abre el teclado automáticamente al entrar en Servicios.

## 1.5.26 (code 59)
- La calculadora ya no ocupa el Inicio: aparece como modal centrado, con el fondo difuminado estilo iOS, al tocar la tarjeta de Tasas BCV; el modal contiene únicamente la calculadora.
- Calculadora de tasas idéntica a FuneApp: panel cálido con cabecera (ícono, “Calculadora de tasas” y tasa), chips Dólar/Euro/USDT y dos campos outlined con etiqueta flotante y borde entrecortado.
- El botón “Actualizar” del Inicio ahora descarga las tasas y refresca la tarjeta.
- Conversión bidireccional: escribir en Dólares/Euros/USDT actualiza Bolívares y viceversa; botones de copiar US$ y Bs con estado deshabilitado.
- Se retiraron el badge, prefijo, montos rápidos, botón de invertir y la tarjeta “Recibe” para igualar el diseño de FuneApp.

## 1.5.25 (code 58)
- Bloque del monto rediseñado: caja premium con degradado suave, prefijo de moneda, badge de moneda activa y monto en tipografía grande.
- Botón para limpiar el monto y accesos rápidos (10, 50, 100, 500) en Inicio y en el diálogo completo.

## 1.5.24 (code 57)
- Calculadora con estilo fintech premium: título Convertir, campo de línea y resultado “Recibe” en grande.
- Mismo lenguaje visual en la tarjeta del Inicio y en el diálogo completo.

## 1.5.23 (code 56)
- Tarjeta de métricas sustituida por calculadora de divisas estilo FuneApp en Inicio.
- Calculadora embebida con tasas guardadas, selector Dólar/Euro/USDT, inversión y resultado.
- El botón de actualizar abre el diálogo completo y refresca la tarjeta al cerrarlo.

## 1.5.22 (code 55)
- Bordes visibles en botones primarios y de intercambio.
- Resultado de la calculadora con hasta dos líneas.
- Inicial de actividad con objetivo táctil de 48dp.

## 1.5.21 (code 54) — Tarjetas
- Contraste corregido en la tarjeta de resultado y en la barra de progreso del hero.
- Superficies de diálogo unificadas; se eliminaron fondos duplicados.
- Tokens de radio (`radio_pastilla`, `radio_barra`) y foco/ripple en píldoras.
- Espaciado de cabeceras/filas y targets táctiles corregidos.
- Estados vacíos unificados en una sola vista.

## 1.5.20 (code 53) — Calidad y experiencia
- Dashboard con tendencia de cobros y distribución pagado/pendiente.
- Actividad reciente con iniciales, estados y acción rápida de cobrar.
- Empty states vectoriales y onboarding guiado.
- Accesibilidad: labels, orden de foco y validación con fuente 2.0.
- Paginación en Servicios, respaldos versionados y recuperación guiada.
- Fallback offline de tasas y registro de errores en actualización.

## 1.5.19 (code 52)
- Cabecera contextual con saludo y fecha larga.
- Hero de Inicio con gradiente, elevación y progreso cobrado/facturado.
- Tarjeta de métricas con superficie degradada.

## 1.5.18 (code 51)
- Animaciones unificadas en `AnimacionApp` con tokens y respeto a movimiento reducido.
- Rebote del dock movido a un indicador hijo; los botones ya no se encogen.
- Entrada de tarjetas y calculadora usando los mismos tokens.

## 1.5.17 (code 50)
- Barras de desplazamiento desactivadas en todas las vistas.

## 1.5.16 (code 49) — Diseño
- Ripple con máscara redondeada en chips, tarjetas y botones del dock.
- Botones de `AlertDialog` sin `textAllCaps`.
- Resultado de la calculadora con auto-size y una sola línea.
- Contraste final del dock cristal y feedback del icono de tasas.

## 1.5.15 (code 48) — Release candidate
- Release firmado con APK Signature Scheme v2.
- Verificación final en dispositivo disponible; el IP 192.168.0.9:41435 no respondió.
- Calculadora validada con tasas reales y conversión de 100 USD.
- Respaldo JSON validado y registro de errores vacío.

## 1.5.14 (code 47)
- Textos migrados a `strings.xml`.
- Permiso y alarma de recordatorios verificados.
- Import JSON válido/inválido probado.
- Rotación, teclado y logcat revisados.

## 1.5.13 (code 46)
- Panel de métricas mensuales en Inicio.
- Export CSV e import CSV validados con archivos reales.
- Recordatorios y textos adicionales migrados.

## 1.5.12 (code 45)
- Registro local de errores y visor en Ajustes/Datos.
- Validación de exportación e importación CSV/JSON.
- Handler global de excepciones.

## 1.5.11 (code 44)
- Margen dinámico del botón Deshacer.
- Chips con `maxLines`/ellipsize e indicadores de scroll.
- Cancelación del hilo de tasas al cerrar la calculadora.
- Recursos huérfanos eliminados.

## 1.5.10 (code 43)
- Separación de listas corregida mediante `dividerHeight`.

## 1.5.9 (code 42)
- Animaciones de pulso/entrada corregidas.
- Diálogo de calculadora con `ScrollView`.
- Dock compacto y píldora ajustados.
- Estados pressed y consistencia visual mejorada.

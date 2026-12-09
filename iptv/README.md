# Actualización EXP-002C

0.1.2-experimental / código 3. [Informe de recuperación HLS](exp002c-hls-recovery.md).
Base EXP-002 conservada; EXP-002B continúa pendiente.

# Versión actual: 0.1.1-experimental / código 2 — EXP-002

La estabilización y sus resultados están en [exp002-stabilization.md](exp002-stabilization.md). Mantiene applicationId y certificado experimental de 0.1.0.

Los límites actuales son 16 MiB/30.000 entradas por lista; se omiten entradas incompatibles con informe. Reproducción horizontal y diagnóstico de errores ampliados. El documento siguiente describe la fase 1 original: sus límites y estado de orientación fueron actualizados por EXP-002. EXP-002B queda [planificado, sin iniciar](planned/EXP-002B-requisitos.md).

---

# MiFlix IPTV 0.1.0 — Fase 1 experimental

Aplicación Android independiente. `ar.com.miflix.iptv.experimental`, código 1,
Android 8.0/API26 mínimo, SDK34. No requiere desinstalar Mobile ni Admin.
No es una versión estable: falta validación física en Samsung.

## Aislamiento y build

Base de referencia: `feature/mobile-0.9.14-collections`,
`85671548a4a696f22eb4fcc408c7b801c4ad3065` (Mobile 0.9.14 / 38).
Rama: `experiment/iptv-phase1-m3u-channels`.
Sólo se añaden archivos bajo `iptv/`. Proyecto Gradle **standalone**: no se incluye
en settings del proyecto Mobile y no modifica app/, Admin, TV, Worker o producción.

Con JDK17 y SDK34, desde la raíz del checkout:

```bash
cd iptv
../gradlew testDebugUnitTest testReleaseUnitTest lintDebug lintRelease assembleDebug assembleRelease
```

También se puede abrir exclusivamente `iptv/` en Android Studio. La release del
proyecto es unsigned; la APK entregada se firma externamente con una clave nueva,
exclusiva de este experimento. No se utilizan credenciales Telegram, Google, Admin,
Cloudflare, TDLib ni otros certificados. El build debug local común usa su certificado
de desarrollo local: no asumir que podrá actualizar la APK de esta entrega.

## Arquitectura

- `Models.kt`: fuentes, canales, señales, correcciones y filtros. Identidad de canal
  separada de ubicación/URL y de proveedor. `epgId` conserva el tvg-id sin inventar EPG.
- `M3u.kt`: parser acotado UTF-8 de bibliotecas Extended M3U; no ejecuta directivas.
- `Directory.kt`: resolución exacta y conservadora usando metadatos públicos.
- `SafeNetwork.kt`: HTTPS para listas/directorio/logos; controles explícitos de protocolo
  y redirección también en cada petición de reproducción y segmento.
- `LibraryRepository.kt`: valida primero, calcula nueva biblioteca inmutable y escribe
  antes de publicarla en memoria. Fallos conservan la versión anterior.
- `AndroidLibraryStore.kt`: AtomicFile y exclusión mutua por ruta en el proceso.
- `IptvModel.kt`: ViewModel y corrutinas, IO fuera de Compose, una operación de biblioteca
  a la vez, cancelación antes del commit, caché de directorio durante siete días.
- `MainActivity.kt`: Compose Material3 oscuro, LazyColumn, búsqueda/filtros, fuentes,
  selector SAF, confirmación de eliminación, correcciones locales y elección de señal.
- `PlaybackScreen.kt` / `PlayerOwner.kt`: un único ExoPlayer; reemplazo, salida y ON_STOP
  liberan el anterior. Pantalla completa, controles táctiles, buffering y error sanitizado.
- `IptvApplication.kt`: un ImageLoader, imágenes bajo demanda; caché RAM16MiB/disco50MiB.

Biblioteca y directorio bajo noBackupFilesDir del nuevo applicationId, sin compartir
sesiones ni archivos con otras apps. Backup/transferencia deshabilitados explícitamente.
No se escribe en Cloudflare ni se consulta el catálogo audiovisual de MiFlix.
La caché temporal de logos está separada de la biblioteca duradera.

## Importación y límites

URL HTTPS, archivo elegido mediante Storage Access Framework (sin permiso general
de almacenamiento), o botón de lista argentina pública:
https://iptv-org.github.io/iptv/countries/ar.m3u

Administración por lista: agregar, renombrar, actualizar, habilitar/deshabilitar,
permiso HTTP y eliminación confirmada. Para actualizar archivos se vuelve a elegir
el archivo; la app no retiene un permiso permanente ni accede a otros archivos.
Una importación inválida no sustituye la biblioteca. Un error de actualización queda
en la fuente junto a su cantidad anterior. La consulta de directorio es opcional en
el sentido operativo: si falla, caché/identidades locales permiten importar igualmente.

Límites: 8MiB/lista, 20.000 señales/lista, 20 fuentes, 50.000 señales en biblioteca,
64MiB de estado persistido, 32KiB/línea, URLs hasta8192 caracteres. HTTP: conexión10s,
lectura15s, llamada30s por recurso. Directorio: hasta32MiB/recurso y100.000 filas.
La primera identificación puede tardar: descarga canales, logos y feeds, sin bajar
las imágenes de todos los canales. Cancelar deja la última biblioteca completa.

Se admiten #EXTM3U, #EXTINF, atributos entre comillas simples/dobles o sin comillas,
tvg-id/name/logo/country, group-title y #EXTGRP, BOM UTF-8 y CRLF. Calidad declarada
se extrae del nombre; nombres, grupo original y país declarado se conservan en Entry.
Los recursos HLS #EXT-X-* se reproducen como señales; **no** se importan como biblioteca.
Archivos vacíos, truncados, UTF-8 inválido, HTML, protocolos locales/ejecutables, URLs
con credenciales en autoridad y cabeceras añadidas con `|` se rechazan. Tokens en query
HTTPS se conservan privadamente; no se muestran ni registran en logs.
EXTVLCOPT/KODIPROP se ignoran: no se ejecutan ni reenvían cabeceras/scripts/licencias.

## Identificación fiable

1. ID exacto conocido de channels.json o pareja canal@feed **verificada** en feeds.json.
   No se adivinan sufijos ni se construyen IDs de directorio inexistentes.
2. Nombre/tvg-name y alias normalizados: sin acentos/caso ni sufijos técnicos HD/FHD/UHD/4K
   para comparar. Sólo un candidato único, con país cuando está disponible.
3. Ambigüedad o ausencia: ID UUID local provisional. El nombre original sigue visible.
   El usuario puede corregir nombre, logo y categoría sin cambiar la señal.

El país de lista es una pista para buscar nombres, no cambia un ID explícito reconocido.
Un tvg-country **declarado** contradictorio impide asignación automática por ID.
Un canal extranjero emitido en una lista argentina conserva el país de origen real.
IDs privados desconocidos se delimitan por fuente; no se presume que sean globales.
Sólo la identidad canónica verificada agrupa entre proveedores, conservando cada señal.
Entradas exactamente iguales pueden quitarse; coincidencias aproximadas no borran registros.

Al actualizar, TVG ID dentro de fuente o alias original único permiten conservar el
UUID aunque cambie la URL. URLs se usan sólo como localizador secundario de una versión,
nunca como ID permanente. Correcciones quedan por ID y sobreviven los cambios de URL.
Una identidad local corregida no se promueve/combina silenciosamente con otra global.
Si nombres sin ID cambian o hay homónimos múltiples con URLs distintas, no se pueden
reconciliar con certeza: se conservan correcciones huérfanas y se crean identidades nuevas;
la interfaz de reasociación/merge manual de esos casos queda para una fase posterior.

Categorías normalizadas: Noticias, Deportes, Cine, Series y entretenimiento, Infantil,
Música, Documentales, Internacionales, Otros. La categoría no participa en el ID.
Logos: lista HTTPS válida, directorio asociado, TV genérico. Una corrección manual
explícita prevalece y persiste. Si la imagen elegida falla, se intenta el logo del
directorio y luego el genérico. No bloquea el player. Algunos formatos de imagen no
admitidos por Coil básico (por ejemplo SVG) pueden terminar en el genérico.

## Contratos y licencias verificados

Consulta 2026-12-08 a fuentes oficiales, descargas reales y smoke de sus contratos:
- https://github.com/iptv-org/api — campos channels, logos, feeds, categories.
- https://iptv-org.github.io/api/channels.json — id/name/alt_names/country/categories.
- https://iptv-org.github.io/api/feeds.json — channel/id; pareja inequívoca canal@feed.
- https://iptv-org.github.io/api/logos.json — channel/feed/in_use/format/url.
- https://github.com/iptv-org/api/blob/master/LICENSE — Unlicense para API/datos.
- https://developer.android.com/media/media3/exoplayer/hls — HLS y códecs del dispositivo.
- https://developer.android.com/privacy-and-security/security-config — política de tráfico.

No se agregan esas listas completas al repositorio ni se presume que la API conceda
los derechos de marcas, imágenes o señales. Las listas/logos pertenecen a sus titulares;
la emisión puede estar geobloqueada, interrumpida o requerir autorización del usuario.
No se obtiene una EPG ni programación inventada. No se comprueban cientos de streams.

## Política HTTP y reproducción

La muestra pública argentina verificada incluye 64 URLs HTTP y162 HTTPS. Es necesaria
una excepción para hosts dinámicos: Android no permite una allowlist XML dinámica
por cada fuente. El manifest permite cleartext, **pero toda solicitud de la app** pasa
por clientes con controles de protocolo. Listas, directorio y logos son HTTPS-only;
reproducción/segmentos HTTP requieren permiso explícito individual de la fuente,
con advertencia y confirmación. El permiso nunca se activa por una lista importada.
No hay WebView, servidor local o fallback que pueda abrir archivos del dispositivo.
Se mantiene validación TLS del sistema y se rechazan redirecciones entre protocolos.

Media3 1.3.1 + exoplayer-hls y datasource-okhttp, sin actualizar versiones de la base.
HLS .m3u8 se declara expresamente; formatos progresivos estándar dependen del extractor
y de códecs Android. Extensiones ocultas, cabeceras especiales, DASH, DRM/licencias,
RTMP/UDP y decodificadores adicionales no se implementan en esta fase.
No hay reproducción en segundo plano, PiP, casting ni reintentos infinitos automáticos.
Fallo → error claro, reintento manual o elegir otra señal; disponibilidad sólo de la sesión.
Logs Media3 desactivados; no se registra cuerpo, URL completa, tokens ni error externo.

## Dependencias y pruebas

Compose BOM2024.02.00, Kotlin1.9.22/AGP8.2.2, Material3, Activity1.8.2, lifecycle2.7.0,
Coil2.6.0, Gson2.10.1, OkHttp4.12.0 y Media3/HLS/OkHttpDataSource1.3.1. KTX permite
ViewModel/cancelación y Coil logos. JUnit4, MockWebServer/TLS4.12 y Robolectric4.12.2
son sólo de prueba. No se heredan TDLib, Telegram o identidad Google del proyecto padre.

Resultados, certificado y hashes: `phase1-validation.md` y `diagnostics/phase1/`.
Pruebas JVM incluyen parser, 20.000 filas, reconciliación de 5.000 canales, IDs ambiguos,
fuentes independientes, filtros, actualización fallida y escrituras fallidas, correcciones,
persistencia, HTTPS local real con certificado sintético, 401/403/404/429/500, timeout,
redirecciones, permiso HTTP, AtomicFile interrumpido, parser HLS real de Media3 y creación/
liberación de ExoPlayer bajo Robolectric. No equivalen a video decodificado en Samsung.

## Primera prueba Samsung

1. Instalar la APK experimental junto a Mobile y Admin; no desinstalar ni borrar datos.
2. Abrir Listas → Probar lista pública argentina. Esperar la identificación inicial.
   Comprobar nombres/logos/grupos; los desconocidos deben decir Identidad local.
3. Abrir un canal y elegir una señal HTTPS. Verificar video, audio, buffering/error y
   controles. Volver, elegir otro canal y enviar a background: no debe continuar audio.
4. Para HTTP: confirmar permiso sólo de esa lista y repetir con una señal HTTP autorizada.
5. Agregar segunda URL HTTPS o archivo M3U sintético autorizado. Filtrar, buscar y renombrar.
6. Corregir un canal; actualizar con URL de stream distinta e ID/alias estable. Confirmar
   que mantiene identidad y correcciones. Probar actualización inválida conservando anterior.
7. Deshabilitar una lista; eliminarla con confirmación y comprobar las demás.
8. Cerrar/reabrir; verificar listas/filtros/correcciones. Comprobar Mobile/Admin intactos.
9. Registrar canal probado, tipo de red, éxito/error y modelo Samsung, sin compartir tokens.

## Integración futura, no realizada

Extraer modelos/parser/resolución/repositorio como biblioteca Kotlin; mantener adapters
Android y pantalla/ExoPlayer aislados. Después de validación física, acordar namespace de
almacenamiento, migración opt-in y navegación Mobile. No modificar el catálogo audiovisual
ni poner fuentes IPTV privadas en Cloudflare por esa integración. EPG y resolución manual
de ambigüedades son fases separadas. Nunca declarar estable esta APK sólo por compilar.

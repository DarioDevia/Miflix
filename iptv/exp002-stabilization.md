# IPTV-EXP-002 — estabilización 0.1.1-experimental

Fecha: 2026-12-09. Candidata experimental, pendiente de Samsung Galaxy A21s.

## Base y alcance

Base obligatoria comprobada en GitHub: `experiment/iptv-phase1-m3u-channels`,
`9783aa53a015712cab93db35a9a5b64bdb689d85` (0.1.0/código1).
Rama de trabajo: `fix/iptv-exp002-stabilization`.
Nueva versión: `0.1.1-experimental`, código2, `ar.com.miflix.iptv.experimental`, minSdk26.
No se fusionan ramas ni se modifica app/, Admin, TV, Windows, TDLib, Worker o producción.

EXP-002B no se implementó. Su prompt íntegro se conserva en
[planned/EXP-002B-requisitos.md](planned/EXP-002B-requisitos.md), pendiente de autorización.
Hallazgo confirmado y conservado: cambiar filtros reescribe toda la biblioteca JSON;
la evaluación de SQLite/índices/paginación/catálogo personalizado corresponde a esa fase.
No se introduce ahora una migración de almacenamiento ni nuevas dependencias.

## Importador: causa, cambios y compatibilidad

El parser original rechazaba una lista entera al encontrar una entrada incompatible.
Se reprodujo con el archivo original IPTV-Mundial.m3u (SHA-256
46669455311ebe9bd86eee4c5b1e9a16be73a2f8cf347da2898d9c18ce891677):
11.465 entradas, 2.621.240 bytes; incluye12 RTMP y2 SRT. No superaba los límites de
8MiB/20.000 de la versión anterior: su rechazo no era una prueba de falta de RAM.

Se descargó la referencia actual de Free-TV desde
https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8 .
La base también la rechazaba. Muestra:2.190 entradas y585.656 bytes;3 RTMP y6
marcadores [NO PUBLIC STREAM]. Se identificó que su cabecera extendida con URLs EPG
es válida; no se descargan esas guías ni se ejecutan atributos/directivas especiales.

Ahora cada entrada incompatible/incompleta se omite con una razón controlada y número
de línea. El resumen persiste por fuente y se ve en Listas: declaradas/aceptadas,
omitidas, duplicadas y opciones de otros reproductores no aplicadas. Hasta20 ejemplos
sin nombres, URLs, tokens o cuerpos. Sólo duplicados de entradas exactamente iguales
se quitan. No se habilitan RTMP/SRT/UDP/RTSP, cabeceras de autenticación ni DRM.

Los errores globales (cabecera incorrecta, UTF-8 inválido, archivo excesivo o un manifiesto
HLS en lugar de biblioteca) siguen rechazándose. Si no queda ninguna señal compatible,
no se sustituye la lista anterior. Un archivo mixto ya no aborta por una sola señal.
Cancelación del parser comprueba Job/interrupción entre líneas, sin publicar resultados
parciales. Cancelación de red sigue abortando la llamada activa del Fetcher.

Límites explícitos nuevos:16MiB y30.000 entradas declaradas/lista. Permiten pruebas de
25.000 sin desactivar controles. Permanecen20 fuentes,50.000 señales totales y64MiB
máximo de JSON privado. No se promete que esos máximos sean fluidos en A21s sin medirlo.
Resumen opcional nuevo en Source, mismo formato raíz version1 y mismos nombres de
archivos. Lectura anterior sin ese campo, IDs, permisos HTTP, filtros y correcciones
se prueban. Persistencia atómica y reglas de reconciliación se conservan.

### Pruebas con los archivos reales (sin reproducir sus señales)

- Mundial original:11.451 aceptadas,14 omitidas por protocolo,0 duplicadas.
- Free-TV:2.181 aceptadas,9 omitidas (3 protocolo,6 sin señal pública),0 duplicadas.

Son descargas/parseo de referencias públicas, no verificación de disponibilidad ni
de autorización de cada emisión. Los archivos completos no entran al repositorio/APK.
Resultados exactos: diagnostics/exp002/public-import-results.txt .

## Reproductor e investigación HLS

Antes había errores genéricos y un cliente con callTimeout30s aplicado tanto a importación
como a multimedia. Se demostró con servidor local y tiempos reducidos que un límite
**total** corta una respuesta progresiva continua aunque haya lecturas activas.
El cliente multimedia ahora usa callTimeout0, con conexión10s y lectura15s sin cambios.
Importaciones/directorio conservan llamada30s. No se aumenta indiscriminadamente la
espera ni se modifican buffers/bitrate/reintentos Media3 sin evidencia.

Esto corrige un riesgo cierto de streams progresivos de larga duración; **no demuestra
que sea la causa de los cortes HLS observados por el propietario**. HLS suele usar
peticiones separadas por manifiesto/segmento. No se dispone de traza del A21s que permita
atribuir sus cortes a red, servidor, ventana en vivo, códec o protocolo.

Se agrega diagnóstico en pantalla con:
- Código numérico Media3 y HTTP real, cuando esté en la cadena de causas.
- HTTP301/401/403/404/410/429/5xx, DNS, conexión, TLS, timeout, formato y decodificación.
- Último error de carga por manifiesto HLS, segmento o clave/recurso; número de errores.
- Estado del player, buffer en milisegundos y detección de contenido en vivo.

No se infiere HTTP200 por ausencia de error. Errores de carga recuperables se muestran
como último evento, separados del error fatal. No se registran URLs, cabeceras, cuerpos,
mensajes externos o credenciales. Los logs Media3 siguen desactivados.
Para ERROR_CODE_BEHIND_LIVE_WINDOW se explica la ventana HLS y se ofrece **Volver al
directo**: seekToDefaultPosition/prepare sobre el mismo player, manual y sin bucles.
Los demás fallos permiten reintentar o elegir otra señal. No hay conmutación automática.
HTTPS, permiso HTTP por fuente y restricciones de redirección permanecen intactos.

Fuentes oficiales y contrato de la versión usada:
- https://developer.android.com/media/media3/exoplayer/live-streaming (ventana, errores y retorno al directo).
- OkHttp4.12.0 OkHttpClient.callTimeoutMillis y Builder.callTimeout, verificados contra el artefacto local y test HTTP real;0 deshabilita sólo el plazo total.

## Orientación y ciclo de vida

Entrar al reproductor solicita SENSOR_LANDSCAPE; al salir vuelve a PORTRAIT. UI vertical
fuera del player. El video ocupa la ventana con controles superpuestos y barras del
sistema ocultables. Se mantiene orientación/screenSize en configChanges para que el
giro no destruya Activity; remember/DisposableEffect se identifican por señal/reintento,
no por orientación. Un giro no solicita recrear ni liberar ExoPlayer. ON_STOP real sí
libera; se excluyen cambios de configuración. Salida/reintento/cambio de señal conservan
un solo propietario. PlayerView mantiene la pantalla encendida mientras está visible;
al retirarlo se libera esa condición. No se añade reproducción en segundo plano.

Prueba Robolectric: solicitudes de orientación y un ExoPlayer real conservado hasta
liberación explícita. No es una prueba de video continuo ni de giros físicos en Samsung.
Deben comprobarse sensores, renderizado, controles y ausencia de saltos en el teléfono.

## Validación automatizada

| Verificación | Resultado |
|---|---|
| testDebugUnitTest |94 aprobadas,0 fallos/errores/omitidas |
| testReleaseUnitTest |94 aprobadas,0 fallos/errores/omitidas |
| lintDebug / lintRelease |0 errores,6 advertencias por variante |
| assembleDebug / assembleRelease |BUILD SUCCESSFUL |
| Firma APK final |v2/v3 válidas, mismo certificado0.1.0 |
| zipalign / CRC / payload / identidad |correctos |

79 casos anteriores conservados +15 nuevos (188 ejecuciones de94 casos únicos).
Se adapta una expectativa del parser: URL sin EXTINF y sin ninguna señal válida ahora
termina en IllegalArgumentException controlada. No se eliminan casos para lograr aprobación.
Nuevos: listas mixtas, informe sin secretos, ejemplos acotados, cabeceras Free-TV, filas
malformadas/dangling, cancelación del parser,25.000 filas, diagnóstico HTTP anidado,
DNS/TLS/timeout/conexión, ventana HLS, manifiesto/códec, orientación/owner, JSON anterior
con cambio de URL/corrección intacta y reproducción continua frente al plazo total.
Servidores TLS locales y datos sintéticos; no se escriben datos en Cloudflare.

Advertencias: ObsoleteLintCustomCheck (ciertos checks de terceros Compose se omiten por
API incompatible), UnusedAttribute de dataExtractionRules para API31+, GradleDependency,
MonochromeLauncherIcon y dos SourceLockedOrientationActivity. Estas últimas derivan de
la orientación horizontal/vertical solicitada expresamente; no se suprimen. Sin cambios
de versiones/dependencias para silenciar Lint.

Comando equivalente desde iptv/, JDK17/Gradle8.2/SDK34:

```bash
../gradlew testDebugUnitTest testReleaseUnitTest lintDebug lintRelease assembleDebug assembleRelease
```

Se ejecutó con configuración de proxy/truststore y firma debug desde init externo.
Release alineada/firmada fuera del repositorio. La pasada final recompiló las fuentes
modificadas y reejecutó tests/Lint/ensamblados afectados. No se presentan resultados de
0.1.0 como si fueran una prueba de esta candidata.

### Ensayo de listas extensas, JVM -Xmx256m

Una pasada por tamaño, datos sintéticos, directorio vacío y archivos temporales. JIT/GC,
cachés y filesystem del entorno influyen; no son tiempos A21s, picos de RAM o FPS.

| Entradas | Parseo ms | Identificar/persistir ms | JSON bytes | Canales conservados |
|---:|---:|---:|---:|---:|
| 250 | 108.02 | 87.08 | 175023 | 250 |
| 2500 | 58.12 | 126.49 | 1766525 | 2500 |
| 10000 | 196.84 | 229.54 | 7091527 | 10000 |
| 15000 | 102.80 | 239.45 | 10681527 | 15000 |
| 25000 | 165.67 | 401.41 | 17861527 | 25000 |

La reescritura al cambiar filtros permanece como hallazgo pendiente de002B, no como una
optimización incluida. Tampoco se incorpora Mi catálogo, idiomas, selección masiva,
SQLite/Room, disponibilidad persistida, Xtream Codes ni EPG.

## Firma, instalación y entrega

Certificado experimental original, comparado con la APK0.1.0 previamente entregada:
`B7B62CB9EFC111FC0A7B5792EE187C7C2D7CDA181BC887B9F72D94786A521D41`

APK0.1.1 SHA-256:
`98772506524cd176d34781950c140297ea4eabc30a2683b29fdc2be4ed20c0da`

Tamaño:9327475 bytes. Misma aplicación, código2>1, minSdk26. Release payload
sin debuggable/testOnly, firma v2/v3, zipalign/CRC y comparación de entradas con unsigned.
Clases ExoPlayer/HLS presentes; sin TDLib/clases Mobile/Admin/archivos de firma.
Escaneo acotado de marcadores secretos aprobado, no detector universal de secretos.
No se generó otra clave ni se subió material privado a GitHub. Conservar el respaldo de
firma experimental existente para futuras actualizaciones. La compatibilidad de paquete
está verificada; la actualización y conservación real en Samsung siguen pendientes.

## Protocolo Galaxy A21s

1. Anotar listas/correcciones existentes; instalar como actualización sin desinstalar ni
borrar datos. Verificar versión0.1.1 y que listas, filtros y correcciones sigan presentes.
2. Importar el archivo mundial original y la URL raw de Free-TV indicada arriba. Revisar
aceptadas/omitidas y causas en Listas. No esperar reproducción de RTMP/SRT/sin señal pública.
3. Elegir una señal HTTPS autorizada conocida, abrir video: debe entrar horizontal. Rotar
normal/invertido y comprobar continuidad de video/audio. Volver: UI vertical y audio detenido.
4. Probar controles ocultables, formato de pantalla, buffering, pausa/reanudar y reproducción
prolongada más de30s. Probar background/retorno: detenida, con reintento explícito.
5. Ante corte, abrir Diagnóstico y registrar sólo códigos/tipo/etapa/buffer. No enviar URLs
ni tokens. Si aparece ventana HLS, probar Volver al directo; no atribuir otros errores a eso.
6. Probar fallo de red/HTTP con una fuente autorizada o sintética; verificar error claro,
cancelación/reintento y conservación de la biblioteca. No hacer sondas masivas de señales.
7. Actualizar una lista manteniendo tvg-id/alias y cambiando URL; revisar correcciones e IDs.
Después probar actualización inválida, que debe preservar la última versión válida.
8. Cerrar/reabrir y confirmar datos. Verificar que Mobile/Admin sigan instalados e intactos.

No declarar estable hasta la validación del propietario. EXP-002B requiere autorización
expresa posterior; sus requisitos íntegros se mantienen en planned/EXP-002B-requisitos.md.

# IPTV-EXP-002C — Recuperación HLS 0.1.2-experimental

## Base y alcance

Base de EXP-002 confirmada en GitHub: `fix/iptv-exp002-stabilization`, commit
`55c600100707927796cc221dc84d1b26e5a4abaf` (árbol `02712d6693513f42e1721b87d978f34179b138a3`).
Nueva rama: `fix/iptv-exp002c-hls-recovery`. Exclusivamente `iptv/`.
Versión 0.1.2-experimental, código 3 (anterior 0.1.1-experimental, código 2),
applicationId `ar.com.miflix.iptv.experimental`, minSdk 26 / Android 8.0, target 34.
Media3 **1.3.1**, Kotlin, Compose y todas las dependencias sin actualizaciones.
Sin migraciones ni escrituras nuevas de biblioteca. EXP-002B sigue pendiente.
El commit final se identifica en la entrega y en el comentario del ZIP de fuentes.

## Evidencia física recibida, no realizada por Work

Muestra del propietario en Samsung Galaxy A21s con 0.1.1:

| Canal | Observación |
|---|---|
| Canal 26 Argentina | Reproduce; READY=3, buffer 16874 ms, live=true, cero cargas fallidas |
| Telefe Internacional | Reproduce; READY=3, buffer 7490 ms, live=true, cero cargas fallidas |
| Sony Channel Argentina | Error 1002, posición -00:12 / 00:24, recuperación antes manual |
| Discovery Latin America South | HTTP 404, código 2004; nueve errores, manifiesto |
| TNT Series y MTV Latin America | HTTP 403, código 2004; cuatro errores cada uno, manifiesto |
| A24 | Código 2001, conexión; cuatro errores |

Horizontal confirmado por el usuario. No representa disponibilidad del catálogo.
No se probaron nuevamente estas señales ni se realizaron conexiones masivas.

## Contratos oficiales y política

Fuentes consultadas:
- https://developer.android.com/media/media3/exoplayer/live-streaming
- https://raw.githubusercontent.com/androidx/media/1.3.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/upstream/DefaultLoadErrorHandlingPolicy.java
- https://raw.githubusercontent.com/androidx/media/1.3.1/demos/main/src/main/java/androidx/media3/demo/main/PlayerActivity.java

Se revisó el código **etiquetado 1.3.1**, además de la guía actual. La guía actual
contiene APIs Compose posteriores que **no** se incorporaron. La política original
admite tres reintentos (seis para progressive live), retardo hasta 5 s y fallback
para 403/404/410/416/500/503. La nueva política utiliza el Loader de Media3, sin
segundo bucle HTTP a nivel de pantalla y sin fallback automático de variante.

| Causa | Comportamiento nuevo |
|---|---|
| 1002, detrás de ventana | `seekToDefaultPosition`, intención de reproducción conservada, `prepare` sobre el mismo reproductor |
| 401 / 403 | Ningún reintento ni fallback automático; mensaje explícito de acceso rechazado |
| 404 / 410 en manifiesto u otro recurso | Sin reintento automático |
| 404 / 410 en segmento multimedia | Un reintento tras 1 s; no se fuerza un salto al directo por un mero 404 |
| 429 | Un reintento: Retry-After segundos o fecha HTTP; mínimo 5 s, predeterminado 30 s. Si supera 5 min, detener en lugar de adelantar el plazo |
| 500 / 502 / 503 / 504 | Hasta tres reintentos por carga: 1, 2 y 4 s |
| Red / DNS / timeout | Hasta tres reintentos por carga: 1, 2 y 4 s, salvo errores terminales de la política original |
| Formato/parsing no recuperable | Mantiene condición terminal de Media3 |
| Otros HTTP | No insistir automáticamente |

Los límites son por tarea Loader; el error fatal no inicia otro ciclo HTTP desde
Compose. Las recargas normales de una playlist activa no son reintentos. El
usuario puede reintentar explícitamente una sesión terminada.

OkHttp 4.12 puede repetir internamente un **503 + Retry-After: 0** aun con
`retryOnConnectionFailure(false)`. El cliente exclusivo de reproducción aplica un
piso de 1 s a ese encabezado exacto, para impedir su repetición inmediata y dejar
el reintento a Media3. Prueba local cuenta una sola solicitud de transporte.
Los otros encabezados y el estado HTTP se conservan. No afecta importaciones ni
metadatos. No se modifican validación TLS ni permisos de HTTP de cada lista.

### Recuperación 1002

Máximo **tres intentos por sesión de canal**, sin reiniciar contador al llegar a
READY; intervalo mínimo **15 s** entre inicios. Primer intento sin espera. Una
sola tarea pendiente, cancelada al salir, cambiar señal o detener reproducción.
Un error distinto de 1002 cancela el salto pendiente. No se reanuda una pausa que
el usuario realizó durante la espera. Cada inicio, espera, resultado READY,
error y cancelación queda en historial acotado. READY es disponibilidad, no una
prueba de fotogramas ni de estabilidad prolongada. Tras 20 s sin READY se vuelve
a ofrecer el botón manual; no se inicia una tormenta de nuevos intentos.

El botón «Volver al directo» se conserva. Las recuperaciones no crean otro
ExoPlayer. Liberación, cancelación de Loader/DataSource y propietario único se
mantienen en cambio de señal/salida/segundo plano. La rotación configurada en
EXP-002 conserva el mismo reproductor. No se promete audio de fondo.

## Diagnóstico y pantalla

Diagnóstico cerrado por defecto, abierto sólo mediante botón; diálogo desplazable
con «Copiar» y «Cerrar». Copia sólo datos técnicos, no títulos, URLs, cuerpos,
cabeceras, mensajes de excepción ni parámetros de acceso. Calidad declarada sólo
si coincide con etiquetas técnicas permitidas. Historial máximo 40 entradas.

Incluye código/nombre de estado, código/nombre de último error fatal Media3,
HTTP observado, tipo de último recurso, tiempo hasta primer fotograma renderizado,
tiempo de `isPlaying`, eventos/duración de BUFFERING (incluye arranque), fotogramas
descartados, cargas fallidas, reintentos programados y ejecutados con resultado,
recuperaciones, resolución efectiva, buffer, distancia al directo cuando exista
y heap Java aproximado (no memoria nativa completa).
No inventa un HTTP 200 ni confunde READY con reproducción visible. Un reintento
cancelado antes de resultado puede estar programado sin figurar como ejecutado.
Los contadores son de sesión y se reinician con reintento manual que crea sesión.

«HTTP autorizado» se reemplazó por «Permiso local de conexiones HTTP sin cifrar».
No significa autorización del proveedor. Causas detectables: DNS, TLS, timeout,
sin ruta, rechazo ECONNREFUSED cuando existe errno estructurado y conexión genérica.
Un código 2001 sin causa detallada no permite afirmar cuál de ellas ocurrió.

Controles nativos táctiles, timeout 3 s, toque para volver a mostrar; barra superior
ligada a su visibilidad. Video FIT, conserva proporción sin recorte/stretch.
EN VIVO aparece con controles; LIVE sin desplazamiento oculta progreso/tiempos y
saltos. DVR requiere timeline live + seekable + duración válida: se identifica como
«ventana DVR», no duración total. VOD seekable mantiene controles útiles. Con
posición negativa o duración desconocida se oculta tiempo/progreso. Indicador
breve durante recuperación y error claro tras agotar intentos.

## Comparación y límites

| 0.1.1 EXP-002 | 0.1.2 EXP-002C |
|---|---|
| 1002 requiere pulsar botón | Recuperación automática limitada y botón alternativo |
| Reintentos/fallback estándar | Política explícita por HTTP y recurso |
| Diagnóstico de buffer/errores | Tiempos, resolución, frames, recuperación e historial copiable |
| Controles nativos genéricos | Diferencia live/DVR/VOD, oculta tiempos inválidos |
| Firma y biblioteca existentes | Misma firma, almacenamiento y esquema |

No se ajustan arbitrariamente buffers, latencia objetivo, bitrate, códecs o
velocidad de directo. No se prometen mejoras de tiempo de arranque/memoria en el
teléfono sin medirlas allí. La raíz de cada fallo HLS depende del proveedor/red;
las pruebas no convierten 403/404 en señales disponibles. No se implementan EPG,
Xtream, catálogo inteligente, failover de fuentes ni mecanismos de evasión.
No se modifican otras aplicaciones, Worker, TDLib o producción; sin merge.

## Verificación y pruebas

Comando equivalente ejecutado en el proyecto independiente `iptv/`:

```
../gradlew testDebugUnitTest testReleaseUnitTest lintDebug lintRelease assembleDebug assembleRelease
```

En Work se invoca Gradle 8.2 / JDK17 / SDK34 con wrapper externo para proxy,
truststore del sistema y caché existente; un init externo configura el certificado
IPTV únicamente para pruebas/debug. Release se alinea y firma después con el
certificado experimental original, fuera del repositorio. Nunca se publican claves.

Resultados exactos y SHA de la APK se guardan en `diagnostics/exp002c/verification.json`.
Pruebas nuevas: política real Media3 y Retry-After, 401/403, manifiesto vs segmento
404/410, 429, 5xx, red/parsing, intervalos/cap de 1002, pausa, orden seek/prepare,
cambio de canal, salida, deadline, cancelación por nuevo error, clasificación,
telemetría, transporte 503 local y ExoPlayer real con manifiesto 403 simulado.
Se conservan los 94 casos de EXP-002 sobre importación extensa, identidad,
AtomicFile, persistencia, actualizaciones/correcciones y liberación del reproductor.
Robolectric no sustituye decodificación física ni pruebas reales de orientación.
La primera corrida detectó anotaciones UnstableApi ausentes (corregidas); una
prueba detectó el reintento 503 interno de OkHttp (corregido, sin suprimir el test).

## Samsung Galaxy A21s — validación pendiente

1. Instalar **encima** de 0.1.1, sin desinstalar ni borrar datos; comprobar listas,
   filtros y correcciones manuales. Abrir/cerrar y volver a comprobar persistencia.
2. Canal 26 y Telefe: medir primer fotograma y reproducción 20–30 min; copiar
   diagnóstico al inicio/final, observar memoria y descartes, sin cambiar buffers.
3. Sony o una señal autorizada con ventana corta: provocar pausa/red interrumpida
   suficiente; comprobar salto automático al directo, límite de tres intentos y
   alternativa manual. No confundir READY con video visible.
4. Probar pérdida/restitución breve de Wi-Fi y cambio de canal durante reconexión;
   no debe escucharse/reaparecer señal anterior. Salir durante espera y reabrir.
5. Si persisten 403/404, comprobar error claro y ausencia de insistencia; el acceso
   sólo puede resolverlo el proveedor o una fuente autorizada válida.
6. Ocultar/mostrar controles con toque; diagnóstico oculto inicialmente, copia
   sin credenciales, EN VIVO, DVR si existe, sin posiciones negativas visibles.
7. Rotar horizontal/retornar vertical, comprobar continuidad, relación original de
   aspecto y un único audio/reproductor. Registrar fallos con diagnóstico.

**Experimental. No estable hasta confirmación física del propietario.**

## Archivos de esta entrega

- `build.gradle.kts`: versión y código.
- `src/main/java/ar/com/miflix/iptv/PlaybackRecovery.kt`: política Loader y recuperación 1002 acotada.
- `src/main/java/ar/com/miflix/iptv/PlaybackTelemetry.kt`: métricas y clasificación live/DVR/VOD.
- `src/main/java/ar/com/miflix/iptv/PlaybackScreen.kt`: integración, controles y copia del diagnóstico.
- `src/main/java/ar/com/miflix/iptv/PlaybackDiagnostics.kt`: causas de conexión distinguibles.
- `src/main/java/ar/com/miflix/iptv/SafeNetwork.kt`: control de reintentos de transporte exclusivo de reproducción.
- `src/test/java/ar/com/miflix/iptv/RecoveryTest.kt` y `NetworkTest.kt`: pruebas nuevas.
- `README.md`, este informe y `diagnostics/exp002c/`: documentación y evidencia verificable.

## Resultados finales comprobados

- Debug: **116 pruebas**, 0 fallos, 0 errores, 0 omitidas.
- Release: **116 pruebas**, 0 fallos, 0 errores, 0 omitidas.
- 116 casos distintos (94 previos + 22 nuevos), 232 ejecuciones entre variantes.
- `lintDebug`: **0 errores, 7 advertencias**; `lintRelease`: **0 errores, 5 advertencias**.
- Advertencias: algunos checks externos de Compose incompatibles y omitidos,
  atributo API31 con min26, bloqueo vertical solicitado (dos lugares), icono sin
  monocromo; debug además informa dos dependencias lifecycle más recientes.
  No se desactivaron checks ni se actualizaron dependencias para silenciarlos.
- `assembleDebug` y `assembleRelease`: correctos. Corrida final: BUILD SUCCESSFUL,
  93 tareas (20 ejecutadas, 73 al día), 1m 7s.
- APK release firmada, no debuggable ni testOnly; zipalign, CRC y payload contra
  release sin firmar correctos. Clases ExoPlayer y HLS presentes; sin clases de
  otras apps MiFlix/TDLib. Escaneo de marcadores conocidos en todos los archivos
  APK aprobado; no es una garantía universal de ausencia de secretos.
- Certificado SHA-256 original experimental preservado:
  `B7B62CB9EFC111FC0A7B5792EE187C7C2D7CDA181BC887B9F72D94786A521D41`.
- Firma **v2 y v3 verificadas**, mismo certificado real que APK 0.1.1 recibida.
- APK: 9.343.859 bytes; SHA-256
  `e02a08772fd80e72a05ee1fe06294263bfce2557f918b9438f94078dadbe73ca`.

La instalación compatible conserva ID y firma e incrementa código 2→3; no exige
borrar datos. La actualización efectiva sobre el dispositivo y la continuidad
prolongada quedan pendientes de la prueba Samsung. No se declara estable.

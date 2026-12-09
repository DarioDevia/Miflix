# MiFlix IPTV 0.1.0 experimental — verificación de Fase 1

Base: `85671548a4a696f22eb4fcc408c7b801c4ad3065`, rama
`experiment/iptv-phase1-m3u-channels`. Proyecto independiente bajo `iptv/`.
La rama sólo añade `iptv/`; no modifica Mobile/app, Admin, TV, Worker ni producción.
No se hace merge. Arquitectura, formatos, límites, política HTTP y protocolo Samsung: README.md.

| Validación | Resultado |
|---|---|
| Unitarias/integración debug | 79 aprobadas; cero fallos, errores u omitidas |
| Unitarias/integración release | 79 aprobadas; cero fallos, errores u omitidas |
| Lint debug/release | 0 errores; 4 advertencias en cada variante |
| assembleDebug / assembleRelease | BUILD SUCCESSFUL |
| APK final | release de diagnóstico firmada; no debuggable/testOnly |
| Identidad | ar.com.miflix.iptv.experimental / código1 / minSdk26 |
| Firma / alineación / integridad | apksigner v2/v3, zipalign y CRC correctos |
| Reproducción física Samsung | Pendiente; no se afirma realizada |

Los 79 son casos únicos, ejecutados en dos variantes (158 ejecuciones), no 158 casos distintos.
Las pruebas incluyen TLS local real/servidor simulado, errores, timeout/cancelación,
parser HLS y liberación de ExoPlayer real bajo Robolectric; no decodificación de video.
Parser: 20.000 filas y límite; repositorio: actualización de 5.000 canales con IDs y
correcciones intactos. AtomicFile: stream interrumpido y recuperación de última escritura.
Las suites Mobile de referencia se habían ejecutado en la preparación (272 por variante);
no se reescribieron ni se presenta aquella ejecución como prueba física de IPTV.

El smoke de contratos públicos descargados leyó32.069 canales,45.676 feeds y35.925 logos;
lista argentina226 señales,226 identidades resueltas,217 canales canónicos,64 HTTP/162 HTTPS.
No se hicieron226 conexiones de reproducción. No se empaqueta esa lista ni se garantiza
que siga igual al instalar. Antes de añadir feeds.json había43 coincidencias conservadoras;
se verificó el contrato oficial canal@feed y se agregó su correspondencia real, sin adivinar.

Advertencias Lint: ObsoleteLintCustomCheck (checks de terceros Compose con APIs incompatibles,
algunos se omiten), UnusedAttribute, GradleDependency y MonochromeLauncherIcon. No son errores
ni se resolvieron actualizando dependencias. El primer ensayo de reglas de backup tenía un
dominio que Lint8.2 no admite; fue corregido y se reejecutaron los checks sin suprimirlos.
El arnés externo del smoke requirió completar su classpath de Okio; no fue un fallo de APK.

Comando equivalente desde iptv/, Gradle8.2/JDK17/SDK34:

```bash
../gradlew testDebugUnitTest testReleaseUnitTest lintDebug lintRelease assembleDebug assembleRelease
```

Se usó un init script externo para proxy/truststore de tests y firma debug exclusiva,
sin poner claves en Gradle/fuentes. Se ejecutó una pasada desde clean y luego se repitieron
los checks afectados por los cambios finales. Salidas verificadas contra el código final.
La release unsigned se alineó y firmó con apksigner; las entradas descomprimidas coinciden
con su payload original. Media3 ExoPlayer/HLS presente. Sin .so/TDLib ni clases Mobile/Admin.
Escaneo acotado: sin contenedores de firma ni marcadores sintéticos/clave de firma en DEX;
no equivale a detectar todo secreto posible. No hay listas privadas ni tokens en commits.

## Firma y actualización

Clave nueva **exclusiva experimental**, conservada privadamente fuera del repositorio.
No es la firma de Mobile/Admin/TV y no se utiliza para producción. La APK se instala al lado
de aquellas apps y no comparte sus datos. Guardar la clave experimental para actualizaciones:
mismo applicationId y certificado, incrementando versionCode. Una firma distinta requeriría
desinstalación y perdería la biblioteca local; no hacerlo para actualizar.

Certificado SHA-256:
`B7B62CB9EFC111FC0A7B5792EE187C7C2D7CDA181BC887B9F72D94786A521D41`

APK SHA-256:
`c2e65d2f82e71550d09b6fbef14c525889d52dd4b83ba0276e3f3284ef57c3a4`

Tamaño: 9315131 bytes. Archivo: MiFlix-IPTV-0.1.0-experimental.apk.

## Prueba inicial Samsung

Instalar junto a Mobile/Admin sin desinstalar. Listas → Probar lista pública argentina;
esperar la identificación; revisar nombres/logos/categorías. Elegir primero señal HTTPS,
verificar video/audio, cambiar de canal, salir y volver. HTTP exige permiso explícito por
lista. Agregar segunda URL/archivo autorizado; filtrar, renombrar y corregir un canal.
Actualizar manteniendo tvg-id/alias pero cambiando URL, y luego con archivo inválido:
comprobar identidad/corrección y conservación de versión anterior. Deshabilitar/eliminar
una fuente con confirmación; revisar que otra no cambie. Cerrar/reabrir, revisar datos y
filtros. Probar interrupción de red y Cancelar. Comprobar Mobile/Admin intactos.

Límites: EPG pendiente, sin DRM/Telegram/cabeceras especiales/RTMP/DASH, sin segundo plano.
Códecs y disponibilidad dependen de señal y dispositivo. Algunos logos SVG pueden mostrar
fallback. Nombres sin ID que cambian ambiguamente no se reasocian automáticamente: se
conservan correcciones huérfanas, con UI de reasociación pendiente. HTTP requiere excepción
de manifest por hosts dinámicos, restringida adicionalmente por cliente y consentimiento.
No se declara estable hasta recibir validación física.

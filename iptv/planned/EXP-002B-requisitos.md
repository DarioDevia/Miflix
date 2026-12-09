> PLAN CONSERVADO ÍNTEGRAMENTE. EXP-002B no está implementado ni autorizado para comenzar.
> La referencia a una base EXP-002 se resolverá con la entrega real 0.1.1 y su commit, después de la validación/autorización del propietario.
> Hallazgo confirmado en la base 0.1.0: cambiar filtros serializa y reescribe toda la biblioteca. Evaluar almacenamiento/índices/consultas para la fase 002B; no se migra a SQLite en EXP-002.

# MiFlix IPTV — IPTV-EXP-002B
## Importación masiva, clasificación inteligente y catálogo personalizado

### 1. Objetivo

Implementar un sistema eficiente de importación, identificación, clasificación, filtrado y selección personalizada de canales IPTV, capaz de manejar listas de más de 10.000 señales sin comprometer el rendimiento de dispositivos Android modestos.

El usuario debe poder importar una lista mundial completa y seleccionar automáticamente los canales de su interés, sin clasificarlos individualmente.

### 2. Base de desarrollo

Repositorio:

https://github.com/DarioDevia/Miflix

Proyecto independiente:

`iptv/`

Rama experimental original:

`experiment/iptv-phase1-m3u-channels`

Commit original:

`9783aa5`

ApplicationId:

`ar.com.miflix.iptv.experimental`

Utilizar como base la última versión experimental verificada que incluya las correcciones de IPTV-EXP-002.

Verificar e informar el commit exacto antes de modificar código.

Conservar la firma experimental, la compatibilidad con Android 8.0 y los datos existentes del usuario.

No sobrescribir ni revertir las correcciones realizadas en versiones anteriores.

### 3. Fuentes de referencia

Utilizar como material de investigación y pruebas de importación:

**IPTV-org mundial**

https://iptv-org.github.io/iptv/index.m3u

**IPTV-org Argentina**

https://iptv-org.github.io/iptv/countries/ar.m3u

**IPTV-org Español**

https://iptv-org.github.io/iptv/languages/spa.m3u

**Free-TV/IPTV**

https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8

También se dispone del archivo original `IPTV-Mundial.m3u`, descargado por el usuario.

El análisis preliminar de esta lista informó más de 11.000 señales, múltiples categorías, variantes de canales, logos y atributos adicionales.

Verificar independientemente estas cifras utilizando el archivo original.

No asumir que todas las señales están disponibles o autorizadas por aparecer en una lista pública.

### 4. Investigación del importador actual

Antes de modificar:

- Identificar los límites actuales de tamaño y cantidad de entradas.
- Evaluar el comportamiento con listas superiores a 10.000 señales.
- Identificar posibles operaciones ejecutadas en el hilo principal.
- Analizar el consumo de memoria.
- Evaluar la persistencia actual del catálogo.
- Investigar problemas de compatibilidad con listas M3U extensas.
- Revisar la agrupación actual de señales y canales.
- Determinar si la arquitectura de almacenamiento existente resulta adecuada.

Evaluar SQLite o Room únicamente si existen razones técnicas justificadas para utilizarlos.

No incorporar dependencias innecesarias.

### 5. Arquitectura de catálogo

Separar conceptualmente las siguientes entidades:

- Fuente IPTV.
- Canal identificado.
- Señal o variante de reproducción.
- Metadatos del canal.
- Preferencias del usuario.
- Estado de disponibilidad.
- Correcciones manuales.

Mantener identificadores estables independientes de las URLs de reproducción.

Una modificación de URL no debe crear automáticamente un nuevo canal ni provocar la pérdida de sus preferencias.

Conservar la procedencia de cada señal.

Permitir que un mismo canal tenga varias señales procedentes de diferentes listas.

### 6. Biblioteca maestra y catálogo personalizado

Implementar dos niveles de catálogo:

**Biblioteca maestra**

Contiene los canales y señales importados, incluso aquellos que el usuario no desea visualizar habitualmente.

**Mi catálogo**

Contiene únicamente los canales seleccionados por el usuario mediante filtros automáticos o selección manual.

Ocultar un canal no debe eliminarlo de la biblioteca maestra.

Permitir restaurar canales ocultos posteriormente.

La actualización de una fuente debe preservar las preferencias existentes.

### 7. Asistente de selección inteligente

Implementar un asistente accesible después de importar una lista y desde la configuración del catálogo.

Permitir seleccionar uno o varios criterios.

**País y región:**

- Argentina.
- Latinoamérica.
- España.
- Norteamérica.
- Europa.
- Asia.
- África.
- Selección individual de países.
- Internacional.
- País desconocido.

**Idioma:**

- Español.
- Inglés.
- Portugués.
- Otros idiomas disponibles.
- Varios idiomas.
- Idioma desconocido.

**Categorías:**

- Generalistas.
- Películas.
- Series.
- Deportes.
- Documentales.
- Infantiles.
- Noticias.
- Entretenimiento.
- Música.
- Cultura.
- Comedia.
- Educación.
- Estilo de vida.
- Religiosos.
- Otros.
- Sin clasificar.

**Resolución declarada:**

- SD.
- HD.
- Full HD.
- 4K.
- Todas.
- Desconocida.

Permitir combinar filtros de diferentes grupos.

Mostrar una vista previa de la cantidad de canales resultantes antes de aplicar la selección.

Permitir modificar los filtros posteriormente sin volver a descargar la lista.

### 8. Identificación automática de metadatos

Utilizar prioritariamente los metadatos explícitos disponibles:

- `tvg-id`
- `tvg-name`
- `tvg-logo`
- `group-title`
- Nombre visible.
- País.
- Idioma.
- Resolución declarada.
- Identificadores externos disponibles.

Investigar la posibilidad de complementar información mediante los catálogos públicos de metadatos de IPTV-org.

Evaluar:

https://iptv-org.github.io/api/channels.json

https://iptv-org.github.io/api/categories.json

https://iptv-org.github.io/api/countries.json

https://iptv-org.github.io/api/languages.json

Verificar previamente los esquemas y la disponibilidad real de estos recursos.

Descargar y almacenar metadatos de forma eficiente.

No realizar una solicitud de red independiente por cada canal importado.

No utilizar servicios pagos ni inteligencia artificial externa para clasificar canales.

Diferenciar metadatos explícitos de inferencias automáticas.

No asumir que el país de registro determina necesariamente el idioma de transmisión.

Si un dato no puede determinarse con suficiente confianza, conservarlo como desconocido.

Las correcciones manuales del usuario deben prevalecer sobre la identificación automática.

### 9. Agrupación de canales y señales

Agrupar variantes que correspondan inequívocamente al mismo canal.

Permitir diferenciar:

- Variantes de resolución.
- Señales alternativas.
- Diferentes fuentes.
- Versiones regionales.
- Diferentes idiomas.
- Canales distintos con nombres similares.

No fusionar automáticamente canales basándose únicamente en coincidencias parciales del nombre.

Permitir seleccionar una señal preferida.

Conservar las alternativas para una selección manual posterior.

Evaluar una futura conmutación automática entre señales autorizadas ante errores, pero no implementarla todavía si compromete la estabilidad del reproductor.

### 10. Gestión individual y masiva

Incorporar:

- Búsqueda por nombre.
- Selección múltiple.
- Seleccionar todos los resultados filtrados.
- Deseleccionar todos.
- Agregar al catálogo personalizado.
- Ocultar canales.
- Restaurar canales.
- Corrección manual de nombre, logo y categoría.
- Orden alfabético.
- Orden por país.
- Orden por categoría.
- Orden por calidad declarada.

Permitir guardar configuraciones de filtros para reutilizarlas.

Evaluar la exportación e importación de preferencias locales sin incluir credenciales ni información sensible.

### 11. Actualización de fuentes

Al actualizar una lista IPTV:

- Identificar canales nuevos.
- Identificar señales modificadas.
- Identificar señales que ya no aparecen.
- Mantener las preferencias existentes.
- Mantener las correcciones manuales.
- Mantener las señales preferidas cuando continúen disponibles.
- Aplicar los filtros guardados a los nuevos canales.
- Evitar duplicados.
- Conservar la biblioteca anterior si la actualización falla.

Mostrar un resumen de cambios:

- Canales nuevos.
- Canales actualizados.
- Señales nuevas.
- Señales retiradas.
- Entradas incompatibles.
- Errores detectados.

No eliminar irreversiblemente datos del usuario sin confirmación.

### 12. Compatibilidad M3U/M3U8

Evaluar y soportar razonablemente:

- Cabeceras EXTM3U extensas.
- Atributos adicionales.
- Referencias EPG.
- Codificación UTF-8.
- BOM.
- Saltos de línea CRLF y LF.
- URLs con parámetros complejos.
- Entradas parcialmente incorrectas.
- Directivas específicas de otros reproductores.
- Archivos de listas con más de 10.000 señales.

Distinguir una lista de canales M3U de un manifiesto HLS de reproducción.

No confundir sus estructuras.

Una entrada incompatible no debe invalidar automáticamente toda la importación.

No descargar guías EPG durante esta fase.

No ejecutar instrucciones arbitrarias contenidas en listas externas.

No aplicar cabeceras o parámetros destinados a eludir autenticaciones, DRM o restricciones de acceso.

### 13. Estado de disponibilidad

Representar los siguientes estados:

- No comprobado.
- Reproducción exitosa.
- Fallo temporal.
- Error de conexión.
- Acceso rechazado.
- Formato incompatible.
- Señal retirada de la fuente.

Actualizar el estado mediante resultados reales de reproducción.

No asumir que un canal está operativo solamente porque posee una URL válida.

No iniciar comprobaciones masivas de miles de señales.

No eliminar canales automáticamente por un único fallo.

Mantener la fecha de la última comprobación.

### 14. Rendimiento

Dispositivo físico prioritario:

Samsung Galaxy A21s.

Optimizar especialmente:

- Importación de catálogos grandes.
- Consumo de RAM.
- Procesamiento fuera del hilo principal.
- Búsqueda.
- Aplicación de filtros.
- Persistencia local.
- Actualización de fuentes.
- Carga diferida de logos.
- Listados virtualizados o paginados.
- Liberación de recursos.
- Capacidad de cancelar importaciones.

No descargar todos los logos simultáneamente.

No cargar innecesariamente toda la biblioteca en memoria.

Mostrar progreso durante las operaciones prolongadas.

La aplicación debe permanecer utilizable durante la importación cuando resulte técnicamente viable.

### 15. Pruebas requeridas

Realizar pruebas automatizadas con catálogos sintéticos de:

- 250 señales.
- 2.500 señales.
- 10.000 señales.
- 15.000 señales.
- 25.000 señales como prueba de estrés.

Incluir pruebas de:

- Importación de IPTV-org.
- Importación de Free-TV/IPTV.
- Identificación de canales.
- Agrupación de variantes.
- Aplicación simultánea de filtros.
- Preservación de preferencias.
- Actualización de URLs.
- Conservación de correcciones manuales.
- Interrupción de importaciones.
- Recuperación ante errores.
- Entradas malformadas.
- Migración desde versiones experimentales anteriores.

Medir y documentar los tiempos de importación, búsqueda, filtrado y consumo de memoria cuando las herramientas disponibles permitan hacerlo.

Diferenciar pruebas automatizadas, pruebas de estrés y validación física real.

### 16. Seguridad

- Utilizar fuentes autorizadas.
- Validar las URLs externas.
- Mantener la validación HTTPS.
- No eludir DRM.
- No eludir autenticaciones.
- No eludir restricciones geográficas.
- No almacenar credenciales en texto plano.
- No incluir tokens ni URLs sensibles en diagnósticos.
- No desactivar límites de seguridad sin justificación.
- No realizar solicitudes masivas innecesarias.

### 17. Restricciones generales

- No modificar MiFlix Mobile.
- No modificar Admin Android.
- No modificar Admin Windows.
- No modificar Android TV.
- No modificar el cliente Windows.
- No modificar Cloudflare Worker.
- No modificar TDLib.
- No contratar servicios externos.
- No implementar Xtream Codes todavía.
- No implementar EPG todavía.
- No realizar merges ni despliegues.
- No cambiar el applicationId.
- No cambiar la firma experimental.
- No perder las listas ni preferencias del usuario.

Mantener todo el desarrollo dentro del proyecto independiente `iptv/`.

### 18. Entregables

- APK experimental actualizable.
- Código fuente de la versión experimental.
- Informe técnico.
- Informe de rendimiento.
- Resultados de pruebas automatizadas.
- Comparación con la versión anterior.
- Rama y commit exactos.
- SHA-256 de los entregables.
- Verificación de firma.
- Registro de limitaciones.
- Protocolo de validación física en Galaxy A21s.

### 19. Criterio de aceptación

El usuario debe poder importar una lista mundial de más de 10.000 señales, seleccionar automáticamente los canales de su interés mediante filtros combinados y conservar esa selección después de actualizar las fuentes.

El resto de MiFlix debe permanecer intacto.

No declarar estable la versión hasta completar la validación física.

Priorizar estabilidad, rendimiento y facilidad de uso por encima de la cantidad de funcionalidades.
package ar.com.miflix.iptv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class MainActivity:ComponentActivity() {
    private val model:IptvModel by viewModels()
    private var replacingSource:String?=null
    private val openFile=registerForActivityResult(ActivityResultContracts.OpenDocument()) {uri->if(uri!=null) model.importFile(uri,replacingSource);replacingSource=null}
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF)
        requestedOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val ready=model
        setContent {MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xFF38BDF8),background=Color(0xFF0C1220),surface=Color(0xFF172238))) {
            App(ready) {id->replacingSource=id;openFile.launch(arrayOf("*/*"))}
        }}
    }
}
@Composable fun ChannelLogo(url:String,size:Int=48,fallback:String="") {
    var failed by remember(url,fallback) {mutableStateOf(false)}
    var current by remember(url,fallback) {mutableStateOf(url.ifBlank {fallback})}
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF24334D)),contentAlignment=Alignment.Center) {
        if(current.isBlank() || failed) Text("TV",color=Color(0xFF38BDF8))
        else AsyncImage(model=current,contentDescription="Logo del canal",modifier=Modifier.fillMaxSize().padding(4.dp),onError={if(fallback.isNotBlank() && current!=fallback) current=fallback else failed=true})
    }
}
@Composable private fun App(vm:IptvModel,openFile:(String?)->Unit) {
    val lib=vm.library
    val playing=vm.playing
    val source=playing?.let {p->lib.sources.find {it.id==p.sourceId}}
    val channel=playing?.let {p->lib.channels.find {it.id==p.channelId}?.let(lib::display)}
    Surface(Modifier.fillMaxSize()) {
        if(playing!=null && source!=null && channel!=null) PlaybackScreen(channel,playing,source) {vm.playing=null}
        else {
            BackHandler(enabled=vm.page!="home" || vm.selected!=null) {vm.selected=null;vm.page="home"}
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal=16.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {Text("MiFlix IPTV",style=MaterialTheme.typography.headlineSmall);Text("TV en vivo · experimental",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)}
                    TextButton(onClick={vm.page=if(vm.page=="home") "sources" else "home"}) {Text(if(vm.page=="home") "Listas" else "Canales")}
                }
                if(vm.busy) {LinearProgressIndicator(Modifier.fillMaxWidth());Row(verticalAlignment=Alignment.CenterVertically) {Text(vm.message,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall);TextButton(onClick={vm.cancel()}) {Text("Cancelar")}}}
                else if(vm.message.isNotBlank()) Text(vm.message,Modifier.padding(vertical=4.dp),style=MaterialTheme.typography.bodySmall)
                if(vm.page=="sources") Sources(vm,openFile) else Home(vm)
            }
        }
    }
    vm.selected?.let {c->ChannelDialog(vm,lib.display(lib.channels.find {it.id==c.id} ?: c))}
}
@Composable private fun Home(vm:IptvModel) {
    val lib=vm.library;val prefs=lib.preferences
    OutlinedTextField(vm.query,{vm.query=it},label={Text("Buscar canales")},singleLine=true,modifier=Modifier.fillMaxWidth())
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        FilterChip(prefs.sourceFilter.isBlank(),{vm.filter(source="")},label={Text("Todas las listas")},enabled=!vm.busy)
        lib.sources.filter {it.enabled}.forEach {s->FilterChip(prefs.sourceFilter==s.id,{vm.filter(source=s.id)},label={Text(s.name)},enabled=!vm.busy)}
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        FilterChip(prefs.categoryFilter.isBlank(),{vm.filter(category="")},label={Text("Todos")},enabled=!vm.busy)
        categories.forEach {c->FilterChip(prefs.categoryFilter==c,{vm.filter(category=c)},label={Text(c)},enabled=!vm.busy)}
    }
    val channels=remember(lib,vm.query,prefs) {lib.visible(vm.query)}
    Text("${channels.size} canales · elegí un canal para ver sus señales",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(vertical=6.dp))
    if(channels.isEmpty()) Text(if(lib.sources.isEmpty()) "Agregá una lista M3U desde Listas. Podés usar una URL HTTPS, un archivo o la lista pública argentina." else "No hay canales para estos filtros. Revisá las listas habilitadas.",Modifier.padding(vertical=20.dp))
    LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(bottom=16.dp)) {
        items(channels,key={it.id}) {c->Card(Modifier.fillMaxWidth().clickable(enabled=!vm.busy) {vm.selected=c}) {
            Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                ChannelLogo(c.logo,fallback=c.directoryLogo)
                Column(Modifier.weight(1f).padding(start=12.dp)) {Text(c.name,style=MaterialTheme.typography.titleMedium);Text("${c.category} · ${lib.signalsFor(c.id).size} señal(es)",style=MaterialTheme.typography.bodySmall);if(c.provisional) Text("Identidad local · revisar",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)}
            }
        }}
    }
}
@Composable private fun Sources(vm:IptvModel,openFile:(String?)->Unit) {
    var add by remember {mutableStateOf(false)}
    var remove by remember {mutableStateOf<Source?>(null)}
    var rename by remember {mutableStateOf<Source?>(null)}
    var httpConsent by remember {mutableStateOf<Source?>(null)}
    LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(bottom=16.dp)) {
        item {
            Text("Tus listas",style=MaterialTheme.typography.titleLarge)
            Button(onClick={add=true},enabled=!vm.busy,modifier=Modifier.fillMaxWidth()) {Text("Agregar URL HTTPS")}
            OutlinedButton(onClick={openFile(null)},enabled=!vm.busy,modifier=Modifier.fillMaxWidth()) {Text("Importar archivo M3U / M3U8")}
            OutlinedButton(onClick={vm.importUrl("Argentina · IPTV-org",PUBLIC_ARGENTINA,"AR")},enabled=!vm.busy,modifier=Modifier.fillMaxWidth()) {Text("Probar lista pública argentina")}
            Text("Usá señales públicas o autorizadas. La disponibilidad puede cambiar. No se prueban todas las señales automáticamente.",style=MaterialTheme.typography.bodySmall)
            if(vm.directoryNotice.isNotBlank()) Text(vm.directoryNotice,style=MaterialTheme.typography.bodySmall)
        }
        items(vm.library.sources,key={it.id}) {s->Card(Modifier.fillMaxWidth()) {Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {Text(s.name,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium);Switch(s.enabled,{vm.enable(s.id,it)},enabled=!vm.busy)}
            Text("${s.entries.size} señales · ${if(s.location.isBlank()) "Archivo local" else "URL HTTPS"}",style=MaterialTheme.typography.bodySmall)
            if(s.updated.isNotBlank()) Text("Actualizada: ${s.updated}",style=MaterialTheme.typography.bodySmall)
            s.importSummary?.let {Text(it.description(),style=MaterialTheme.typography.bodySmall);if(it.ignoredOptions>0) Text("${it.ignoredOptions} opciones de otros reproductores no aplicadas.",style=MaterialTheme.typography.bodySmall)}
            if(s.error.isNotBlank()) Text(s.error,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
            Row {TextButton(onClick={if(s.location.isBlank()) openFile(s.id) else vm.update(s)},enabled=!vm.busy) {Text("Actualizar")};TextButton(onClick={rename=s},enabled=!vm.busy) {Text("Renombrar")};TextButton(onClick={remove=s},enabled=!vm.busy) {Text("Eliminar")}}
            Row(verticalAlignment=Alignment.CenterVertically) {Switch(s.allowHttp,{if(it) httpConsent=s else vm.allowHttp(s.id,false)},enabled=!vm.busy);Text("Permitir señales HTTP sin cifrado",style=MaterialTheme.typography.bodySmall)}
        }}}
        item {Text("Directorio: IPTV-org API (Unlicense). Logos y señales pertenecen a sus titulares. EPG pendiente. El directorio se consulta al importar/actualizar y se conserva en caché siete días.",style=MaterialTheme.typography.bodySmall)}
    }
    if(add) AddUrl(vm) {add=false}
    remove?.let {s->AlertDialog(onDismissRequest={remove=null},title={Text("Eliminar lista")},text={Text("¿Eliminar ${s.name} y sus señales? Las demás listas y sus canales compartidos se conservan.")},confirmButton={TextButton(onClick={vm.remove(s.id);remove=null}) {Text("Eliminar")}},dismissButton={TextButton(onClick={remove=null}) {Text("Cancelar")}})}
    rename?.let {s->var value by remember(s.id) {mutableStateOf(s.name)};AlertDialog(onDismissRequest={rename=null},title={Text("Nombre de lista")},text={OutlinedTextField(value,{value=it.take(100)},singleLine=true)},confirmButton={TextButton(onClick={vm.editSource(s.id,value);rename=null},enabled=value.isNotBlank()) {Text("Guardar")}},dismissButton={TextButton(onClick={rename=null}) {Text("Cancelar")}})}
    httpConsent?.let {s->AlertDialog(onDismissRequest={httpConsent=null},title={Text("Permitir HTTP para esta lista")},text={Text("HTTP no cifra la señal ni sus parámetros. Sólo se habilitará para reproducir señales y segmentos de ${s.name}. Las listas, logos y el directorio seguirán usando HTTPS.")},confirmButton={TextButton(onClick={vm.allowHttp(s.id,true);httpConsent=null}) {Text("Permitir HTTP")}},dismissButton={TextButton(onClick={httpConsent=null}) {Text("Cancelar")}})}
}
@Composable private fun AddUrl(vm:IptvModel,close:()->Unit) {
    var name by remember {mutableStateOf("")};var url by remember {mutableStateOf("")};var country by remember {mutableStateOf("")}
    AlertDialog(onDismissRequest=close,title={Text("Agregar lista")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(name,{name=it.take(100)},label={Text("Nombre de la lista")},singleLine=true)
        OutlinedTextField(url,{url=it},label={Text("URL HTTPS del archivo M3U")},singleLine=true)
        OutlinedTextField(country,{country=it.uppercase().filter {it in 'A'..'Z'}.take(2)},label={Text("País ISO (opcional, AR por ejemplo)")},singleLine=true)
        Text("El país ayuda a evitar nombres ambiguos. No pegues URLs de fichas web.",style=MaterialTheme.typography.bodySmall)
    }},confirmButton={TextButton(onClick={vm.importUrl(name,url,country);close()},enabled=name.isNotBlank() && SafeNetwork.valid(url.trim(),true) && (country.isBlank() || country.length==2)) {Text("Importar")}},dismissButton={TextButton(onClick=close) {Text("Cancelar")}})
}
@Composable private fun ChannelDialog(vm:IptvModel,c:Channel) {
    var editing by remember(c.id) {mutableStateOf(false)}
    var name by remember(c.id) {mutableStateOf(vm.library.corrections[c.id]?.name.orEmpty())}
    var logo by remember(c.id) {mutableStateOf(vm.library.corrections[c.id]?.logo.orEmpty())}
    var group by remember(c.id) {mutableStateOf(vm.library.corrections[c.id]?.category.orEmpty())}
    AlertDialog(onDismissRequest={vm.selected=null},title={Text(c.name)},text={Column(Modifier.heightIn(max=460.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        ChannelLogo(c.logo,72,c.directoryLogo)
        Text(if(c.provisional) "ID provisional: ${c.id}" else "Directorio: ${c.directoryId.ifBlank {c.id}}",style=MaterialTheme.typography.bodySmall)
        Text("${c.country.ifBlank {"País no informado"}} · ${c.category}",style=MaterialTheme.typography.bodySmall)
        vm.library.signalsFor(c.id).forEachIndexed {i,s->val source=vm.library.sources.first {it.id==s.sourceId}
            OutlinedButton(onClick={vm.selected=null;vm.playing=s},enabled=!vm.busy,modifier=Modifier.fillMaxWidth()) {Text("▶ ${source.name} · ${s.entry.quality.ifBlank {"Señal ${i+1}"}}${if(s.entry.url.startsWith("http://")) " · HTTP" else ""}")}
            Text("Fuente: ${s.entry.name} · grupo: ${s.entry.group.ifBlank {"Sin categoría"}} · sin comprobar",style=MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick={editing=!editing}) {Text("Corregir identificación local")}
        if(editing) {
            OutlinedTextField(name,{name=it.take(250)},label={Text("Nombre manual (vacío: automático)")})
            OutlinedTextField(logo,{logo=it},label={Text("Logo HTTPS (vacío: automático)")})
            Text("Categoría manual",style=MaterialTheme.typography.bodySmall)
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                FilterChip(group.isBlank(),{group=""},label={Text("Automática")})
                categories.forEach {v->FilterChip(group==v,{group=v},label={Text(v)})}
            }
            Button(onClick={vm.editChannel(c.id,Correction(name.trim(),logo.trim(),group));vm.selected=null},enabled=!vm.busy && (logo.isBlank() || SafeNetwork.valid(logo.trim(),true))) {Text("Conservar corrección")}
        }
    }},confirmButton={TextButton(onClick={vm.selected=null}) {Text("Cerrar")}})
}

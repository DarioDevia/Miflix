package ar.com.miflix.admin

import android.app.Application
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModelStore
import com.google.gson.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import okhttp3.*
import okhttp3.mockwebserver.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(manifest=Config.NONE,sdk=[28])
@OptIn(ExperimentalCoroutinesApi::class)
class StartupFlowTest {
 private lateinit var app:Application
 private lateinit var server:MockWebServer
 private val main=StandardTestDispatcher()
 private val models=ViewModelStore()
 private lateinit var seed:JsonObject
 private val cat get()=seed.getAsJsonObject("catalog")
 @Before fun setup() {
  Dispatchers.setMain(main);app=RuntimeEnvironment.getApplication()
  app.filesDir.listFiles()?.forEach {it.deleteRecursively()};app.noBackupFilesDir.listFiles()?.forEach {it.deleteRecursively()}
  server=MockWebServer();server.start()
  val catalog=StartupPerformanceTest.catalog(20)
  seed=JsonObject().apply {add("catalog",catalog);add("base",catalog.deepCopy());addProperty("pending",false)
   add("draft",CatalogRules.items(catalog).first().deepCopy().apply {addProperty("_admin_original","preserve")})
   add("checkpoints",JsonObject().apply {for(type in listOf("pelicula","serie","anime")) add(type,JsonObject().apply {addProperty("tipo",type);addProperty("telegram_url","https://t.me/synthetic/90")})})
   addProperty("future_state","preserve")
  }
  AndroidStateStore(app).write(seed)
 }
 @After fun teardown() {models.clear();main.scheduler.runCurrent();server.shutdown();Dispatchers.resetMain()}
 private fun model():AdminViewModel=AdminViewModel(app).also {
  models.put(java.util.UUID.randomUUID().toString(),it)
  @Suppress("UNCHECKED_CAST")
  val config=AdminViewModel::class.java.getDeclaredField("config\$delegate").apply {isAccessible=true}.get(it) as MutableState<AdminConfig?>
  config.value=AdminConfig(server.url("/").toString().trimEnd('/'),"fake-test-token")
 }
 private fun await(vm:AdminViewModel) {runBlocking {withTimeout(10000) {while(vm.busy) {main.scheduler.runCurrent();delay(5)}}};main.scheduler.runCurrent()}
 private fun response(code:Int=200,body:String=cat.toString())=MockResponse().setResponseCode(code).setBody(body)
 private fun assertProtected(vm:AdminViewModel) {
  assertEquals(seed.get("draft"),vm.draft);assertEquals(seed.get("checkpoints"),AndroidStateStore(app).read()!!.get("checkpoints"))
  assertEquals(seed.get("future_state"),AndroidStateStore(app).read()!!.get("future_state"))
 }
 @Test fun localCopyIsReadableButLockedUntilRemoteValidated() {
  val vm=model();assertEquals(cat,vm.catalog);assertFalse(vm.writable);assertProtected(vm)
  server.enqueue(response().setBodyDelay(100,TimeUnit.MILLISECONDS));vm.refresh()
  assertEquals("home",vm.screen);assertTrue(vm.refreshing);assertTrue(vm.busy);assertFalse(vm.writable)
  vm.openCategory("serie");assertEquals("list",vm.screen);vm.newItem();assertEquals(seed.get("draft"),vm.draft)
  await(vm);assertTrue(vm.message,vm.writable);assertFalse(vm.refreshing);assertEquals("list",vm.screen);assertProtected(vm)
 }
 @Test fun firstRefreshCapturesUnpublishedStateBeforeIoAndDoesNotNeedRetry() {
  val snapshot=Snapshot.takeMutableSnapshot()
  lateinit var vm:AdminViewModel
  try {
   server.enqueue(response())
   snapshot.enter {vm=model();vm.refresh();main.scheduler.runCurrent()}
   // The server receives a request while the configuration's creation snapshot is STILL unpublished.
   assertNotNull(server.takeRequest(5,TimeUnit.SECONDS))
   snapshot.apply().check();await(vm);assertTrue(vm.message,vm.writable);assertProtected(vm)
  } finally {snapshot.dispose()}
 }
 @Test fun consecutiveReopensRefreshSuccessfullyAndKeepDrafts() {
  repeat(3) {server.enqueue(response());val vm=model();vm.refresh();await(vm);assertTrue(vm.message,vm.writable);assertProtected(vm)}
  assertEquals(3,server.requestCount)
 }
 @Test fun httpFailuresKeepLocalAndRetrySuccessfully() {
  val vm=model()
  for(code in listOf(401,404,429,500)) {
   server.enqueue(response(code));vm.refresh();await(vm)
   assertFalse(vm.writable);assertEquals(cat,vm.catalog);assertTrue(vm.message.isNotBlank());assertProtected(vm)
   server.enqueue(response());vm.refresh();await(vm);assertTrue(vm.message,vm.writable)
  }
 }
 @Test fun invalidRemoteNeverReplacesLocal() {
  val vm=model()
  for(body in listOf("", "not json", "{}", "{\"schema_version\":1,\"items\":[{}]}")) {
   server.enqueue(response(body=body));vm.refresh();await(vm);assertFalse(vm.writable);assertEquals(cat,vm.catalog);assertProtected(vm)
  }
 }
 @Test fun disconnectedStartupIsReadonlyAndRetryWorks() {
  val vm=model();server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
  vm.refresh();await(vm);assertFalse(vm.writable);assertEquals(cat,vm.catalog);assertProtected(vm)
  // Use a new connection after the intentionally severed one.
  server.enqueue(response());vm.refresh();await(vm);assertTrue(vm.message,vm.writable)
 }
 @Test fun pendingConflictKeepsEveryLocalValue() {
  seed.addProperty("pending",true);AndroidStateStore(app).write(seed)
  val changed=cat.deepCopy().apply {CatalogRules.items(this).first().addProperty("titulo","Cambio remoto")}
  val vm=model();server.enqueue(response(body=changed.toString()));vm.refresh();await(vm)
  assertFalse(vm.writable);assertTrue(vm.message.contains("pendiente"));assertEquals(cat,vm.catalog);assertTrue(vm.pending);assertProtected(vm)
 }
 @Test fun pendingMatchingBaseIsPreservedWithoutPublishing() {
  seed.addProperty("pending",true);CatalogRules.items(cat).first().addProperty("titulo","Cambio local pendiente");AndroidStateStore(app).write(seed)
  val vm=model();server.enqueue(response(body=seed.get("base").toString()));vm.refresh();await(vm)
  assertTrue(vm.message,vm.writable);assertTrue(vm.pending);assertEquals(cat,vm.catalog);assertProtected(vm)
  assertEquals("GET",server.takeRequest().method);assertEquals(1,server.requestCount)
 }
 @Test fun corruptLocalIsArchivedAndNeedsValidRemote() {
  val raw="invalid local";File(app.filesDir,"admin-state.json").writeText(raw)
  val vm=model();assertNull(vm.catalog);assertFalse(vm.writable)
  assertEquals(raw,File(app.filesDir,"admin-state-recuperacion.json").readText())
  server.enqueue(response());vm.refresh();await(vm);assertTrue(vm.message,vm.writable);assertEquals(cat,vm.catalog)
 }
 @Test fun noLocalShowsStartupUntilDownload() {
  File(app.filesDir,"admin-state.json").delete();val vm=model();server.enqueue(response());vm.refresh()
  assertEquals("startup",vm.screen);assertFalse(vm.writable);await(vm);assertEquals("home",vm.screen);assertTrue(vm.writable)
 }
 @Test fun duplicateRefreshDoesNotStartParallelDownloads() {
  val vm=model();server.enqueue(response().setBodyDelay(100,TimeUnit.MILLISECONDS));vm.refresh();repeat(5) {vm.refresh()};await(vm)
  assertEquals(1,server.requestCount);assertTrue(vm.writable)
 }
 @Test fun timeoutRetainsDurableState() {
  val before=AndroidStateStore(app).read()!!;val repo=AdminRepository(AndroidStateStore(app))
  server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
  val client=OkHttpClient.Builder().callTimeout(100,TimeUnit.MILLISECONDS).build()
  assertThrows(IllegalStateException::class.java) {repo.refresh(HttpAdminRemote(AdminConfig(server.url("/").toString().trimEnd('/'),"fake-test-token"),client))}
  assertFalse(repo.writable);assertEquals(before,AndroidStateStore(app).read())
 }
 @Test fun interruptedAtomicWriteRecoversLastCompleteEnvelope() {
  val file=android.util.AtomicFile(File(app.filesDir,"admin-state.json"))
  val output=file.startWrite();output.write("partial interrupted JSON".toByteArray());output.close()
  assertEquals(seed,AndroidStateStore(app).read());assertFalse(AdminRepository(AndroidStateStore(app)).writable)
 }
 @Test fun collectionFilesRemainByteIdenticalThroughStartupAndRefresh() {
  val file=File(app.filesDir,"collections-state.json");val cache=File(app.filesDir,"collections-tmdb-cache.json")
  file.writeText("{}");cache.writeText("{}");val before=file.readBytes();val cached=cache.readBytes()
  val vm=model();server.enqueue(response());vm.refresh();await(vm)
  assertArrayEquals(before,file.readBytes());assertArrayEquals(cached,cache.readBytes());assertProtected(vm)
 }
 @Test fun measureViewModelAndRemoteStagesAtAllSizes() {
  val rows=JsonArray()
  for(size in listOf(100,700,1000,1500)) {
   val catalog=StartupPerformanceTest.catalog(size)
   seed.add("catalog",catalog);seed.add("base",catalog.deepCopy());AndroidStateStore(app).write(seed)
   val started=StartupDiagnostics.now();val vm=model()
   server.enqueue(response());vm.refresh();await(vm);assertTrue(vm.message,vm.writable);assertProtected(vm)
   rows.add(JsonObject().apply {
    addProperty("titles",size)
    add("timings",JsonArray().apply {StartupDiagnostics.timings().filter {it.endedNanos>=started}.forEach {t->add(JsonObject().apply {
     addProperty("stage",t.stage);addProperty("ms",t.millis);addProperty("thread",t.thread)
    })}})
   })
  }
  File("build/startup-flow-measurements.json").apply {parentFile?.mkdirs();writeText(rows.toString())}
 }
 @Test fun activityCreatesModelBeforeAnyCompositionPublishesState() {
  val activity=org.robolectric.Robolectric.buildActivity(MainActivity::class.java).create().get()
  val vm=androidx.lifecycle.ViewModelProvider(activity)[AdminViewModel::class.java]
  // No composition/layout has been driven; a global IO reader can already see config state.
  val method=AdminViewModel::class.java.getDeclaredMethod("remote").apply {isAccessible=true}
  val failure=runBlocking {withContext(Dispatchers.IO) {runCatching {method.invoke(vm)}.exceptionOrNull()}}
  assertTrue(failure is java.lang.reflect.InvocationTargetException)
  assertEquals("Configurá el servidor.",(failure as java.lang.reflect.InvocationTargetException).targetException.message)
  assertEquals(cat,vm.catalog);assertFalse(vm.writable)
  activity.finish()
 }

 @Test fun detailOpenedDuringDownloadUsesValidatedRemoteRecord() {
  val vm=model();val changed=cat.deepCopy();CatalogRules.items(changed).first().addProperty("titulo","Título remoto nuevo")
  server.enqueue(response(body=changed.toString()).setBodyDelay(100,TimeUnit.MILLISECONDS));vm.refresh()
  vm.select(CatalogRules.items(cat).first());assertEquals("detail",vm.screen);assertFalse(vm.writable)
  await(vm);assertTrue(vm.writable);assertEquals("Título remoto nuevo",vm.selected!!.text("titulo"));assertEquals("detail",vm.screen)
 }
 @Test fun removedRemoteRecordCannotBeEditedFromOldLocalDetail() {
  val vm=model();val changed=cat.deepCopy();changed.array("items").remove(0)
  server.enqueue(response(body=changed.toString()).setBodyDelay(100,TimeUnit.MILLISECONDS));vm.refresh()
  vm.select(CatalogRules.items(cat).first());await(vm)
  assertTrue(vm.writable);assertNull(vm.selected);assertEquals("list",vm.screen)
 }

}

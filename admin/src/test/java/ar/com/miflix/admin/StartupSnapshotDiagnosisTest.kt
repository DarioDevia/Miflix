package ar.com.miflix.admin

import android.app.Application
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Deterministic isolation of the initial composition/IO boundary, not a Samsung trace. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest=Config.NONE,sdk=[28])
@OptIn(ExperimentalCoroutinesApi::class)
class StartupSnapshotDiagnosisTest {
 @Test fun unpublishedConfigurationReadOnIoReproducesBaselineException() {
  Dispatchers.setMain(UnconfinedTestDispatcher())
  val app=RuntimeEnvironment.getApplication()
  app.filesDir.listFiles()?.forEach {it.deleteRecursively()}
  app.noBackupFilesDir.listFiles()?.forEach {it.deleteRecursively()}
  val snapshot=Snapshot.takeMutableSnapshot()
  val store=androidx.lifecycle.ViewModelStore()
  try {
   lateinit var model:AdminViewModel
   snapshot.enter {
    model=AdminViewModel(app);store.put("diagnosis",model)
    @Suppress("UNCHECKED_CAST")
    val state=AdminViewModel::class.java.getDeclaredField("config\$delegate").apply {isAccessible=true}.get(model) as MutableState<AdminConfig?>
    state.value=AdminConfig("https://synthetic.invalid","fake-test-token")
   }
   val method=AdminViewModel::class.java.getDeclaredMethod("remote").apply {isAccessible=true}
   val failure=runBlocking {withContext(Dispatchers.IO) {runCatching {method.invoke(model)}.exceptionOrNull()}}
   val cause=(failure as java.lang.reflect.InvocationTargetException).targetException
   assertTrue(cause is IllegalStateException)
   assertTrue(cause.message.orEmpty().contains("snapshot"))
   File("build/startup-baseline-snapshot-trace.txt").apply {parentFile?.mkdirs();writeText(cause.stackTraceToString())}
   snapshot.apply().check()
   assertNotNull(runBlocking {withContext(Dispatchers.IO) {method.invoke(model)}})
  } finally {snapshot.dispose();store.clear();Dispatchers.resetMain()}
 }
}

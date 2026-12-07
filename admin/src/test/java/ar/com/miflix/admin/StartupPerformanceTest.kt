package ar.com.miflix.admin

import com.google.gson.*
import org.junit.Test
import org.junit.Assert.*
import java.io.File

class StartupPerformanceTest {
 companion object {
  fun catalog(size:Int)=JsonObject().apply {
   addProperty("schema_version",1);addProperty("future_root","keep");add("colecciones",JsonArray())
   add("items",JsonArray().apply {repeat(size) {i->add(JsonObject().apply {
    addProperty("id","synthetic-$i");addProperty("tipo",if(i%20==0) "anime" else if(i%10==0) "serie" else "pelicula")
    addProperty("titulo","Título sintético $i");addProperty("sinopsis","Sinopsis sintética. ".repeat(20));addProperty("anio","2020")
    addProperty("tmdb_id",i+1);addProperty("fecha_agregado","2020-01-01T00:00:00Z");addProperty("telegram_url","https://t.me/synthetic/${i+1}")
    addProperty("future_item","keep")
    if(i%10==0) add("temporadas",JsonArray().apply {repeat(2) {s->add(JsonObject().apply {
     addProperty("numero",s+1);addProperty("nombre","Temporada ${s+1}");add("episodios",JsonArray().apply {repeat(10) {e->add(JsonObject().apply {
      addProperty("numero",e+1);addProperty("titulo","Episodio ${e+1}");addProperty("sinopsis","Descripción sintética de episodio")
      addProperty("telegram_url","https://t.me/synthetic/${i*100+e+1}");addProperty("future_episode",true)
     })}})
    })}})
   })}})
  }
 }
 @Test fun measureLocalInitializationAndRefreshAcrossSizes() {
  val rows=JsonArray()
  for(size in listOf(100,700,1000,1500)) for(ledger in listOf(false,true)) {
   val cat=catalog(size)
   val seed=JsonObject().apply {add("catalog",cat);add("base",cat.deepCopy());add("checkpoints",JsonObject());addProperty("pending",false)
    if(ledger) add(RetiredMetadata.STATE,JsonObject().apply {add("items",JsonObject().apply {add("historical-removed",JsonObject().apply {add("hashes",JsonArray().apply {add(RetiredMetadata.hash(JsonPrimitive("historical restricted synthetic text")))})})});add("global_hashes",JsonArray())})
   }
   val file=File.createTempFile("startup-synthetic-",".json")
   try {
    file.writeText(seed.toString());val row=JsonObject();row.addProperty("titles",size);row.addProperty("historical_ledger",ledger);row.addProperty("state_bytes",file.length())
    fun <T> timed(name:String,block:()->T):T {val t=System.nanoTime();return block().also {row.addProperty(name,(System.nanoTime()-t)/1e6)}}
    val backing=FileStateStore(file)
    val store=object:StateStore {
     override fun read()=backing.read()
     override fun write(state:JsonObject)=backing.write(state)
     override fun archive(state:JsonObject):String {File(file.path+".archive").writeText(state.toString());return "synthetic-backup"}
    }
    val read=timed("local_read_parse_ms"){store.read()!!}
    timed("catalog_validation_ms"){CatalogRules.parse(read.get("catalog").toString())}
    timed("retired_migration_ms"){RetiredMetadata.migrate(read)}
    timed("checkpoint_migration_ms"){AdminCheckpoints.migrate(read)}
    val repo=timed("repository_init_ms"){AdminRepository(store)}
    timed("refresh_total_ms"){repo.refresh(object:AdminRemote {override fun download()=cat.deepCopy();override fun publish(catalog:JsonObject)=error("No writes")})}
    assertTrue(repo.writable);assertEquals(cat,repo.catalog)
    assertEquals(seed.get("checkpoints"),repo.state.get("checkpoints"));rows.add(row)
   } finally {file.delete();File(file.path+".archive").delete()}
  }
  File("build/startup-measurements.json").apply {parentFile?.mkdirs();writeText(rows.toString())}
 }
}

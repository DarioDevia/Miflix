package ar.com.miflix.admin

import com.google.gson.*
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import org.junit.Test
import org.junit.Assert.*

class StartupHashCompatibilityTest {
 // Exact 0.1.14 algorithm: durable ledgers and verification receipts must retain their hashes.
 private fun legacy(value:JsonElement):String {
  val raw=if(value.isJsonPrimitive && value.asJsonPrimitive.isString) Normalizer.normalize(value.asString,Normalizer.Form.NFKC).replace(Regex("\\s+")," ").trim() else value.toString()
  return MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8)).joinToString("") {"%02x".format(it)}
 }
 @Test fun historicalHashesAndNormalizedUnicodeRemainIdentical() {
  val values=listOf(JsonNull.INSTANCE,JsonPrimitive(true),JsonPrimitive(123),JsonPrimitive("123"),JsonPrimitive("  Ｔítulo\t con\n espacios  "),JsonPrimitive("😀 áé ñ İ"),JsonParser.parseString("{\"unknown\":[1,\"texto\",null]}") )+
   List(1000) {JsonPrimitive("Texto sintético $it · ${it*37}")}
  values.forEach {assertEquals(legacy(it),RetiredMetadata.hash(it))}
 }
 @Test fun measureOriginalAndCompatibleHashImplementation() {
  val values=List(5000) {JsonPrimitive("Texto sintético $it · temporada ${it%20}\n descripción")}
  val started=System.nanoTime();val original=values.map(::legacy);val originalNanos=System.nanoTime()-started
  val next=System.nanoTime();val compatible=values.map(RetiredMetadata::hash);val nextNanos=System.nanoTime()-next
  assertEquals(original,compatible)
  File("build/startup-hash-measurements.json").apply {parentFile?.mkdirs();writeText(JsonObject().apply {
   addProperty("values",values.size);addProperty("original_ms",originalNanos/1e6);addProperty("compatible_ms",nextNanos/1e6)
  }.toString())}
 }
}

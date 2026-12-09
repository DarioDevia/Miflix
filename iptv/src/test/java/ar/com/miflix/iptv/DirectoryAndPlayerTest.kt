package ar.com.miflix.iptv

import org.junit.Test
import org.junit.Assert.*

class DirectoryAndPlayerTest {
    private val channels="""[{"id":"Example.ar","name":"Example","alt_names":["Example TV"],"country":"AR","categories":["news"]}]""".toByteArray()
    private fun logos(url:String="https://example.test/logo.png")="""[{"channel":"Example.ar","feed":null,"in_use":true,"url":"$url"}]""".toByteArray()
    @Test fun actualDirectoryContractFields() {val d=Directory.parse(channels,logos());val c=d.identify(Entry("Example TV","https://example.test/a"))!!;assertEquals("Example.ar",c.id);assertEquals("https://example.test/logo.png",c.logo);assertEquals("news",c.categories.single())}
    @Test fun missingLogoDoesNotBlockIdentity() {val c=Directory.parse(channels,"[]".toByteArray()).channels.single();assertEquals("",c.logo)}
    @Test fun unsafeDirectoryLogoIgnored() {assertEquals("",Directory.parse(channels,logos("file:///private")).channels.single().logo)}
    @Test fun duplicateDirectoryIdsRejected() {val c=channels.toString(Charsets.UTF_8);val row=c.substring(1,c.length-1);assertThrows(IllegalArgumentException::class.java){Directory.parse("[$row,$row]".toByteArray(),logos())}}
    @Test fun malformedDirectoryRejected() {assertThrows(Exception::class.java){Directory.parse("<html/>".toByteArray(),logos())}}
    @Test fun replacementReleasesExactlyOnceAndBeforeCreatingNext() {val events=mutableListOf<String>();val owner=PlayerOwner<String> {events.add("release:$it")};owner.replace {events.add("create:a");"a"};owner.replace {events.add("create:b");"b"};owner.close();owner.close();assertEquals(listOf("create:a","release:a","create:b","release:b"),events)}
    @Test fun failedReplacementStillReleasesPreviousPlayer() {var released=0;val owner=PlayerOwner<String> {released++};owner.replace {"first"};assertThrows(IllegalStateException::class.java){owner.replace {error("synthetic create failure")}};owner.close();assertEquals(1,released)}
    @Test fun officialFeedPairResolvesToCanonicalChannel() {val d=Directory.parse(channels,logos(),"""[{"channel":"Example.ar","id":"HD"}]""".toByteArray());assertEquals("Example.ar",d.identify(Entry("Unknown name","https://example.test/live","Example.ar@HD"))!!.id)}
    @Test fun unverifiedFeedSuffixIsNotGuessed() {val d=Directory.parse(channels,logos(),"[]".toByteArray());assertNull(d.identify(Entry("Unknown name","https://example.test/live","Example.ar@Fake")))}
    @Test fun countryHintCannotOverrideExplicitDirectoryIdentity() {val d=Directory.parse(channels,logos());assertEquals("Example.ar",d.identify(Entry("Unknown","https://example.test/x","Example.ar",country="CL",countryDeclared=false))!!.id)}
    @Test fun feedWithUnknownOwnerRejected() {assertThrows(IllegalArgumentException::class.java){Directory.parse(channels,logos(),"""[{"channel":"Missing.ar","id":"HD"}]""".toByteArray())}}

}

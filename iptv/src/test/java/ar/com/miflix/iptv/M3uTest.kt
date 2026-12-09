package ar.com.miflix.iptv

import org.junit.Test
import org.junit.Assert.*

class M3uTest {
    private fun parse(s:String)=M3u.parse(s.toByteArray())
    private fun playlist(attrs:String="",name:String="Canal",url:String="https://example.test/live.m3u8")="#EXTM3U\n#EXTINF:-1 $attrs,$name\n$url\n"
    @Test fun validM3u() {val e=parse(playlist()).single();assertEquals("Canal",e.name);assertTrue(e.hls)}
    @Test fun emptyRejected() {assertThrows(IllegalArgumentException::class.java){parse("")}}
    @Test fun noHeaderRejected() {assertThrows(IllegalArgumentException::class.java){parse("#EXTINF:-1,X\nhttps://example.test/x")}}
    @Test fun fakeHeaderRejected() {assertThrows(IllegalArgumentException::class.java){parse(playlist().replace("#EXTM3U","#EXTM3Uevil"))}}
    @Test fun missingUrlRejected() {assertThrows(IllegalArgumentException::class.java){parse("#EXTM3U\n#EXTINF:-1,X")}}
    @Test fun missingInfoRejected() {assertThrows(IllegalArgumentException::class.java){parse("#EXTM3U\nhttps://example.test/x")}}
    @Test fun malformedDurationRejected() {assertThrows(IllegalArgumentException::class.java){parse(playlist().replace(":-1",":oops"))}}
    @Test fun attributesAndQuality() {val e=parse(playlist("tvg-id=\"Example.ar\" tvg-name=\"Nombre TV\" tvg-logo=\"https://example.test/a.png\" group-title=\"Noticias\" tvg-country=\"AR\"","Nombre HD")).single();assertEquals("Example.ar",e.tvgId);assertEquals("Nombre TV",e.tvgName);assertEquals("https://example.test/a.png",e.logo);assertEquals("Noticias",e.group);assertEquals("AR",e.country);assertEquals("HD",e.quality)}
    @Test fun quotedCommaAndEmptyAttributes() {assertEquals("News, Local",parse(playlist("tvg-id=\"\" group-title=\"News, Local\"")).single().group)}
    @Test fun singleQuotesAndUnquotedAttributes() {val e=parse(playlist("tvg-id=ABC tvg-name='Canal X'")).single();assertEquals("ABC",e.tvgId);assertEquals("Canal X",e.tvgName)}
    @Test fun noLogoUsesEmptyFallback() {assertEquals("",parse(playlist()).single().logo)}
    @Test fun unsafeLogoIgnored() {assertEquals("",parse(playlist("tvg-logo=\"file:///private/a.png\"")).single().logo)}
    @Test fun utf8BomAndWindowsLines() {assertEquals(1,parse("\uFEFF"+playlist().replace("\n","\r\n")).size)}
    @Test fun invalidUtf8Rejected() {assertThrows(IllegalStateException::class.java){M3u.parse(byteArrayOf(0xc3.toByte(),0x28))}}
    @Test fun multipleChannelsAndGroups() {val s="#EXTM3U\n#EXTINF:-1,A\n#EXTGRP:Deportes\nhttps://example.test/a\n#EXTINF:-1,B\nhttps://example.test/b";val a=parse(s);assertEquals(2,a.size);assertEquals("Deportes",a[0].group);assertEquals("",a[1].group)}
    @Test fun unsupportedProtocolsRejected() {for(url in listOf("file:///etc/passwd","content://a/private","javascript:alert(1)","rtmp://example.test/a","https://user:pass@example.test/live","https://example.test/x|Authorization=secret")) assertThrows(IllegalArgumentException::class.java){parse(playlist(url=url))}}
    @Test fun optionsNotExecutedOrForwarded() {val s=playlist().replace("https://example.test", "#EXTVLCOPT:http-user-agent=private\n#KODIPROP:inputstream.adaptive.license_key=secret\nhttps://example.test");assertEquals("https://example.test/live.m3u8",parse(s).single().url)}
    @Test fun hlsMediaPlaylistIsNotChannelLibrary() {assertThrows(IllegalStateException::class.java){parse("#EXTM3U\n#EXT-X-TARGETDURATION:10\n#EXTINF:10,\nhttps://example.test/s.ts")}}
    @Test fun identicalRowsOnlyAreDeduplicated() {val a=playlist();assertEquals(1,parse(a+a.substringAfter('\n')).size);assertEquals(2,parse(a+a.substringAfter('\n').replace("Canal","Canal HD")).size)}
    @Test fun queryDoesNotHideHlsType() {assertTrue(parse(playlist(url="https://example.test/a.m3u8?token=fake")).single().hls)}
    @Test fun sizeLimit() {assertThrows(IllegalArgumentException::class.java){M3u.parse(ByteArray(MAX_BYTES+1))}}
    @Test fun largeListAndChannelLimit() {val s=buildString {append("#EXTM3U\n");repeat(MAX_CHANNELS) {append("#EXTINF:-1,C$it\nhttps://example.test/$it\n")}};assertEquals(MAX_CHANNELS,parse(s).size);assertThrows(IllegalArgumentException::class.java){parse(s+"#EXTINF:-1,Overflow\nhttps://example.test/overflow\n")}}
    @Test fun httpStreamAcceptedButHttpsImportPolicyIndependent() {assertTrue(parse(playlist(url="http://example.test/x")).single().url.startsWith("http:"));assertFalse(SafeNetwork.valid("http://example.test/list",true))}
    @Test fun countryFallbackOnlyWhenMissing() {val a=M3u.parse(playlist().toByteArray(),"AR");assertEquals("AR",a.single().country);assertEquals("CL",M3u.parse(playlist("tvg-country=CL").toByteArray(),"AR").single().country)}
    @Test fun unsupportedRowsDoNotAbortCompatibleRows() {val p=playlist()+"#EXTINF:-1,Unsupported\nrtmp://example.test/live\n#EXTINF:-1,Other\nsrt://example.test/live\n";val r=M3u.parseReport(p.toByteArray());assertEquals(1,r.entries.size);assertEquals(2,r.summary.skipped);assertEquals(2,r.summary.reasons["Protocolo no compatible"])}
    @Test fun malformedMetadataAndMissingUrlsRecoverAtNextEntry() {val p="#EXTM3U\n#EXTINF:oops,Bad\nhttps://example.test/bad\n#EXTINF:-1,No URL\n"+playlist().substringAfter('\n');val r=M3u.parseReport(p.toByteArray());assertEquals(1,r.entries.size);assertEquals(2,r.summary.skipped)}
    @Test fun freeTvHeaderAndNoPublicStreamAreHandledWithoutEpgDownload() {val p=playlist().replace("#EXTM3U","#EXTM3U x-tvg-url=\"https://example.test/guide.xml,https://example.test/other.xml\"")+"#EXTINF:-1,Offline\n[NO PUBLIC STREAM]\n";val r=M3u.parseReport(p.toByteArray());assertEquals(1,r.entries.size);assertEquals(1,r.summary.skipped);assertEquals(1,r.summary.reasons["Sin señal pública"])}
    @Test fun issueReportNeverIncludesAddressesTokensOrNames() {val p=playlist()+"#EXTINF:-1,private-name\nhttps://user:pass@example.test/live?token=secret-value\n";val r=M3u.parseReport(p.toByteArray());val raw=r.summary.toString();assertFalse(raw.contains("secret-value"));assertFalse(raw.contains("private-name"));assertFalse(raw.contains("example.test"))}
    @Test fun importReportsDuplicatesAndIgnoredHeaders() {val p=playlist("http-user-agent=\"private\"");val r=M3u.parseReport((p+p.substringAfter('\n')).toByteArray());assertEquals(1,r.summary.duplicates);assertEquals(2,r.summary.ignoredOptions)}
    @Test fun parserCancellationAbortsBeforeReturningPartialImport() {var lines=0;assertThrows(java.util.concurrent.CancellationException::class.java){M3u.parseReport((playlist()+playlist().substringAfter('\n')).toByteArray(),"") {++lines>2}}}
    @Test fun reportExamplesAreBounded() {val p=playlist()+buildString {repeat(100) {append("#EXTINF:-1,Invalid\nrtmp://example.test/$it\n")}};val r=M3u.parseReport(p.toByteArray());assertEquals(100,r.summary.skipped);assertEquals(20,r.summary.examples.size)}
    @Test fun twentyFiveThousandEntriesAreSupported() {val p=buildString {append("#EXTM3U\n");repeat(25000) {append("#EXTINF:-1,C$it\nhttps://example.test/$it.m3u8\n")}};assertEquals(25000,M3u.parseReport(p.toByteArray()).summary.accepted)}

}

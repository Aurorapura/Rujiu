package app.rujiu.android.ingest.pc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PcImportUrlTest {
    private val token = "HUtt40jLDFfCsLpV7wdxn1pnUGxYxGcc"

    @Test
    fun parsesPrivateLinkAndBuildsOneTimeDownloadUrl() {
        val link = PcImportUrl.parse("http://192.168.1.50:51458/import/$token")
        assertEquals("192.168.1.50", link.host)
        assertEquals("192.168.1.50:51458", link.displayHost)
        assertEquals("$token", link.token)
        assertEquals("http://192.168.1.50:51458/import/$token?dl=1", link.downloadUrl.toString())
    }

    @Test
    fun acceptsTrailingSlashAndAlreadyDownloadQuery() {
        val plain = PcImportUrl.parse("http://10.0.0.8:51458/import/$token/")
        val withQuery = PcImportUrl.parse("http://10.0.0.8:51458/import/$token?dl=1")
        assertEquals("http://10.0.0.8:51458/import/$token", plain.url.toString())
        assertEquals(plain.downloadUrl, withQuery.downloadUrl)
    }

    @Test
    fun acceptsTheWholePrivateRangeButRejectsLocalhostAndLoopback() {
        assertEquals(token, PcImportUrl.parse("http://172.31.255.1:1/import/$token").token)
        assertEquals(token, PcImportUrl.parse("http://172.16.0.1:1/import/$token").token)
        assertEquals("192.168.31.2", PcImportUrl.parse("http://192.168.31.2:8080/import/$token").host)

        val localhostError =
            assertThrows(PcImportLinkException::class.java) {
                PcImportUrl.parse("http://localhost:8080/import/$token")
            }
        assertEquals("这是本机地址，在手机上打不开；请粘贴电脑局域网 IP 的链接", localhostError.message)
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("http://127.0.0.1:8080/import/$token") }
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("http://127.5.6.7:8080/import/$token") }
    }

    @Test
    fun publicAddressErrorExplainsSameWifiRequirement() {
        val error =
            assertThrows(PcImportLinkException::class.java) {
                PcImportUrl.parse("http://8.8.8.8:8080/import/$token")
            }
        assert(error.message!!.contains("同一个 Wi-Fi"))
    }

    @Test
    fun rejectsLinksThatCouldBeUsedForGenericTraffic() {
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("https://192.168.1.50:51458/import/$token") }
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("http://8.8.8.8:51458/import/$token") }
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("http://172.32.0.1/import/$token") }
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("http://172.15.0.1/import/$token") }
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("http://192.168.1.50/other/$token") }
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("http://192.168.1.50/import/$token/extra") }
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("http://192.168.1.50/import/$token?dl=2") }
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("http://192.168.1.50/import/$token#x") }
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("http://user:pass@192.168.1.50/import/$token") }
    }

    @Test
    fun rejectsGarbageAndInvalidTokens() {
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("") }
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("二维码扫出来的是字") }
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("http://192.168.1.50/import/short") }
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("http://192.168.1.50/import/$token extra") }
        assertThrows(PcImportLinkException::class.java) { PcImportUrl.parse("http://192.168.1.50/import/$token!") }
    }
}

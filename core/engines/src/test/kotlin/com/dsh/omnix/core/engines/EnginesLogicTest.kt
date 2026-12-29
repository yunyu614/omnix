package com.dsh.omnix.core.engines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class EnginesLogicTest {

    @Test
    fun hostsParserHandlesStandardAndAdblockFormats() {
        assertEquals("ads.example.com", SystemlessHostsEngine.parseHostLine("0.0.0.0 ads.example.com"))
        assertEquals("track.foo.cn", SystemlessHostsEngine.parseHostLine("127.0.0.1   track.foo.cn # comment"))
        assertEquals("banner.bar.org", SystemlessHostsEngine.parseHostLine("||banner.bar.org^"))
        assertNull(SystemlessHostsEngine.parseHostLine("127.0.0.1 localhost"))
        assertNull(SystemlessHostsEngine.parseHostLine("# 0.0.0.0 commented.com"))
        assertNull(SystemlessHostsEngine.parseHostLine("0.0.0.0 0.0.0.0"))
    }

    @Test
    fun ifwXmlBuilderProducesValidRulesAndNullWhenEmpty() {
        assertNull(ComponentControlEngine.buildIfwXml(mapOf("activity" to emptySet(), "service" to emptySet())))
        val xml = ComponentControlEngine.buildIfwXml(
            mapOf(
                "activity" to setOf("com.demo/.SplashAdActivity"),
                "service" to setOf("com.demo/.PushService")
            )
        )
        assertNotNull(xml)
        assertTrue(xml!!.contains("<rules>"))
        assertTrue(xml.contains("<activity block=\"true\" log=\"false\">"))
        assertTrue(xml.contains("component-filter name=\"com.demo/.SplashAdActivity\""))
        assertTrue(xml.contains("<service block=\"true\" log=\"false\">"))
    }

    @Test
    fun smartTaggerClassifiesAdPushBootAndAnalytics() {
        assertTrue(ComponentSmartTagger.ComponentTag.AD in ComponentSmartTagger.detectTags("com.bytedance.sdk.openadsdk.SplashAdActivity"))
        assertTrue(ComponentSmartTagger.ComponentTag.PUSH in ComponentSmartTagger.detectTags("com.xiaomi.mipush.sdk.PushMessageHandler"))
        assertTrue(ComponentSmartTagger.ComponentTag.BOOT in ComponentSmartTagger.detectTags("com.app.AutoStartBootReceiver"))
        assertTrue(ComponentSmartTagger.ComponentTag.ANALYTICS in ComponentSmartTagger.detectTags("com.umeng.analytics.TrackerService"))
    }

    @Test
    fun magicHeaderGuardAcceptsValidAndRejectsMismatchedImages() {
        val dir = Files.createTempDirectory("omnix_magic_test").toFile()
        try {
            val bootImg = File(dir, "boot.img").apply {
                writeBytes("ANDROID!".toByteArray(Charsets.US_ASCII) + ByteArray(16))
            }
            val vbmetaImg = File(dir, "vbmeta.img").apply {
                writeBytes("AVB0".toByteArray(Charsets.US_ASCII) + ByteArray(16))
            }
            val dtboImg = File(dir, "dtbo.img").apply {
                writeBytes(byteArrayOf(0xD7.toByte(), 0xB7.toByte(), 0xAB.toByte(), 0x1E.toByte()) + ByteArray(16))
            }

            // Valid matches
            assertNull(FlashPartitionEngine.verifyMagicHeader("init_boot_a", bootImg))
            assertNull(FlashPartitionEngine.verifyMagicHeader("boot_b", bootImg))
            assertNull(FlashPartitionEngine.verifyMagicHeader("vbmeta_a", vbmetaImg))
            assertNull(FlashPartitionEngine.verifyMagicHeader("dtbo_a", dtboImg))

            // Cross-partition mismatch MUST be rejected
            assertNotNull(FlashPartitionEngine.verifyMagicHeader("dtbo_a", bootImg))
            assertNotNull(FlashPartitionEngine.verifyMagicHeader("vbmeta", bootImg))
            assertNotNull(FlashPartitionEngine.verifyMagicHeader("init_boot", dtboImg))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun translationHelperDetectsChineseCorrectly() {
        assertTrue(TranslationEngine.containsMostlyChinese("这是一个用于优化系统的模块"))
        assertTrue(!TranslationEngine.containsMostlyChinese("A lightweight Zygisk module for Android"))
    }

    @Test
    fun catalogAndSpoofPresetsAreWellFormed() {
        assertTrue(EssentialCatalogEngine.entries.any { it.id == "freezerx" && it.category == CatalogCategory.AUTHOR_ECOSYSTEM })
        assertTrue(EssentialCatalogEngine.entries.any { it.id == "autopurge-pro" && it.isModuleZip })
        assertTrue(EssentialCatalogEngine.entries.any { it.id == "adblock-hub" && it.webUrl.startsWith("https://") })
        assertTrue(EssentialCatalogEngine.entries.any { it.id == "gkd-hub" && it.webUrl.startsWith("https://") })
        assertTrue(EssentialCatalogEngine.entries.none { it.id == "noactive" })
        assertTrue(EssentialCatalogEngine.entries.any { it.id == "lsposed" && it.isModuleZip })
        assertTrue(EssentialCatalogEngine.entries.any { it.id == "shizuku" && !it.isModuleZip })
        assertTrue(DeviceSpoofEngine.presets.all { it.usageCategory.isNotBlank() && it.props.isNotEmpty() })
    }
}

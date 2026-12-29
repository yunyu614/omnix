package com.dsh.omnix.core.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemCoreTest {

    @Test
    fun shellQuoteSafelyEscapesQuotesAndVariables() {
        assertEquals("'simple'", ShellExecutor.quote("simple"))
        assertEquals("'a'\"'\"'b'", ShellExecutor.quote("a'b"))
        assertEquals("'\$HOME; rm -rf /'", ShellExecutor.quote("\$HOME; rm -rf /"))
    }

    @Test
    fun batchFreezeUsesSingleSelinuxWindowWithGetenforceCheck() {
        val script = AdaptStrategy.buildAppActionScript(
            channel = FreezeChannel.SELINUX_WINDOW,
            packages = listOf("com.foo.app1", "com.bar.app2"),
            action = AppStateAction.DISABLE
        )
        assertNotNull(script)
        val s = script!!
        // SELinux window must open only once per batch
        assertEquals(1, Regex("setenforce 0").findAll(s).count())
        assertTrue(s.contains("ORIG=\$(getenforce"))
        assertTrue(s.contains("AFTER=\$(getenforce"))
        assertTrue(s.contains("__SELINUX_STATE__"))
        assertTrue(s.contains("com.foo.app1"))
        assertTrue(s.contains("com.bar.app2"))
    }

    @Test
    fun toolChannelReturnsNullScript() {
        assertNull(
            AdaptStrategy.buildAppActionScript(
                channel = FreezeChannel.TOOL,
                packages = listOf("com.foo.app"),
                action = AppStateAction.DISABLE
            )
        )
    }

    @Test
    fun moduleInstallCommandMatchesRootBackend() {
        val ksu = RootInfo(kind = RootKind.KSU, ksudPath = "/data/adb/ksud")
        val magisk = RootInfo(kind = RootKind.MAGISK, magiskPath = "/data/adb/magisk/magisk")
        val apatch = RootInfo(kind = RootKind.APATCH, apdPath = "/data/adb/apd")

        assertEquals("/data/adb/ksud module install '/tmp/m.zip'", AdaptStrategy.installModuleCmd(ksu, "'/tmp/m.zip'"))
        assertEquals("/data/adb/magisk/magisk --install-module '/tmp/m.zip'", AdaptStrategy.installModuleCmd(magisk, "'/tmp/m.zip'"))
        assertEquals("/data/adb/apd module install '/tmp/m.zip'", AdaptStrategy.installModuleCmd(apatch, "'/tmp/m.zip'"))
    }
}

package com.github.chsiching.worddrill.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallerPolicyTest {

    @Test
    fun `stock Android from 12 on installs without asking`() {
        assertTrue(installsWithoutAsking("Google", 36))
        assertTrue(installsWithoutAsking("samsung", 31))
    }

    @Test
    fun `HyperOS asks in the system's page`() {
        assertFalse(installsWithoutAsking("Xiaomi", 37))
        assertFalse(installsWithoutAsking("xiaomi", 36))
        assertFalse(installsWithoutAsking("XIAOMI", 33))
    }

    @Test
    fun `before Android 12 the system page is the only path`() {
        assertFalse(installsWithoutAsking("Google", 30))
        assertFalse(installsWithoutAsking("Xiaomi", 26))
    }
}

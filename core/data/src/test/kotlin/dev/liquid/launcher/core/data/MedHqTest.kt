package dev.liquid.launcher.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MedHqTest {
    @Test
    fun theButtonIsFoundByTextOrDescription_anyCase_spacesIgnored() {
        assertTrue(MedHq.isArtifacts("Artifacts", null))
        assertTrue(MedHq.isArtifacts("ARTIFACTS", null))
        assertTrue(MedHq.isArtifacts("  artifacts\n", null))
        assertTrue(MedHq.isArtifacts(null, "Artifacts"))
        assertTrue(MedHq.isArtifacts("Chat", "artifacts"))
    }

    @Test
    fun otherTextsAreNotTheButton() {
        assertFalse(MedHq.isArtifacts(null, null))
        assertFalse(MedHq.isArtifacts("", ""))
        assertFalse(MedHq.isArtifacts("Artifact", null))
        assertFalse(MedHq.isArtifacts("My artifacts", null))
        assertFalse(MedHq.isArtifacts("New chat", "Open Claude"))
    }

    @Test
    fun theActionKeepsItsName() {
        assertEquals("med_hq", LauncherAction.MedHq.encode())
        assertEquals(LauncherAction.MedHq, LauncherAction.decode("med_hq"))
        assertEquals("Med HQ: Claude's Artifacts", LauncherAction.label(LauncherAction.MedHq) { null })
    }
}

package com.modloader.xtools.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AnimationDetectionTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun file(relative: String, content: String = "x"): File {
        val target = File(temp.root, relative)
        target.parentFile?.mkdirs()
        target.writeText(content)
        return target
    }

    private fun dir(relative: String): File {
        val target = File(temp.root, relative)
        target.mkdirs()
        return target
    }

    @Test
    fun classifiesKnownAnimationExecutables() {
        assertEquals(
            AnimationToolKind.NEMESIS,
            AnimationDetector.classifyExecutable("Nemesis Unlimited Behavior Engine.exe")
        )
        assertEquals(
            AnimationToolKind.FNIS,
            AnimationDetector.classifyExecutable("GenerateFNISforUsers.exe")
        )
        assertEquals(
            AnimationToolKind.CREATURE_PACK,
            AnimationDetector.classifyExecutable("GenerateFNISforCreatures.exe")
        )
        assertEquals(
            AnimationToolKind.NEXT_GEN,
            AnimationDetector.classifyExecutable("Pandora Behaviour Engine.exe")
        )
        assertEquals(
            AnimationToolKind.NEXT_GEN,
            AnimationDetector.classifyExecutable("Nemesis Next Gen.exe")
        )
        assertNull(AnimationDetector.classifyExecutable("BodySlide.exe"))
        assertNull(AnimationDetector.classifyExecutable("GenerateFNISforUsers.txt"))
    }

    @Test
    fun findsAnimationToolsInGameAndMods() {
        val gameRoot = dir("game")
        val nemesis = file(
            "game/Data/Nemesis_Engine/Nemesis Unlimited Behavior Engine.exe"
        )
        val mods = listOf(
            dir("mods/fnis").also {
                file("mods/fnis/GenerateFNISforUsers.exe")
            },
            dir("mods/nextgen").also {
                file("mods/nextgen/Nemesis Next Gen.exe")
            },
            dir("mods/creature").also {
                file("mods/creature/GenerateFNISforCreatures.exe")
            },
            dir("mods/unrelated").also {
                file("mods/unrelated/BodySlide.exe")
            }
        )

        val tools = ToolLocator.findTools(mods, gameRoot)
        assertEquals(4, tools.size)
        assertTrue(tools.any { it.kind == AnimationToolKind.NEMESIS && it.exe == nemesis })
        assertTrue(tools.any { it.kind == AnimationToolKind.FNIS })
        assertTrue(tools.any { it.kind == AnimationToolKind.NEXT_GEN })
        assertTrue(tools.any { it.kind == AnimationToolKind.CREATURE_PACK })
        assertEquals(nemesis, ToolLocator.findNemesis(mods, gameRoot))
    }

    @Test
    fun detectsAnimationModSignalsAndIgnoresUnrelatedMods() {
        dir("mods/AnimationMod/meshes/actors/character/animations")
        file("mods/AnimationMod/meshes/actors/character/animations/run.hkx", "anim")
        file("mods/AnimationMod/meshes/actors/character/behaviors/default.hkx", "behavior")
        file("mods/AnimationMod/FNIS_Example.txt", "fnis")
        dir("mods/AnimationMod/Nemesis_Engine")

        dir("mods/CreatureMod")
        file("mods/CreatureMod/FNIS_CreaturePack.txt", "creature")
        file("mods/CreatureMod/meshes/animations/pack.hkx", "anim")

        file("mods/TextureMod/textures/armor.dds", "texture")
        file("mods/AnimationMod/readme.txt", "readme")

        val mods = ToolLocator.findAnimationMods(
            listOf(
                File(temp.root, "mods/AnimationMod"),
                File(temp.root, "mods/CreatureMod"),
                File(temp.root, "mods/TextureMod")
            )
        )
        assertEquals(2, mods.size)

        val animation = mods.first { it.name == "AnimationMod" }
        assertTrue(animation.hasAnimations)
        assertTrue(animation.hasBehaviors)
        assertTrue(animation.hasFnis)
        assertTrue(animation.hasNemesis)
        assertFalse(animation.hasCreaturePack)
        assertTrue(animation.signals.contains(AnimationMod.SIGNAL_NEMESIS))
        assertTrue(animation.signals.contains(AnimationMod.SIGNAL_FNIS))
        assertTrue(animation.signals.contains(AnimationMod.SIGNAL_CHARACTER_ANIMATIONS))
        assertTrue(animation.signals.contains(AnimationMod.SIGNAL_BEHAVIOR_FILES))

        val creature = mods.first { it.name == "CreatureMod" }
        assertTrue(creature.hasCreaturePack)
        assertTrue(creature.hasAnimations)
        assertTrue(creature.signals.contains(AnimationMod.SIGNAL_CREATURE_PACK))
        assertTrue(creature.signals.contains(AnimationMod.SIGNAL_ANIMATIONS))
        assertNotNull(mods.firstOrNull { it.name == "AnimationMod" })
    }
}

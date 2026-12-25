package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.AttuneCampfireEvaluation
import com.example.data.AttuneCampfirePlanner
import com.example.data.AttuneChainDefinition
import com.example.data.AttuneDefinitionPackage
import com.example.data.AttunePackageDiff
import com.example.data.AttunePrerequisiteMode
import com.example.data.AttuneSnapshot
import com.example.data.AttuneStepDefinition
import com.example.data.AttuneStepKind
import com.example.data.AttuneStepState
import com.example.data.AttuneToonRecord
import com.example.data.AttuneZipImportResult
import com.example.data.AttuneZipImporter
import com.example.data.MaruTransferBundle
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.canonicalAttuneDefinitionsString
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.components.CampfireAttuneBreakdownSheet
import com.example.ui.components.CampfireAttuneCard
import com.example.ui.components.formatAttunePrerequisiteLabel
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Focused regression tests for alternative (`OR` / [AttunePrerequisiteMode.ANY]) prerequisites
 * modeled on verified Attune Forever 16001-52 semantics (chain 60 Naxxramas-shaped fixtures and
 * general branching graphs), without embedding addon source code.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AttuneAlternativePrereqsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val nowMs = 1_700_003_600_000L
    private val freshSurveyEpochSec = (nowMs - 15 * 60_000L) / 1000L
    private val staleSurveyEpochSec = (nowMs - 10L * 24 * 60 * 60 * 1000L) / 1000L

    private fun hero(level: Int = 60, name: String = "Tala-Nordanaar") = ForeverCharacter(
        id = "char_tala",
        name = name,
        wowClass = WowClass.PRIEST,
        spec = "Holy",
        level = level,
        averageItemLevel = if (level >= 60) 64 else 55,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.ALLIANCE,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun buildZipBytes(entries: Map<String, String>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    private fun defaultToc(version: String = "16001-52"): String = """
        ## Interface: 16001
        ## Title: Attune
        ## Version: $version
        Locales\enUS.lua
        AttuneData.lua
    """.trimIndent()

    private fun naxxShapedLocale(): String = """
        local Lang = AttuneLang
        Lang["Attuned"] = "Complete"
        Lang["Q1_9121"] = "The Dread Citadel - Naxxramas"
        Lang["Q2_9121"] = "Bring 5 Arcane Crystals, 2 Nexus Crystals, 1 Righteous Orb, and 60g while Honored."
        Lang["Q1_9122"] = "The Dread Citadel - Naxxramas"
        Lang["Q2_9122"] = "Bring 2 Arcane Crystals, 1 Nexus Crystal, and 30g while Revered."
        Lang["Q1_9123"] = "The Dread Citadel - Naxxramas"
        Lang["Q2_9123"] = "Complete at no material cost while Exalted."
    """.trimIndent()

    private fun naxxShapedDataLua(
        endFollows: String = "40|50|60",
        repOrFlag: Boolean = true,
        repStage: Int = 10
    ): String {
        val orAttr = if (repOrFlag) "OR = true," else ""
        return """
            Attune_Data = {
                attunes = {
                    {
                        ID = "60",
                        NAME = "Naxxramas",
                        GROUP = "RAIDS",
                        FACTION = "Both",
                        SHOWRAIDPLANNER = 1,
                    },
                },
                steps = {
                    { ID_ATTUNE = "60", ID = "5", TYPE = "Level", STEP = "Reach level 60", ID_WOWHEAD = "60", FOLLOWS = "0", STAGE = "5" },
                    { ID_ATTUNE = "60", ID = "10", TYPE = "Rep", STEP = "Honored with Argent Dawn", LOCATION = "529", ID_WOWHEAD = "9000", FOLLOWS = "5", STAGE = "$repStage", $orAttr },
                    { ID_ATTUNE = "60", ID = "20", TYPE = "Rep", STEP = "Revered with Argent Dawn", LOCATION = "529", ID_WOWHEAD = "21000", FOLLOWS = "5", STAGE = "$repStage", $orAttr },
                    { ID_ATTUNE = "60", ID = "30", TYPE = "Rep", STEP = "Exalted with Argent Dawn", LOCATION = "529", ID_WOWHEAD = "42000", FOLLOWS = "5", STAGE = "$repStage", $orAttr },
                    { ID_ATTUNE = "60", ID = "40", TYPE = "Quest", LOCATION = "Eastern Plaguelands", ID_WOWHEAD = "9121", FOLLOWS = "10", STAGE = "20" },
                    { ID_ATTUNE = "60", ID = "50", TYPE = "Quest", LOCATION = "Eastern Plaguelands", ID_WOWHEAD = "9122", FOLLOWS = "20", STAGE = "20" },
                    { ID_ATTUNE = "60", ID = "60", TYPE = "Quest", LOCATION = "Eastern Plaguelands", ID_WOWHEAD = "9123", FOLLOWS = "30", STAGE = "20" },
                    { ID_ATTUNE = "60", ID = "90", TYPE = "End", STEP = "Attuned", ID_WOWHEAD = "0", FOLLOWS = "$endFollows", STAGE = "30" },
                },
            }
        """.trimIndent()
    }

    private fun importNaxxShaped(
        dataLua: String = naxxShapedDataLua(),
        version: String = "16001-52"
    ): AttuneDefinitionPackage {
        val bytes = buildZipBytes(
            linkedMapOf(
                "Attune/Attune.toc" to defaultToc(version),
                "Attune/Locales/enUS.lua" to naxxShapedLocale(),
                "Attune/AttuneData.lua" to dataLua
            )
        )
        val result = AttuneZipImporter.importFromBytes(bytes, "Attune-Forever-v$version.zip")
        assertTrue("Expected import success, got $result", result is AttuneZipImportResult.Success)
        return (result as AttuneZipImportResult.Success).pkg
    }

    private fun snapshotWith(
        doneSteps: Set<String> = emptySet(),
        nextSteps: Set<String> = emptySet(),
        attunedPct: Map<String, Int> = emptyMap(),
        skippedChains: Set<String> = emptySet(),
        level: Int = 60,
        surveyEpochSec: Long = freshSurveyEpochSec
    ): AttuneSnapshot = AttuneSnapshot(
        addonVersion = "16001-52",
        toons = listOf(
            AttuneToonRecord(
                tableKey = "Tala",
                name = "Tala",
                wowClass = WowClass.PRIEST,
                level = level,
                faction = WowFaction.ALLIANCE,
                ownerRaw = 1,
                surveyEpochSec = surveyEpochSec,
                addonVersion = "16001-52",
                attunedPercentages = attunedPct,
                doneSteps = doneSteps,
                nextSteps = nextSteps,
                skippedChains = skippedChains
            )
        ),
        syncedAtMs = nowMs
    )

    @Test
    fun importer_parsesNaxxShapedOrChain_preservesStageChoiceDirectionsAndFaction529() {
        val pkg = importNaxxShaped()
        assertEquals(1, pkg.chainCount)
        assertEquals(0, pkg.totalSkippedChainCount)

        val naxx = pkg.allChains.single()
        assertEquals("60", naxx.chainId)
        assertEquals("Naxxramas", naxx.chainName)
        assertEquals(60, naxx.minLevel)
        assertEquals("RAIDS", naxx.groupName)

        val step10 = naxx.steps.first { it.stepKey == "60-10" }
        val step20 = naxx.steps.first { it.stepKey == "60-20" }
        val step30 = naxx.steps.first { it.stepKey == "60-30" }
        assertTrue(step10.isOrChoice && step20.isOrChoice && step30.isOrChoice)
        assertEquals(10, step10.stage)
        assertEquals(529, step10.refId)
        assertTrue(step10.actionSummary.contains("Honored") && step10.actionSummary.contains("Argent Dawn"))
        assertTrue(step20.actionSummary.contains("Revered") && step20.actionSummary.contains("Argent Dawn"))
        assertTrue(step30.actionSummary.contains("Exalted") && step30.actionSummary.contains("Argent Dawn"))

        val qHonored = naxx.steps.first { it.stepKey == "60-40" }
        val qRevered = naxx.steps.first { it.stepKey == "60-50" }
        val qExalted = naxx.steps.first { it.stepKey == "60-60" }
        assertEquals("The Dread Citadel - Naxxramas", qHonored.questTitle)
        assertEquals("The Dread Citadel - Naxxramas", qRevered.questTitle)
        assertEquals("The Dread Citadel - Naxxramas", qExalted.questTitle)
        assertEquals(9121, qHonored.questId)
        assertEquals(9122, qRevered.questId)
        assertEquals(9123, qExalted.questId)
        assertTrue(qHonored.directions.orEmpty().contains("60g"))
        assertTrue(qRevered.directions.orEmpty().contains("30g"))
        assertTrue(qExalted.directions.orEmpty().contains("no material cost", ignoreCase = true))

        val endStep = naxx.steps.first { it.stepKey == "60-90" }
        assertEquals(AttuneStepKind.END, endStep.stepKind)
        assertEquals(AttunePrerequisiteMode.ANY, endStep.prerequisiteMode)
        assertEquals(listOf("60-40", "60-50", "60-60"), endStep.prerequisiteStepKeys)
        assertEquals(30, endStep.stage)
    }

    @Test
    fun planner_enforcesLevel60Gate_andNeverCompletesFromRepRowsAlone() {
        val naxx = importNaxxShaped().allChains.single()

        // Lv 59 must never see Naxxramas recommended, even with rep rows recorded
        val lv59Eval = AttuneCampfirePlanner.evaluate(
            snapshot = snapshotWith(doneSteps = setOf("60-10", "60-20", "60-30"), level = 59),
            character = hero(level = 59),
            chainDefinition = naxx,
            nowMs = nowMs
        )
        assertTrue("Expected UnderLeveled for Lv 59, got $lv59Eval", lv59Eval is AttuneCampfireEvaluation.UnderLeveled)
        assertEquals(60, (lv59Eval as AttuneCampfireEvaluation.UnderLeveled).requiredLevel)

        // Unknown / unsynced rep at Lv 60: rep choices are ready, never assumed complete
        val unsynced = AttuneCampfirePlanner.evaluateAll(
            snapshot = null,
            character = hero(level = 60),
            chains = listOf(naxx),
            nowMs = nowMs
        ) as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertTrue(unsynced.hasAlternativePaths)
        assertEquals(3, unsynced.alternativePathCount)
        assertEquals(3, unsynced.readyAlternativeCount)
        assertEquals(AttuneStepState.DONE, unsynced.steps.first { it.step.stepKey == "60-5" }.state)
        assertEquals(AttuneStepState.READY_NEXT, unsynced.steps.first { it.step.stepKey == "60-10" }.state)
        assertEquals(AttuneStepState.LOCKED_PREREQ, unsynced.steps.first { it.step.stepKey == "60-40" }.state)

        // Step 5 alone, 5+10, 5+10+20, and 5+10+20+30 must NEVER finish the chain
        val repOnlyProgressions = listOf(
            setOf("60-5"),
            setOf("60-5", "60-10"),
            setOf("60-5", "60-10", "60-20"),
            setOf("60-5", "60-10", "60-20", "60-30")
        )
        for (done in repOnlyProgressions) {
            val eval = AttuneCampfirePlanner.evaluate(
                snapshot = snapshotWith(doneSteps = done),
                character = hero(level = 60),
                chainDefinition = naxx,
                nowMs = nowMs
            )
            assertTrue(
                "Rep-only steps $done must NOT complete Naxxramas; got $eval",
                eval is AttuneCampfireEvaluation.VerifiedStepAvailable
            )
            val available = eval as AttuneCampfireEvaluation.VerifiedStepAvailable
            assertTrue(available.hasAlternativePaths)
            assertEquals(3, available.alternativePathCount)
        }

        // With Honored (5+10), planner prefers the unlocked quest (60-40) over higher-rep upgrades
        val honoredEval = AttuneCampfirePlanner.evaluate(
            snapshot = snapshotWith(doneSteps = setOf("60-5", "60-10")),
            character = hero(level = 60),
            chainDefinition = naxx,
            nowMs = nowMs
        ) as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertEquals("60-40", honoredEval.nextStep.stepKey)
        assertEquals("Honored", honoredEval.steps.first { it.step.stepKey == "60-40" }.pathQualifier)
        assertEquals("Revered", honoredEval.steps.first { it.step.stepKey == "60-50" }.pathQualifier)
        assertEquals("Exalted", honoredEval.steps.first { it.step.stepKey == "60-60" }.pathQualifier)

        // With Exalted rep rows only (5+10+20+30), all 3 quest alternatives are ready
        val exaltedEval = AttuneCampfirePlanner.evaluate(
            snapshot = snapshotWith(doneSteps = setOf("60-5", "60-10", "60-20", "60-30")),
            character = hero(level = 60),
            chainDefinition = naxx,
            nowMs = nowMs
        ) as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertEquals(3, exaltedEval.readyAlternativeCount)
        assertTrue(exaltedEval.steps.filter { it.step.stepKey in setOf("60-40", "60-50", "60-60") }
            .all { it.state == AttuneStepState.READY_NEXT && it.isAlternativePath })
    }

    @Test
    fun planner_completesIndependentlyOnEachQuestBranch_endOnly_100Pct_andBackfilledSnapshot() {
        val naxx = importNaxxShaped().allChains.single()
        val scenarios = listOf(
            "Honored quest 9121 alone" to snapshotWith(doneSteps = setOf("60-40")),
            "Revered quest 9122 alone" to snapshotWith(doneSteps = setOf("60-50")),
            "Exalted quest 9123 alone" to snapshotWith(doneSteps = setOf("60-60")),
            "End-only snapshot" to snapshotWith(doneSteps = setOf("60-90")),
            "Authoritative 100%" to snapshotWith(attunedPct = mapOf("60" to 100)),
            "Fully backfilled record" to snapshotWith(
                doneSteps = setOf("60-5", "60-10", "60-20", "60-30", "60-40", "60-50", "60-60", "60-90"),
                attunedPct = mapOf("60" to 100)
            )
        )
        for ((label, snap) in scenarios) {
            val eval = AttuneCampfirePlanner.evaluate(
                snapshot = snap,
                character = hero(level = 60),
                chainDefinition = naxx,
                nowMs = nowMs
            )
            assertTrue("$label should complete Naxxramas, got $eval", eval is AttuneCampfireEvaluation.Completed)
            assertFalse("$label should hide Campfire card", eval.shouldShowCampfireCard)
        }
    }

    @Test
    fun planner_handlesGeneralAnyMergeAndAndGates_andEffectiveMinLevelUsesMinForAnyBranch() {
        val dataLua = """
            Attune_Data = {
                attunes = {
                    { ID = "700", NAME = "Split Path Trial", GROUP = "DUNGEONS", FACTION = "Both" },
                },
                steps = {
                    { ID_ATTUNE = "700", ID = "5", TYPE = "Level", STEP = "Reach level 50", ID_WOWHEAD = "50", FOLLOWS = "0" },
                    { ID_ATTUNE = "700", ID = "10", TYPE = "Quest", NAME = "Quick Path", ID_WOWHEAD = "7001", FOLLOWS = "5" },
                    { ID_ATTUNE = "700", ID = "15", TYPE = "Level", STEP = "Reach level 55", ID_WOWHEAD = "55", FOLLOWS = "5" },
                    { ID_ATTUNE = "700", ID = "20", TYPE = "Quest", NAME = "High Path", ID_WOWHEAD = "7002", FOLLOWS = "15" },
                    { ID_ATTUNE = "700", ID = "30", TYPE = "Quest", NAME = "Shared Merge", ID_WOWHEAD = "7003", FOLLOWS = "10|20" },
                    { ID_ATTUNE = "700", ID = "40", TYPE = "Quest", NAME = "Side Task", ID_WOWHEAD = "7004", FOLLOWS = "5" },
                    { ID_ATTUNE = "700", ID = "90", TYPE = "End", STEP = "Complete", ID_WOWHEAD = "0", FOLLOWS = "30&40" },
                },
            }
        """.trimIndent()
        val chain = importNaxxShaped(dataLua).allChains.single()
        val merge = chain.steps.first { it.stepKey == "700-30" }
        assertEquals(AttunePrerequisiteMode.ANY, merge.prerequisiteMode)
        assertEquals(50, merge.minLevel) // minOf(50, 55), NOT maxOf(50, 55)
        val end = chain.steps.first { it.stepKey == "700-90" }
        assertEquals(AttunePrerequisiteMode.ALL, end.prerequisiteMode)

        // With neither 10 nor 20 done, 30 is locked with ANY mode
        val locked = AttuneCampfirePlanner.evaluate(
            snapshot = snapshotWith(doneSteps = setOf("700-5"), level = 52),
            character = hero(level = 52),
            chainDefinition = chain,
            nowMs = nowMs
        ) as AttuneCampfireEvaluation.VerifiedStepAvailable
        val evalMergeLocked = locked.steps.first { it.step.stepKey == "700-30" }
        assertEquals(AttuneStepState.LOCKED_PREREQ, evalMergeLocked.state)
        assertEquals(AttunePrerequisiteMode.ANY, evalMergeLocked.prerequisiteMode)
        assertEquals(
            "Requires any of: Quick Path, High Path",
            formatAttunePrerequisiteLabel(evalMergeLocked.missingPrereqTitles, emptyMap(), evalMergeLocked.prerequisiteMode)
        )

        // Completing Quick Path (700-10) unlocks Shared Merge (700-30) even without High Path (700-20)
        val unlocked = AttuneCampfirePlanner.evaluate(
            snapshot = snapshotWith(doneSteps = setOf("700-5", "700-10"), level = 52),
            character = hero(level = 52),
            chainDefinition = chain,
            nowMs = nowMs
        ) as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertEquals(AttuneStepState.READY_NEXT, unlocked.steps.first { it.step.stepKey == "700-30" }.state)

        // End requires BOTH 30 AND 40: completing 30 alone must NOT finish the chain
        val stillOpen = AttuneCampfirePlanner.evaluate(
            snapshot = snapshotWith(doneSteps = setOf("700-5", "700-10", "700-30"), level = 52),
            character = hero(level = 52),
            chainDefinition = chain,
            nowMs = nowMs
        )
        assertTrue(stillOpen is AttuneCampfireEvaluation.VerifiedStepAvailable)

        // Completing 30 AND 40 finishes the chain
        val finished = AttuneCampfirePlanner.evaluate(
            snapshot = snapshotWith(doneSteps = setOf("700-5", "700-10", "700-30", "700-40"), level = 52),
            character = hero(level = 52),
            chainDefinition = chain,
            nowMs = nowMs
        )
        assertTrue(finished is AttuneCampfireEvaluation.Completed)
    }

    @Test
    fun importer_rejectsMixedMalformedAndUnknownModes_andIgnoresPipeInsideIdWowhead() {
        val rejectedFollows = listOf(
            "mixed pipe and amp" to "40&50|60",
            "mixed comma and pipe" to "40,50|60",
            "mixed word AND/OR" to "40 AND 50 OR 60",
            "trailing pipe" to "40|",
            "leading pipe" to "|50",
            "double pipe" to "40||50",
            "XOR table mode" to "{ MODE = \"XOR\", \"40\", \"50\" }",
            "ambiguous OR table" to "{ \"40|50\", \"60\" }"
        )
        for ((label, expr) in rejectedFollows) {
            val formattedFollows = if (expr.startsWith("{")) expr else "\"$expr\""
            val lua = naxxShapedDataLua().replace("FOLLOWS = \"40|50|60\"", "FOLLOWS = $formattedFollows")
            val res = AttuneZipImporter.importFromBytes(
                buildZipBytes(
                    linkedMapOf(
                        "Attune/Attune.toc" to defaultToc(),
                        "Attune/Locales/enUS.lua" to naxxShapedLocale(),
                        "Attune/AttuneData.lua" to lua
                    )
                ),
                "bad-$label.zip"
            )
            assertTrue("Expected Error for $label ($expr), got $res", res is AttuneZipImportResult.Error)
        }

        // Missing prereq reference & cycle must remain rejected
        val missingRefLua = naxxShapedDataLua(endFollows = "40|999")
        val missingRefRes = AttuneZipImporter.importFromBytes(
            buildZipBytes(
                linkedMapOf(
                    "Attune/Attune.toc" to defaultToc(),
                    "Attune/Locales/enUS.lua" to naxxShapedLocale(),
                    "Attune/AttuneData.lua" to missingRefLua
                )
            ),
            "missing-ref.zip"
        )
        assertTrue(missingRefRes is AttuneZipImportResult.Error)

        val cycleLua = naxxShapedDataLua().replace("FOLLOWS = \"10\"", "FOLLOWS = \"40\"")
        val cycleRes = AttuneZipImporter.importFromBytes(
            buildZipBytes(
                linkedMapOf(
                    "Attune/Attune.toc" to defaultToc(),
                    "Attune/Locales/enUS.lua" to naxxShapedLocale(),
                    "Attune/AttuneData.lua" to cycleLua
                )
            ),
            "cycle.zip"
        )
        assertTrue(cycleRes is AttuneZipImportResult.Error)

        // A pipe inside ID_WOWHEAD must never be parsed as an OR prerequisite operator
        val pipeInIdLua = """
            Attune_Data = {
                attunes = { { ID = "800", NAME = "Pipe In Id", GROUP = "DUNGEONS", FACTION = "Both" } },
                steps = {
                    { ID_ATTUNE = "800", ID = "10", TYPE = "Quest", NAME = "First", ID_WOWHEAD = "8001|8002", FOLLOWS = "0" },
                    { ID_ATTUNE = "800", ID = "90", TYPE = "End", STEP = "Complete", ID_WOWHEAD = "0", FOLLOWS = "10" },
                },
            }
        """.trimIndent()
        val pipeInIdRes = AttuneZipImporter.importFromBytes(
            buildZipBytes(
                linkedMapOf(
                    "Attune/Attune.toc" to defaultToc(),
                    "Attune/Locales/enUS.lua" to naxxShapedLocale(),
                    "Attune/AttuneData.lua" to pipeInIdLua
                )
            ),
            "pipe-in-id.zip"
        )
        if (pipeInIdRes is AttuneZipImportResult.Success) {
            val step10 = pipeInIdRes.pkg.allChains.single().steps.first { it.stepKey == "800-10" }
            assertEquals(AttunePrerequisiteMode.ALL, step10.prerequisiteMode)
            assertTrue(step10.prerequisiteStepKeys.isEmpty())
        }
    }

    @Test
    fun persistence_hash_diff_phoneTransfer_andLegacyDecode_preserveAlternativeSemantics() {
        val pkgOr = importNaxxShaped(dataLua = naxxShapedDataLua(endFollows = "40|50|60"))
        val pkgAnd = importNaxxShaped(dataLua = naxxShapedDataLua(endFollows = "40&50&60"))
        val pkgStageChanged = importNaxxShaped(dataLua = naxxShapedDataLua(endFollows = "40|50|60", repStage = 15))
        val pkgChoiceChanged = importNaxxShaped(dataLua = naxxShapedDataLua(endFollows = "40|50|60", repOrFlag = false))

        // Canonical semantic hash must distinguish OR vs AND, stage, and OR choice flag
        assertNotEquals(
            canonicalAttuneDefinitionsString(pkgOr.allChains),
            canonicalAttuneDefinitionsString(pkgAnd.allChains)
        )
        assertNotEquals(
            canonicalAttuneDefinitionsString(pkgOr.allChains),
            canonicalAttuneDefinitionsString(pkgStageChanged.allChains)
        )
        assertNotEquals(
            canonicalAttuneDefinitionsString(pkgOr.allChains),
            canonicalAttuneDefinitionsString(pkgChoiceChanged.allChains)
        )

        val diffMode = AttunePackageDiff.compute(previous = pkgOr, incoming = pkgAnd)
        assertTrue(diffMode.hasDefinitionChanges)
        assertTrue(
            "Expected prereq mode OR → AND diff, got ${diffMode.stepChanges}",
            diffMode.stepChanges.any { it.stepKey == "60-90" && it.summary.contains("OR → AND") }
        )

        val diffStage = AttunePackageDiff.compute(previous = pkgOr, incoming = pkgStageChanged)
        assertTrue(diffStage.hasDefinitionChanges)
        assertTrue(
            "Expected stage 10 → 15 diff, got ${diffStage.stepChanges}",
            diffStage.stepChanges.any { it.stepKey == "60-10" && it.summary.contains("stage 10 → 15") }
        )

        val diffChoice = AttunePackageDiff.compute(previous = pkgOr, incoming = pkgChoiceChanged)
        assertTrue(diffChoice.hasDefinitionChanges)
        assertTrue(
            "Expected choice flag true → false diff, got ${diffChoice.stepChanges}",
            diffChoice.stepChanges.any { it.stepKey == "60-10" && it.summary.contains("choice flag true → false") }
        )

        val diffSame = AttunePackageDiff.compute(previous = pkgOr, incoming = pkgOr)
        assertFalse(diffSame.hasDefinitionChanges)

        // SharedPreferences persistence round-trip
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "attune_alt_prereq_test_${System.nanoTime()}"
        val store = SharedPreferencesPersonalStore(context, prefsName)
        store.saveAttunePackage(pkgOr)
        val reloadedStore = SharedPreferencesPersonalStore(context, prefsName)
        val reloadedPkg = reloadedStore.state.value.attunePackage
        assertNotNull(reloadedPkg)
        val reloadedEnd = reloadedPkg!!.allChains.single().steps.first { it.stepKey == "60-90" }
        assertEquals(AttunePrerequisiteMode.ANY, reloadedEnd.prerequisiteMode)
        assertTrue(reloadedPkg.allChains.single().steps.first { it.stepKey == "60-10" }.isOrChoice)
        assertEquals(10, reloadedPkg.allChains.single().steps.first { it.stepKey == "60-10" }.stage)

        // Phone transfer round-trip
        val bundle = MaruTransferBundle(
            exportedAtEpochMs = nowMs,
            preferences = null,
            characters = listOf(hero()),
            simProfiles = emptyList(),
            personalState = PersonalLocalState(
                attunePackage = pkgOr,
                attuneSnapshot = snapshotWith(doneSteps = setOf("60-5", "60-10"), skippedChains = setOf("60"))
            )
        )
        val encoded = PhoneTransferCodec.encodeBundle(bundle)
        val decoded = PhoneTransferCodec.decodeBundle(encoded).getOrThrow()
        val transferredEnd = decoded.personalState.attunePackage!!.allChains.single().steps.first { it.stepKey == "60-90" }
        assertEquals(AttunePrerequisiteMode.ANY, transferredEnd.prerequisiteMode)
        assertTrue(decoded.personalState.attuneSnapshot!!.toons.single().skippedChains.contains("60"))

        // Legacy linear step defaults cleanly when new fields are absent
        val legacyChain = AttuneChainDefinition(
            chainId = "120",
            chainName = "Shadowforge Key",
            minLevel = 48,
            verifiedSource = "Legacy",
            steps = listOf(
                AttuneStepDefinition("120-10", "Dark Iron Legacy", "Complete Dark Iron Legacy", 48),
                AttuneStepDefinition("120-90", "Complete", "Attuned", 48, prerequisiteStepKeys = listOf("120-10"), stepKind = AttuneStepKind.END)
            )
        )
        assertEquals(AttunePrerequisiteMode.ALL, legacyChain.steps[1].prerequisiteMode)
        assertFalse(legacyChain.steps[0].isOrChoice)
        assertNull(legacyChain.steps[0].stage)
    }

    @Test
    fun ui_campfireAttuneCard_showsChooseOnePathWithoutMisleadingCounts() {
        val naxx = importNaxxShaped().allChains.single()
        val exaltedRepOnly = AttuneCampfirePlanner.evaluate(
            snapshot = snapshotWith(doneSteps = setOf("60-5", "60-10", "60-20", "60-30")),
            character = hero(level = 60),
            chainDefinition = naxx,
            nowMs = nowMs
        ) as AttuneCampfireEvaluation.VerifiedStepAvailable

        composeTestRule.setContent {
            MaruTheme {
                CampfireAttuneCard(
                    evaluation = exaltedRepOnly,
                    onOpenBreakdown = {},
                    onSync = {},
                    busySyncing = false
                )
            }
        }
        composeTestRule.onNodeWithTag("campfire_attune_progress_count")
            .assertIsDisplayed()
            .assertTextContains("Choose 1 of 3")
        composeTestRule.onNodeWithTag("campfire_attune_next_action")
            .assertIsDisplayed()
            .assertTextContains("Choose one path · 3 available")
    }

    @Test
    fun ui_campfireAttuneBreakdownSheet_showsStaleBannerAndDisambiguatesDuplicateQuestTitles() {
        val naxx = importNaxxShaped().allChains.single()
        val staleEval = AttuneCampfirePlanner.evaluate(
            snapshot = snapshotWith(
                doneSteps = setOf("60-5", "60-10"),
                surveyEpochSec = staleSurveyEpochSec
            ),
            character = hero(level = 60),
            chainDefinition = naxx,
            nowMs = nowMs
        ) as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertTrue(staleEval.isStale)

        composeTestRule.setContent {
            MaruTheme {
                CampfireAttuneBreakdownSheet(
                    evaluation = staleEval,
                    onDismiss = {},
                    onSync = {},
                    busySyncing = false
                )
            }
        }
        composeTestRule.onNodeWithTag("campfire_attune_sheet_meta")
            .assertIsDisplayed()
            .assertTextContains("Choose 1 of 3 paths", substring = true)
            .assertTextContains("Surveyed 10d ago", substring = true)
        composeTestRule.onNodeWithTag("campfire_attune_sheet_stale_banner")
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("campfire_attune_step_title_60-40")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("The Dread Citadel - Naxxramas (Honored)", substring = true)
        composeTestRule.onNodeWithTag("campfire_attune_step_title_60-50")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("The Dread Citadel - Naxxramas (Revered)", substring = true)
        composeTestRule.onNodeWithTag("campfire_attune_step_title_60-60")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("The Dread Citadel - Naxxramas (Exalted)", substring = true)
    }
}

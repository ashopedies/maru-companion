package com.example

import com.example.data.PoiseLuaParser
import com.example.data.PoiseProfileSnapshot
import com.example.data.SavedVariablesFormat
import com.example.data.SavedVariablesIdentity
import com.example.data.SavedVariablesImportResult
import com.example.data.SavedVariablesImportRouter
import com.example.data.SyndicatorCharacterSnapshot
import com.example.data.SyndicatorContainerKind
import com.example.data.SyndicatorLuaParser
import com.example.data.TrainerSpellsLuaParser
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedVariablesParsersTest {

    private fun hero(
        id: String,
        name: String,
        wowClass: WowClass,
        faction: WowFaction = WowFaction.HORDE
    ) = ForeverCharacter(
        id = id,
        name = name,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = faction,
        wowClass = wowClass,
        spec = "Default",
        level = 56,
        averageItemLevel = 52,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    @Test
    fun syndicator_extractsBagsBankTabsMailEquippedAndMoneyPerCharacter_ignoresEmptySlotsAndParsesForeverLinks() {
        val lua = """
            SYNDICATOR_DATA = {
                ["Version"] = 2,
                ["Characters"] = {
                    ["Drug Freeyth-CAMWOW EU5 Realm 7 PvE"] = {
                        ["details"] = {
                            ["character"] = "Drug Freeyth",
                            ["realm"] = "CAMWOW EU5 Realm 7 PvE",
                            ["realmNormalized"] = "CAMWOWEU5Realm7PvE",
                            ["className"] = "SHAMAN",
                            ["class"] = 7,
                            ["faction"] = "Horde",
                        },
                        ["money"] = 123456,
                        ["bags"] = {
                            {
                                {}, -- empty slot
                                {
                                    ["itemID"] = 10286,
                                    ["itemCount"] = 5,
                                    ["itemLink"] = "|cffffffff|Hitem:10286::::::::56::::::::::|h[Heart of the Wild]|h|r",
                                },
                                {},
                                {
                                    ["itemID"] = 13444,
                                    ["itemCount"] = 12,
                                    ["itemLink"] = "|cffffffff|Hitem:13444:0:0:0:0:0:0:0:56:0:0:0:0|h[Major Mana Potion]|h|r",
                                },
                            },
                            {
                                {},
                            },
                        },
                        ["characterBank"] = {
                            {
                                {
                                    ["itemID"] = 10286,
                                    ["itemCount"] = 3,
                                    ["itemLink"] = "|cffffffff|Hitem:10286::::::::56|h[Heart of the Wild]|h|r",
                                },
                                {},
                            },
                        },
                        ["bankTabs"] = {
                            {
                                ["name"] = "Herbs & Mats",
                                ["slots"] = {
                                    {},
                                    {
                                        ["itemID"] = 13463,
                                        ["itemCount"] = 14,
                                        ["itemLink"] = "|cffffffff|Hitem:13463::::::::56|h[Dreamfoil]|h|r",
                                    },
                                },
                            },
                        },
                        ["mail"] = {
                            {},
                            {
                                ["itemID"] = 10286,
                                ["itemCount"] = 2,
                                ["itemLink"] = "|cffffffff|Hitem:10286::::::::56|h[Heart of the Wild]|h|r",
                            },
                        },
                        ["equipped"] = {
                            [1] = {
                                ["itemID"] = 15074,
                                ["itemCount"] = 1,
                                ["itemLink"] = "|cff0070dd|Hitem:15074:0:0:0:0:0:0:0:56:0:0:0:0:0|h[Black Dragonscale Helm]|h|r",
                                ["isBound"] = true,
                            },
                            [2] = {},
                            [8] = {
                                ["itemID"] = 10222,
                                ["itemCount"] = 1,
                                ["itemLink"] = "|cff1eff00|Hitem:10222:1887:0:0:0:0:-12:987654:56:0:0:0|h[Nightshade Boots of the Gorilla]|h|r",
                                ["isBound"] = true,
                            },
                        },
                    },
                    ["Drug-CAMWOW EU5 Realm 7 PvE"] = {
                        ["details"] = {
                            ["character"] = "Drug",
                            ["realm"] = "CAMWOW EU5 Realm 7 PvE",
                            ["className"] = "WARRIOR",
                            ["faction"] = "Horde",
                        },
                        ["money"] = 999999,
                        ["bags"] = {
                            {
                                {
                                    ["itemID"] = 10286,
                                    ["itemCount"] = 4,
                                    ["itemLink"] = "|cffffffff|Hitem:10286::::::::60|h[Heart of the Wild]|h|r",
                                },
                            },
                        },
                        ["equipped"] = {
                            [16] = {
                                ["itemID"] = 19169,
                                ["itemCount"] = 1,
                                ["itemLink"] = "|cffa335ee|Hitem:19169::::::::60|h[Nightfall]|h|r",
                            },
                        },
                    },
                },
            }
        """.trimIndent()

        val parsed = SyndicatorLuaParser.parse(lua)
        assertEquals(2, parsed.dataVersion)
        assertEquals(2, parsed.characters.size)

        val drugFreeythHero = hero("shaman_1", "Drug Freeyth", WowClass.SHAMAN)
        val drugHero = hero("warrior_1", "Drug", WowClass.WARRIOR)
        val witaHero = hero("priest_1", "Wita", WowClass.PRIEST)

        val shamanInv = parsed.characterFor(drugFreeythHero)
        val warriorInv = parsed.characterFor(drugHero)
        assertNotNull(shamanInv)
        assertNotNull(warriorInv)
        assertNull("Unrelated character must not match", parsed.characterFor(witaHero))

        // Strict cross-character isolation for money and equipped gear
        assertEquals(123_456L, shamanInv!!.moneyCopper)
        assertEquals(999_999L, warriorInv!!.moneyCopper)
        assertEquals(2, shamanInv.equipped.size)
        assertTrue(shamanInv.equipped.none { it.itemId == 19169 })
        assertEquals(1, warriorInv.equipped.size)
        assertEquals(19169, warriorInv.equipped.single().itemId)

        // Forever multi-colon itemLink parsing (negative random suffixId + enchantId + name)
        val bootsSlot = shamanInv.equipped.first { it.itemId == 10222 }
        assertEquals(8, bootsSlot.slotIndex)
        assertEquals(1887, bootsSlot.enchantId)
        assertEquals(-12, bootsSlot.suffixId)
        assertEquals("Nightshade Boots of the Gorilla", bootsSlot.itemName)
        assertTrue(bootsSlot.isBound)

        // Bags, characterBank, bankTabs[].slots, and mail extracted cleanly while skipping empty {} slots
        assertEquals(2, shamanInv.bags.size)
        assertEquals(2, shamanInv.bank.size)
        assertTrue(shamanInv.bank.any { it.container == SyndicatorContainerKind.BANK && it.itemId == 10286 && it.itemCount == 3 })
        assertTrue(shamanInv.bank.any { it.container == SyndicatorContainerKind.BANK_TAB && it.tabName == "Herbs & Mats" && it.itemId == 13463 && it.itemCount == 14 })
        assertEquals(1, shamanInv.mail.size)
        assertEquals(10, shamanInv.ownedMaterialCounts[10286]) // 5 bags + 3 bank + 2 mail
        assertEquals(14, shamanInv.ownedMaterialCounts[13463])
        assertNull("Equipped items must not leak into ownedMaterialCounts", shamanInv.ownedMaterialCounts[15074])

        // Account-wide material aggregation preserves character attribution
        val summary = parsed.accountMaterialSummary()
        val hearts = summary[10286]
        assertNotNull(hearts)
        assertEquals("Heart of the Wild", hearts!!.itemName)
        assertEquals(14, hearts.totalCount) // 10 on Drug Freeyth + 4 on Drug
        assertEquals(2, hearts.byCharacter.size)
        val shamanBreakdown = hearts.byCharacter.values.first { it.characterName == "Drug Freeyth" }
        assertEquals(5, shamanBreakdown.bags)
        assertEquals(3, shamanBreakdown.bank)
        assertEquals(2, shamanBreakdown.mail)
        assertEquals(10, shamanBreakdown.total)
        val warriorBreakdown = hearts.byCharacter.values.first { it.characterName == "Drug" }
        assertEquals(4, warriorBreakdown.bags)
        assertEquals(0, warriorBreakdown.bank)
        assertEquals(4, warriorBreakdown.total)
    }

    @Test
    fun syndicator_fallsBackToSummariesWhenDataAbsent() {
        val summariesOnly = """
            SYNDICATOR_SUMMARIES = {
                ["Version"] = 5,
                ["Characters"] = {
                    ["ByRealm"] = {
                        ["CAMWOWEU5Realm7PvE"] = {
                            ["Wita Pargur"] = {
                                ["bags"] = { [13468] = 2 },
                                ["bank"] = { [13468] = 6 },
                                ["mail"] = { [13464] = 9 },
                            },
                            ["Wita"] = {
                                ["bags"] = { [13468] = 1 },
                            },
                        },
                    },
                },
            }
        """.trimIndent()

        val parsed = SyndicatorLuaParser.parse(summariesOnly)
        assertEquals(5, parsed.summariesVersion)
        assertEquals(2, parsed.characters.size)

        val witaPargur = parsed.characterNamed("Wita Pargur")
        val wita = parsed.characterNamed("Wita")
        assertNotNull(witaPargur)
        assertNotNull(wita)
        assertTrue(witaPargur!!.fromSummariesFallback)
        assertEquals(8, witaPargur.ownedMaterialCounts[13468])
        assertEquals(9, witaPargur.ownedMaterialCounts[13464])
        assertEquals(1, wita!!.ownedMaterialCounts[13468])
        assertNull(wita.ownedMaterialCounts[13464])
    }

    @Test
    fun trainerSpells_mergesRealmVariantsWithoutClobberingProfessions_andIsolatesPrefixNamedCharacters() {
        val lua = """
            TrainerSpells_Global = {
                ["characters"] = {
                    ["Drug Freeyth-Freeyth"] = {
                        ["name"] = "Drug Freeyth",
                        ["realm"] = "Freeyth",
                        ["class"] = "SHAMAN",
                        ["updatedAt"] = 1770000100,
                        ["professions"] = {
                            ["Alchemy"] = {
                                ["skillLevel"] = 245,
                                ["maxSkillLevel"] = 300,
                                ["recipes"] = {
                                    [11450] = true,
                                    [17553] = true,
                                },
                            },
                        },
                    },
                    ["Drug Freeyth-CAMWOWEU5Realm7PvE"] = {
                        ["name"] = "Drug Freeyth",
                        ["realm"] = "CAMWOWEU5Realm7PvE",
                        ["class"] = "SHAMAN",
                        ["updatedAt"] = 1770000900,
                        ["professions"] = {},
                    },
                    ["Drug Freeyth-CAMWOW EU5 Realm 7 PvE"] = {
                        ["name"] = "Drug Freeyth",
                        ["realm"] = "CAMWOW EU5 Realm 7 PvE",
                        ["class"] = "SHAMAN",
                        ["updatedAt"] = 1770000400,
                        ["professions"] = {
                            ["Alchemy"] = {
                                ["skillLevel"] = 250,
                                ["maxSkillLevel"] = 300,
                                ["recipes"] = {
                                    [17559] = true,
                                },
                            },
                            ["Herbalism"] = {
                                ["skillLevel"] = 265,
                                ["maxSkillLevel"] = 300,
                                ["recipes"] = {},
                            },
                        },
                    },
                    ["Drug-CAMWOW EU5 Realm 7 PvE"] = {
                        ["name"] = "Drug",
                        ["realm"] = "CAMWOW EU5 Realm 7 PvE",
                        ["class"] = "WARRIOR",
                        ["updatedAt"] = 1770000800,
                        ["professions"] = {
                            ["Blacksmithing"] = {
                                ["skillLevel"] = 180,
                                ["maxSkillLevel"] = 225,
                                ["recipes"] = {
                                    [2660] = true,
                                },
                            },
                        },
                    },
                    ["Wita Pargur-CAMWOW EU5 Realm 7 PvE"] = {
                        ["name"] = "Wita Pargur",
                        ["realm"] = "CAMWOW EU5 Realm 7 PvE",
                        ["class"] = "PRIEST",
                        ["updatedAt"] = 1770000700,
                        ["professions"] = {
                            ["Tailoring"] = {
                                ["skillLevel"] = 290,
                                ["maxSkillLevel"] = 300,
                                ["recipes"] = {
                                    [18401] = true,
                                },
                            },
                        },
                    },
                    ["Wita-CAMWOW EU5 Realm 7 PvE"] = {
                        ["name"] = "Wita",
                        ["realm"] = "CAMWOW EU5 Realm 7 PvE",
                        ["class"] = "MAGE",
                        ["updatedAt"] = 1770000600,
                        ["professions"] = {
                            ["Enchanting"] = {
                                ["skillLevel"] = 120,
                                ["maxSkillLevel"] = 225,
                                ["recipes"] = {
                                    [7421] = true,
                                },
                            },
                        },
                    },
                },
            }

            TrainerSpells_ProfessionData = {
                ["Alchemy"] = {
                    ["recipes"] = {
                        [11450] = { ["name"] = "Elixir of Greater Defense", ["itemID"] = 8951, ["skill"] = 195 },
                        [17553] = { ["name"] = "Mighty Troll's Blood Potion", ["itemID"] = 20004, ["skill"] = 245 },
                    },
                },
            }

            TrainerSpells_Data = {
                ["spells"] = {
                    [17559] = { ["name"] = "Elixir of Brute Force", ["profession"] = "Alchemy", ["itemID"] = 13453 },
                },
            }
        """.trimIndent()

        val parsed = TrainerSpellsLuaParser.parse(lua)
        // 3 Drug Freeyth realm variants merged into 1 + Drug + Wita Pargur + Wita = 4 distinct characters
        assertEquals(4, parsed.characters.size)

        val drugFreeyth = parsed.characterFor(hero("s1", "Drug Freeyth", WowClass.SHAMAN))
        val drug = parsed.characterFor(hero("w1", "Drug", WowClass.WARRIOR))
        val witaPargur = parsed.characterFor(hero("p1", "Wita Pargur", WowClass.PRIEST, WowFaction.ALLIANCE))
        val wita = parsed.characterFor(hero("m1", "Wita", WowClass.MAGE, WowFaction.ALLIANCE))

        assertNotNull(drugFreeyth)
        assertNotNull(drug)
        assertNotNull(witaPargur)
        assertNotNull(wita)

        // Realm variants merged cleanly; canonical realm avoids surname echo "Freeyth"
        assertEquals("CAMWOW EU5 Realm 7 PvE", drugFreeyth!!.realm)
        assertEquals(3, drugFreeyth.realmVariants.size)
        assertEquals(1770000900L, drugFreeyth.updatedAtEpochSec)

        // Newer empty professions = {} entry did NOT clobber Alchemy or Herbalism
        val alchemy = drugFreeyth.professions["Alchemy"]
        assertNotNull("Alchemy must survive newer empty professions entry", alchemy)
        assertEquals(250, alchemy!!.skillLevel)
        assertEquals(300, alchemy.maxSkillLevel)
        assertEquals(setOf(11450, 17553, 17559), alchemy.learnedSpellIds)
        assertEquals(265, drugFreeyth.professions["Herbalism"]?.skillLevel)
        assertNull("Drug's Blacksmithing must not leak onto Drug Freeyth", drugFreeyth.professions["Blacksmithing"])

        // Prefix-named characters stay strictly isolated
        assertEquals(setOf(2660), drug!!.professions["Blacksmithing"]?.learnedSpellIds)
        assertNull(drug.professions["Alchemy"])
        assertEquals(setOf(18401), witaPargur!!.professions["Tailoring"]?.learnedSpellIds)
        assertNull(witaPargur.professions["Enchanting"])
        assertEquals(setOf(7421), wita!!.professions["Enchanting"]?.learnedSpellIds)
        assertNull(wita.professions["Tailoring"])

        // Metadata enrichment resolves crafted item IDs and names from ProfessionData + Data
        assertEquals(setOf(8951, 20004, 13453), drugFreeyth.knownCraftedItemIds(parsed.spellMetadataById))
        val scannedAlchemy = drugFreeyth.toScannedProfessionRecipes(parsed.spellMetadataById)["Alchemy"]
        assertNotNull(scannedAlchemy)
        assertEquals(3, scannedAlchemy!!.learnedCount)
        assertTrue(scannedAlchemy.entries.any { it.name == "Elixir of Greater Defense" && it.craftedItemId == 8951 })
        assertTrue(scannedAlchemy.entries.any { it.name == "Elixir of Brute Force" && it.craftedItemId == 13453 })
    }

    @Test
    fun poise_handlesEmptyWeightsAndEmptyBank_extractsPerCharacterScalesAndOptionalExport() {
        val luaEmptyWeights = """
            PoiseDB = {
                ["chars"] = {
                    ["Drug Freeyth-CAMWOW EU5 Realm 7 PvE"] = {
                        ["name"] = "Drug Freeyth",
                        ["class"] = "SHAMAN",
                        ["scale"] = "Enhancement",
                        ["second"] = "Restoration",
                        ["bank"] = {},
                    },
                    ["Drug-CAMWOW EU5 Realm 7 PvE"] = {
                        ["name"] = "Drug",
                        ["class"] = "WARRIOR",
                        ["scale"] = "Fury",
                        ["second"] = "Protection",
                    },
                    ["Wita Pargur-CAMWOW EU5 Realm 7 PvE"] = {
                        ["name"] = "Wita Pargur",
                        ["class"] = "PRIEST",
                        ["scale"] = "Holy",
                        ["second"] = "Shadow",
                        ["bank"] = {
                            [13468] = 3,
                        },
                    },
                },
                ["weights"] = {},
                ["export"] = "PoiseV1:Enhancement:STR=1.8:INT=1.1",
            }
        """.trimIndent()

        val parsed = PoiseLuaParser.parse(luaEmptyWeights)
        assertEquals(3, parsed.characters.size)
        assertTrue(parsed.weightsByScale.isEmpty())
        assertEquals("PoiseV1:Enhancement:STR=1.8:INT=1.1", parsed.exportText)

        val shaman = parsed.characterFor(hero("s1", "Drug Freeyth", WowClass.SHAMAN))
        val warrior = parsed.characterFor(hero("w1", "Drug", WowClass.WARRIOR))
        val priest = parsed.characterFor(hero("p1", "Wita Pargur", WowClass.PRIEST, WowFaction.ALLIANCE))
        assertNotNull(shaman)
        assertNotNull(warrior)
        assertNotNull(priest)
        assertNull("Wita must not collide with Wita Pargur", parsed.characterNamed("Wita"))

        assertEquals("Enhancement", shaman!!.scale)
        assertEquals("Restoration", shaman.second)
        assertTrue(shaman.bankItems.isEmpty())
        assertNull(parsed.primaryWeightsFor(shaman))

        assertEquals("Fury", warrior!!.scale)
        assertEquals("Protection", warrior.second)
        assertTrue(warrior.bankItems.isEmpty())

        assertEquals("Holy", priest!!.scale)
        assertEquals("Shadow", priest.second)
        assertEquals(3, priest.bankItems[13468])

        // Populated weights + account bank attribution
        val luaWithWeights = """
            PoiseDB = {
                ["chars"] = {
                    ["Drug Freeyth-CAMWOW EU5 Realm 7 PvE"] = {
                        ["name"] = "Drug Freeyth",
                        ["class"] = "SHAMAN",
                        ["scale"] = "Enhancement",
                        ["second"] = "Elemental",
                        ["bank"] = { [13468] = 2 },
                    },
                    ["Wita Pargur-CAMWOW EU5 Realm 7 PvE"] = {
                        ["name"] = "Wita Pargur",
                        ["class"] = "PRIEST",
                        ["scale"] = "Holy",
                        ["bank"] = { [13468] = 5 },
                    },
                },
                ["weights"] = {
                    ["Enhancement"] = { ["Strength"] = 1.9, ["Agility"] = 1.5, ["Intellect"] = 1.1 },
                    ["Holy"] = { ["Healing"] = 2.0, ["MP5"] = 2.4 },
                },
            }
        """.trimIndent()

        val populated = PoiseLuaParser.parse(luaWithWeights)
        val enhShaman = populated.characterNamed("Drug Freeyth")!!
        val enhWeights = populated.primaryWeightsFor(enhShaman)
        assertNotNull(enhWeights)
        assertEquals(1.9, enhWeights!!["Strength"]!!, 0.001)
        assertEquals(1.1, enhWeights["Intellect"]!!, 0.001)
        assertNull(populated.secondaryWeightsFor(enhShaman))
        assertEquals(7, populated.accountBankSummary()[13468]?.totalCount)
        assertEquals(2, populated.accountBankSummary()[13468]?.byCharacter?.size)
    }

    @Test
    fun savedVariablesImportRouter_autoDetectsAllSupportedFormats() {
        val syndicatorLua = """SYNDICATOR_DATA = { ["Characters"] = { ["Drug Freeyth-EU"] = { ["money"] = 500 } } }"""
        val trainerLua = """TrainerSpells_Global = { ["characters"] = { ["Drug Freeyth-EU"] = { ["name"] = "Drug Freeyth", ["professions"] = {} } } }"""
        val poiseLua = """PoiseDB = { ["chars"] = { ["Wita Pargur-EU"] = { ["name"] = "Wita Pargur", ["scale"] = "Holy" } }, ["weights"] = {} }"""
        val maruBridgeLua = """MaruBridgeDB = { ["Drug Freeyth-EU"] = { ["name"] = "Drug Freeyth", ["materials"] = { [10286] = 3 } } }"""

        assertEquals(SavedVariablesFormat.SYNDICATOR, SavedVariablesImportRouter.detectFormat(syndicatorLua))
        assertEquals(SavedVariablesFormat.TRAINER_SPELLS, SavedVariablesImportRouter.detectFormat(trainerLua))
        assertEquals(SavedVariablesFormat.POISE, SavedVariablesImportRouter.detectFormat(poiseLua))
        assertEquals(SavedVariablesFormat.UNKNOWN, SavedVariablesImportRouter.detectFormat(maruBridgeLua))
        assertEquals(SavedVariablesFormat.UNKNOWN, SavedVariablesImportRouter.detectFormat("OtherAddonDB = { foo = 1 }"))

        assertTrue(SavedVariablesImportRouter.parse(syndicatorLua) is SavedVariablesImportResult.Syndicator)
        assertTrue(SavedVariablesImportRouter.parse(trainerLua) is SavedVariablesImportResult.TrainerSpells)
        assertTrue(SavedVariablesImportRouter.parse(poiseLua) is SavedVariablesImportResult.Poise)

        val legacyResult = SavedVariablesImportRouter.parse(maruBridgeLua)
        assertTrue(legacyResult is SavedVariablesImportResult.Unsupported)
        assertTrue((legacyResult as SavedVariablesImportResult.Unsupported).isLegacyMaruBridge)

        val otherResult = SavedVariablesImportRouter.parse("OtherAddonDB = { foo = 1 }")
        assertTrue(otherResult is SavedVariablesImportResult.Unsupported)
        assertFalse((otherResult as SavedVariablesImportResult.Unsupported).isLegacyMaruBridge)

        // PoiseDB.export fallback parsing when weights = {}
        val poisePawnExport = PoiseLuaParser.parse(
            """
            PoiseDB = {
                ["chars"] = {
                    ["Wita Pargur-Freeyth"] = {
                        ["name"] = "Wita Pargur",
                        ["class"] = "PRIEST",
                        ["scale"] = "Holy",
                    },
                },
                ["weights"] = {},
                ["export"] = '( Pawn: v1: "Holy": Intellect=1.4, Spirit=1.1, Healing=2.0 )',
            }
            """.trimIndent()
        )
        assertTrue(poisePawnExport.weightsByScale.isEmpty())
        assertTrue(poisePawnExport.weightsFromExportFallback)
        assertEquals(2.0, poisePawnExport.resolvedWeightsByScale()["Holy"]?.get("Healing") ?: 0.0, 0.001)

        // Exact identity check directly on SavedVariablesIdentity
        assertFalse(SavedVariablesIdentity.matchesExactCharacter("Drug", "Drug Freeyth"))
        assertFalse(SavedVariablesIdentity.matchesExactCharacter("Drug Freeyth", "Drug"))
        assertFalse(SavedVariablesIdentity.matchesExactCharacter("Wita", "Wita Pargur"))
        assertTrue(SavedVariablesIdentity.matchesExactCharacter("drug  freeyth", "Drug Freeyth"))
    }

    @Test
    fun syndicatorCharacterSnapshot_distinctItemCountDeduplicatesContainersAndIgnoresNonPositiveEntries() {
        val snapshot = SyndicatorCharacterSnapshot(
            characterId = "shaman_1",
            bagsByItemId = mapOf(
                13463 to 5,
                13468 to 2,
                99999 to 0,
                -1 to 4
            ),
            bankByItemId = mapOf(
                13463 to 8,
                10286 to 3,
                0 to 2
            ),
            mailByItemId = mapOf(
                13463 to 2,
                13464 to 4,
                88888 to -3
            ),
            moneyCopper = 12345L,
            syncedAtMs = 1_796_601_000_000L
        )

        // Item 13463 appears in bags, bank, and mail; unique positive item IDs are 13463, 13468, 10286, 13464.
        assertEquals(4, snapshot.distinctItemCount)
        assertEquals(15, snapshot.stockFor(13463)?.total)
        assertNull(snapshot.stockFor(99999))
        assertNull(snapshot.stockFor(88888))
        assertNull(snapshot.stockFor(-1))
        assertNull(snapshot.stockFor(0))
    }

    @Test
    fun poise_handlesGuidKeyedCharactersWithoutName_realmInName_andAceDbProfileKeys() {
        val shaman = hero("s1", "Drug Freeyth", WowClass.SHAMAN)
        val priest = hero("p1", "Wita Pargur", WowClass.PRIEST, WowFaction.ALLIANCE)
        val shortPriest = hero("p2", "Wita", WowClass.PRIEST, WowFaction.ALLIANCE)

        val guidAndRealmInNameLua = """
            PoiseDB = {
                ["chars"] = {
                    ["Player-1234-00ABCDEF"] = {
                        ["scale"] = "Enhancement Shaman",
                        ["second"] = "Restoration",
                    },
                    ["Player-1234-00DEAD01"] = {
                        ["name"] = "Wita Pargur-Freeyth",
                        ["activeScale"] = "Holy Priest",
                        ["secondaryScale"] = "Shadow",
                    },
                },
                ["weights"] = {},
            }
        """.trimIndent()

        val parsedGuid = PoiseLuaParser.parse(guidAndRealmInNameLua)
        assertEquals(2, parsedGuid.characters.size)
        val matchedShaman = parsedGuid.characterFor(shaman, totalKnownCharacters = 2)
        val matchedPriest = parsedGuid.characterFor(priest, totalKnownCharacters = 2)
        val unmatchedShort = parsedGuid.characterFor(shortPriest, totalKnownCharacters = 2)

        assertNotNull(matchedShaman)
        assertEquals("Enhancement Shaman", matchedShaman!!.scale)
        assertEquals("Restoration", matchedShaman.second)

        assertNotNull(matchedPriest)
        assertEquals("Holy Priest", matchedPriest!!.scale)
        assertEquals("Shadow", matchedPriest.second)
        assertNull("Wita must not inherit Wita Pargur's scale", unmatchedShort)

        val aceDbLua = """
            PoiseDB = {
                ["profileKeys"] = {
                    ["Wita Pargur - CAMWOW EU5"] = "Default",
                },
                ["profiles"] = {
                    ["Default"] = {
                        ["scale"] = "Discipline",
                        ["second"] = "Holy",
                        ["weights"] = {
                            ["Discipline"] = { ["Healing"] = 2.1, ["Intellect"] = 1.5 },
                        },
                    },
                },
            }
        """.trimIndent()

        val parsedAce = PoiseLuaParser.parse(aceDbLua)
        val acePriest = parsedAce.characterFor(priest, totalKnownCharacters = 1)
        assertNotNull(acePriest)
        assertEquals("Discipline", acePriest!!.scale)
        assertEquals("Holy", acePriest.second)
        assertEquals(2.1, parsedAce.primaryWeightsFor(acePriest)?.get("Healing") ?: 0.0, 0.001)
    }

    @Test
    fun poise_handlesNestedRealmChars_classNestedWeights_shorthandScales_andDiagnostics() {
        val shaman = hero("s1", "Drug Freeyth", WowClass.SHAMAN).copy(level = 56)
        val priest = hero("p1", "Wita Pargur", WowClass.PRIEST, WowFaction.ALLIANCE)

        // 1. Nested chars[realm][charName] with alternate scale keys & class-nested weights
        val nestedLua = """
            PoiseDB = {
                ["chars"] = {
                    ["CAMWOW EU5 Realm 7 PvE"] = {
                        ["Drug Freeyth"] = {
                            ["selectedScale"] = "ShamanEnh",
                            ["offScale"] = "ShamanResto",
                        },
                    },
                },
                ["weights"] = {
                    ["SHAMAN"] = {
                        ["version"] = 2,
                        ["Enhancement"] = { ["Strength"] = 2.0, ["Agility"] = 1.6 },
                        ["Restoration"] = { ["Healing"] = 2.2, ["MP5"] = 2.5 },
                    },
                },
            }
        """.trimIndent()
        val parsedNested = PoiseLuaParser.parse(nestedLua)
        val matchedShaman = parsedNested.characterFor(shaman, totalKnownCharacters = 2)
        assertNotNull(matchedShaman)
        assertEquals("ShamanEnh", matchedShaman!!.scale)
        assertEquals("ShamanResto", matchedShaman.second)
        assertEquals("CAMWOW EU5 Realm 7 PvE", matchedShaman.realm)

        val snap = PoiseProfileSnapshot(
            characterId = shaman.id,
            scale = matchedShaman.scale,
            second = matchedShaman.second,
            weightsByScale = parsedNested.resolvedWeightsFor(matchedShaman)
        )
        assertEquals("Enhancement", snap.resolvedPrimaryScaleAndWeights("Enhancement")?.first)
        assertEquals(2.0, snap.primaryWeights()?.get("Strength") ?: 0.0, 0.001)
        assertEquals(2.2, snap.secondaryWeights()?.get("Healing") ?: 0.0, 0.001)

        // Strict isolation: Fury never matches Holy or Restoration
        val crossSnap = PoiseProfileSnapshot(
            characterId = "w1",
            scale = "Fury",
            weightsByScale = mapOf("Holy" to mapOf("Healing" to 2.0), "Restoration" to mapOf("MP5" to 2.5))
        )
        assertNull(crossSnap.resolvedPrimaryScaleAndWeights("Fury"))

        // 2. PoiseV1 export without chars extracts scale name instead of dropping export
        val exportOnly = PoiseLuaParser.parse(
            """
            PoiseDB = {
                ["weights"] = {},
                ["export"] = "PoiseV1:Enhancement:STR=1.8:INT=1.1",
            }
            """.trimIndent()
        )
        assertTrue(exportOnly.weightsFromExportFallback)
        assertEquals(1.8, exportOnly.resolvedWeightsByScale()["Enhancement"]?.get("STR") ?: 0.0, 0.001)
        assertEquals(WowClass.SHAMAN, PoiseLuaParser.inferClassHintFromScale("ShamanEnh"))
        assertEquals(WowClass.SHAMAN, PoiseLuaParser.inferClassHintFromScale("Enh_Leveling"))

        // 3. GUID-keyed entry infers Shaman from second scale when primary is generic "Default"
        val guidSecondHint = PoiseLuaParser.parse(
            """
            PoiseDB = {
                ["chars"] = {
                    ["Player-1234-00ABCDEF"] = {
                        ["scale"] = "Default",
                        ["second"] = "Enhancement",
                    },
                },
                ["weights"] = {},
            }
            """.trimIndent()
        )
        assertNotNull(guidSecondHint.characterFor(shaman, totalKnownCharacters = 2))
        assertNull(guidSecondHint.characterFor(priest, totalKnownCharacters = 2))

        // 4. Per-character AceDB profile weights stay isolated per character
        val multiAce = PoiseLuaParser.parse(
            """
            PoiseDB = {
                ["profileKeys"] = {
                    ["Wita Pargur - Freeyth"] = "PriestProfile",
                    ["Drug Freeyth - Freeyth"] = "ShamanProfile",
                },
                ["profiles"] = {
                    ["PriestProfile"] = {
                        ["scale"] = "Holy",
                        ["weights"] = { ["Holy"] = { ["Healing"] = 2.0 } },
                    },
                    ["ShamanProfile"] = {
                        ["scale"] = "Elemental",
                        ["weights"] = { ["Elemental"] = { ["SpellPower"] = 1.9 } },
                    },
                },
            }
            """.trimIndent()
        )
        val aceShaman = multiAce.characterFor(shaman, totalKnownCharacters = 2)!!
        val acePriest = multiAce.characterFor(priest, totalKnownCharacters = 2)!!
        assertEquals(1.9, multiAce.resolvedWeightsFor(aceShaman)["Elemental"]?.get("SpellPower") ?: 0.0, 0.001)
        assertEquals(2.0, multiAce.resolvedWeightsFor(acePriest)["Holy"]?.get("Healing") ?: 0.0, 0.001)

        // 5. Diagnostic summary clearly describes why no scale matched
        val unmatched = PoiseLuaParser.parse(
            """
            PoiseDB = {
                ["chars"] = {
                    ["Wita Pargur - Freeyth"] = {
                        ["class"] = "PRIEST",
                        ["scale"] = "Holy",
                    },
                },
                ["weights"] = {},
            }
            """.trimIndent()
        )
        val diag = unmatched.diagnosticSummaryFor(shaman, totalKnownCharacters = 2)
        assertTrue(diag.contains("Wita Pargur"))
        assertTrue(diag.contains("0 weight scales"))

        val emptyMatchedDiag = guidSecondHint.diagnosticSummaryFor(shaman, totalKnownCharacters = 2)
        assertTrue(emptyMatchedDiag.contains("PoiseDB.weights is empty"))
    }

    @Test
    fun poise_matchesFirstNameTokenWithMatchingClass_andRejectsWrongClassOrUnrelatedName() {
        val poiseLua = """
            PoiseDB = {
                ["chars"] = {
                    ["Samsara"] = {
                        ["name"] = "Samsara",
                        ["class"] = "HUNTER",
                        ["scale"] = "auto",
                    },
                    ["Drug"] = {
                        ["name"] = "Drug",
                        ["class"] = "SHAMAN",
                        ["scale"] = "auto",
                    },
                    ["Wita"] = {
                        ["name"] = "Wita",
                        ["class"] = "PRIEST",
                        ["scale"] = "Holy",
                    },
                },
                ["weights"] = {
                    ["auto"] = {
                        ["Strength"] = 1.9,
                        ["Agility"] = 1.4,
                        ["Intellect"] = 1.2,
                    },
                },
            }
        """.trimIndent()

        val parsed = PoiseLuaParser.parse(poiseLua)

        // First-token + matching class: "Drug" (SHAMAN) matches Armory full name "Drug Freeyth" (SHAMAN)
        val drugShaman = hero("s1", "Drug Freeyth", WowClass.SHAMAN)
        val matchedShaman = parsed.characterFor(drugShaman, totalKnownCharacters = 3)
        assertNotNull("Drug (SHAMAN) must match Drug Freeyth (SHAMAN)", matchedShaman)
        assertEquals("Drug", matchedShaman!!.name)
        assertEquals(WowClass.SHAMAN, matchedShaman.wowClass)
        assertEquals("auto", matchedShaman.scale)

        val snap = PoiseProfileSnapshot(
            characterId = drugShaman.id,
            scale = matchedShaman.scale,
            second = matchedShaman.second,
            weightsByScale = parsed.resolvedWeightsFor(matchedShaman)
        )
        assertEquals("auto", snap.resolvedPrimaryScaleAndWeights("Enhancement")?.first)
        assertEquals(1.9, snap.primaryWeights()?.get("Strength") ?: 0.0, 0.001)

        // Also matches another character with matching first token + class
        val witaPriest = hero("p1", "Wita Pargur", WowClass.PRIEST, WowFaction.ALLIANCE)
        val matchedPriest = parsed.characterFor(witaPriest, totalKnownCharacters = 3)
        assertNotNull("Wita (PRIEST) must match Wita Pargur (PRIEST)", matchedPriest)
        assertEquals("Holy", matchedPriest!!.scale)

        // Different class must NOT match even with identical first token
        val drugWarrior = hero("w1", "Drug Freeyth", WowClass.WARRIOR)
        assertNull("Drug (SHAMAN) must not match Drug Freeyth (WARRIOR)", parsed.characterFor(drugWarrior, totalKnownCharacters = 3))

        // Unrelated name must NOT match even with same class
        val otherShaman = hero("s2", "Otherguy Freeyth", WowClass.SHAMAN)
        assertNull("Drug (SHAMAN) must not match Otherguy Freeyth (SHAMAN)", parsed.characterFor(otherShaman, totalKnownCharacters = 3))

        // Exact full-name match always wins over first-token fallback
        val exactAndShortLua = """
            PoiseDB = {
                ["chars"] = {
                    ["Drug"] = {
                        ["name"] = "Drug",
                        ["class"] = "SHAMAN",
                        ["scale"] = "auto",
                    },
                    ["Drug Freeyth"] = {
                        ["name"] = "Drug Freeyth",
                        ["class"] = "SHAMAN",
                        ["scale"] = "Enhancement",
                    },
                },
                ["weights"] = {},
            }
        """.trimIndent()
        val exactParsed = PoiseLuaParser.parse(exactAndShortLua)
        assertEquals("Enhancement", exactParsed.characterFor(drugShaman)?.scale)

        // Ambiguous duplicate short-name + same-class entries on different realms must not guess
        val ambiguousLua = """
            PoiseDB = {
                ["chars"] = {
                    ["Drug-RealmOne"] = {
                        ["name"] = "Drug",
                        ["class"] = "SHAMAN",
                        ["scale"] = "Enhancement",
                    },
                    ["Drug-RealmTwo"] = {
                        ["name"] = "Drug",
                        ["class"] = "SHAMAN",
                        ["scale"] = "Elemental",
                    },
                },
                ["weights"] = {},
            }
        """.trimIndent()
        val ambiguousParsed = PoiseLuaParser.parse(ambiguousLua)
        assertNull("Ambiguous Drug (SHAMAN) entries must not match without realm disambiguation", ambiguousParsed.characterFor(drugShaman))
        assertEquals("Elemental", ambiguousParsed.characterNamed("Drug Freeyth", WowClass.SHAMAN, realm = "RealmTwo")?.scale)
    }
}

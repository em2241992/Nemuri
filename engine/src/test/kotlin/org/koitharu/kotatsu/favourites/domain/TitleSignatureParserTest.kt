package org.koitharu.kotatsu.favourites.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil

class TitleSignatureParserTest {

	@Test
	fun precomputedTagFlagsAndWordTokenSetMatchFullParse() {
		val tags = listOf("Action", "Official Colored", "Spin-Off")
		val full = TitleSignatureParser.parse("Solo Leveling", tags)
		val tagFlags = TitleSignatureParser.extractEditionFlagsFromTags(tags)
		val fast = TitleSignatureParser.parse("Solo Leveling", tagFlags)

		assertEquals(full.cleanCoreTitle, fast.cleanCoreTitle)
		assertEquals(full.editionFlags, fast.editionFlags)
		assertEquals(full.wordTokens.toSet(), fast.wordTokenSet)
		assertTrue(EditionFlag.COLORED in fast.editionFlags)
		assertTrue(EditionFlag.SPINOFF in fast.editionFlags)
	}

	@Test
	fun wordJaccardAtLeastRejectsLengthMismatchFastAndMatchesIdenticalCore() {
		val a = TitleSignatureParser.parse("The Beginning After The End")
		val b = TitleSignatureParser.parse("The Beginning After End")
		val c = TitleSignatureParser.parse("Solo Leveling Arise From Shadow")

		assertEquals(0f, TitleSignatureParser.wordJaccardAtLeast(a, c, 0.82f))
		assertTrue(TitleSignatureParser.wordJaccard(a, b) >= 0.75f)
		assertEquals(1f, TitleSignatureParser.wordJaccardAtLeast(a, a, 0.82f))
	}

	@Test
	fun prefixFilteringPreservesHighJaccardCandidatePairs() {
		val threshold = 0.82f
		val sigA = TitleSignatureParser.parse("Great Mage Returns After Four Thousand Years Chronicle")
		val sigB = TitleSignatureParser.parse("Great Mage Returns After Four Thousand Years")
		val jaccard = TitleSignatureParser.wordJaccard(sigA, sigB)
		assertTrue("Expected jaccard >= $threshold, got $jaccard", jaccard >= threshold)

		val tokensA = sigA.wordTokenSet.filter { it.length >= 2 }
		val tokensB = sigB.wordTokenSet.filter { it.length >= 2 }
		val prefixLenA = (sigA.wordTokenSet.size - ceil(threshold * sigA.wordTokenSet.size).toInt() + 1).coerceAtLeast(1)
		val prefixLenB = (sigB.wordTokenSet.size - ceil(threshold * sigB.wordTokenSet.size).toInt() + 1).coerceAtLeast(1)
		val prefixA = tokensA.sorted().take(prefixLenA).toSet()
		val prefixB = tokensB.sorted().take(prefixLenB).toSet()

		assertTrue(prefixA.any { it in prefixB })
	}

	@Test
	fun precomputedAuthorConflictMatchesStringOverload() {
		val tokensA = TitleSignatureParser.tokenizeAuthor("Chugong / Dubu (Redice Studio)")
		val tokensB = TitleSignatureParser.tokenizeAuthor("Chugong")
		val tokensC = TitleSignatureParser.tokenizeAuthor("Eiichiro Oda")

		assertFalse(TitleSignatureParser.hasAuthorConflict(tokensA, tokensB))
		assertTrue(TitleSignatureParser.hasAuthorConflict(tokensA, tokensC))
	}

	@Test
	fun midTitleParentheticalLikeMotoIsPreservedAndFlaggedAsSpinoff() {
		val moto = TitleSignatureParser.parse("Karakai Jouzu no (Moto) Takagi-san")
		val base = TitleSignatureParser.parse("Karakai Jouzu no Takagi-san")

		assertFalse(moto.cleanCoreTitle == base.cleanCoreTitle)
		assertTrue(EditionFlag.SPINOFF in moto.editionFlags)
		assertTrue(TitleSignatureParser.isHardVeto(false, false, moto, base))
	}

	@Test
	fun magazineAndPreSerializedBracketsRouteToOriginVariantEdition() {
		val mag = TitleSignatureParser.parse("Ienai Himitsu No Aishikata (Magazine)")
		val magBase = TitleSignatureParser.parse("Ienai Himitsu No Aishikata")
		assertEquals(magBase.cleanCoreTitle, mag.cleanCoreTitle)
		assertTrue(EditionFlag.ORIGIN_VARIANT in mag.editionFlags)
		assertTrue(TitleSignatureParser.hasEditionDifference(mag, magBase))

		val pre = TitleSignatureParser.parse("Shokuba no Onnanoko ni Toushi Suru Hanashi (Pre-Serialized)")
		val preBase = TitleSignatureParser.parse("Shokuba no Onnanoko ni Toushi Suru Hanashi")
		assertEquals(preBase.cleanCoreTitle, pre.cleanCoreTitle)
		assertTrue(EditionFlag.ORIGIN_VARIANT in pre.editionFlags)
		assertTrue(TitleSignatureParser.hasEditionDifference(pre, preBase))
	}

	@Test
	fun strictSubtitleExtensionDetectsSequelSubtitleWithoutBreakingTranslations() {
		val orig = TitleSignatureParser.parse("Masamune-kun no Revenge")
		val seq = TitleSignatureParser.parse("Masamune-kun no Revenge -engagement-")
		val enTrans = TitleSignatureParser.parse("The Person Sitting Next to Me Looking at Me with Perverted Eyes")
		val jpTrans = TitleSignatureParser.parse("Tonari no Seki no Yatsu ga Souiu Me de Mitekuru")

		assertTrue(TitleSignatureParser.hasStrictSubtitleExtension(orig, seq))
		assertFalse(TitleSignatureParser.hasStrictSubtitleExtension(enTrans, jpTrans))
	}
}

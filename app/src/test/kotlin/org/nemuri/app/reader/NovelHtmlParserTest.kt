package org.nemuri.app.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NovelHtmlParserTest {

	@Test
	fun resolveAssetUrlHandlesHttpAndRelativeZipPaths() {
		assertEquals(
			"https://cdn.example.com/art.png",
			NovelHtmlParser.resolveAssetUrl("https://cdn.example.com/art.png", "/books/b.epub", "OEBPS/Text"),
		)
		assertEquals(
			"file+zip:///books/b.epub#OEBPS/Images/cover.jpg",
			NovelHtmlParser.resolveAssetUrl("../Images/cover.jpg", "/books/b.epub", "OEBPS/Text"),
		)
		assertEquals(
			"file+zip:///books/b.epub#assets/fig1.png",
			NovelHtmlParser.resolveAssetUrl("/assets/fig1.png", "/books/b.epub", "OEBPS/Text"),
		)
		assertNull(NovelHtmlParser.resolveAssetUrl("images/ch1.png", null, "OEBPS"))
	}

	@Test
	fun parseHtmlToBlocksHandlesBlankInput() {
		val blocks = NovelHtmlParser.parseHtmlToBlocks("   ", "https://example.com/ch1")
		assertEquals(1, blocks.size)
		val p = blocks.first() as NovelBlock.Paragraph
		assertEquals("Chapter content is empty.", p.text)
	}
}

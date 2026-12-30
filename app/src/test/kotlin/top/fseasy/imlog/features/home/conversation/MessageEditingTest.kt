package top.fseasy.imlog.features.home.conversation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import top.fseasy.imlog.domain.model.message.EditField
import top.fseasy.imlog.domain.model.message.TextSize
import top.fseasy.imlog.domain.model.message.displayNameParts
import top.fseasy.imlog.domain.model.message.textSize
import top.fseasy.imlog.features.home.conversation.timeline.item.needsReaderBlocks
import top.fseasy.imlog.features.home.conversation.timeline.item.readerBlocks

class MessageEditingTest {
  @Test fun captionLimitsCountCodePointsAndLogicalLines() {
    assertEquals(TextSize(6, 3), "🎧\r\nb\rc".textSize())
    assertTrue(EditField.Caption.valid("🎧".repeat(240)))
    assertFalse(EditField.Caption.valid("🎧".repeat(241)))
    assertTrue(EditField.Caption.valid("a\r\nb\nc"))
    assertFalse(EditField.Caption.valid("a\r\nb\nc\r"))
    assertTrue(EditField.Caption.valid("\r\n".repeat(300)))
    assertFalse(EditField.Body.valid(" \t\n"))
    assertTrue(EditField.Body.valid("x".repeat(100_000)))
  }

  @Test fun extensionIsSeparateFromTheEditableStem() {
    assertEquals("a.b" to ".wav", "a.b.wav".displayNameParts())
    for (name in listOf("no-extension", ".env", "")) {
      assertEquals(name to "", name.displayNameParts())
    }
    for (name in listOf(" ", ".", "..", "a/b", "a\\b", "a\u0000b", "a\nb")) {
      assertFalse(EditField.Filename.valid(name))
    }
  }

  @Test fun longReaderPreservesBoundariesAndOriginalText() {
    assertFalse("🎧".repeat(31_999).needsReaderBlocks())
    assertTrue("🎧".repeat(32_000).needsReaderBlocks())
    assertTrue("x\r\n".repeat(999).needsReaderBlocks())
    val text = "x".repeat(4095) + "🎧" + "y".repeat(4095) + "\r\n" +
        "ab\r\n".repeat(1000) + "z".repeat(80_000) + "  "
    val blocks = text.readerBlocks()
    assertEquals(text, blocks.joinToString(""))
    assertTrue(blocks.all { it.length <= 4097 && !it.last().isHighSurrogate() && !it.endsWith('\r') })
  }
}

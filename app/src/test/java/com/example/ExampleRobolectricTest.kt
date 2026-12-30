package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.CharacterDraft
import com.example.data.STICKY_UNTIL_REPLACED
import com.example.data.StudioDiffProposal
import com.example.data.StudioSessionCodec
import com.example.data.StudioTurn
import com.example.data.WorldbookDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun `studioSessionCodec round-trips draft and turns`() {
    val draft = CharacterDraft(
      id = "bot_1",
      name = "Mira",
      gender = "FEMALE",
      intro = "Rain falls over the alley.",
      description = "Tall with silver hair.\n\nCalm and observant.",
      limitations = "Never speak or act for {{user}}.",
      tags = listOf("Mystery", "Stoic"),
      worldbook = listOf(
        WorldbookDraft(
          id = "wb_1",
          title = "Clocktower",
          content = "An old tower at the edge of town.",
          keywords = listOf("tower", "clock"),
          stickyTurns = STICKY_UNTIL_REPLACED,
        )
      ),
    )
    val turns = listOf(
      StudioTurn(id = "t1", isUser = true, text = "How is her tone?"),
      StudioTurn(
        id = "t2",
        isUser = false,
        text = "She feels grounded and intriguing.",
        proposal = StudioDiffProposal(
          summary = "Update intro",
          intro = "Thunder rolls above the alley.",
          limitations = "Never break character or rush intimacy.",
          worldbookEntries = draft.worldbook,
          worldbookReplacesTitles = listOf("Clocktower"),
          applied = true,
          beforeSnapshot = draft,
        ),
        thinkingSteps = listOf("Reviewed draft", "Answered directly"),
        analysisNotes = listOf("Strong visual contrast", "Good trigger keyword coverage"),
        modeLabel = "Deep",
      ),
    )
    val decodedDraft = StudioSessionCodec.decodeDraft(StudioSessionCodec.encodeDraft(draft))
    val decodedTurns = StudioSessionCodec.decodeTurns(StudioSessionCodec.encodeTurns(turns))
    assertEquals("Mira", decodedDraft.name)
    assertEquals("Never speak or act for {{user}}.", decodedDraft.limitations)
    assertEquals(1, decodedDraft.worldbook.size)
    assertEquals(STICKY_UNTIL_REPLACED, decodedDraft.worldbook.first().stickyTurns)
    assertEquals(2, decodedTurns.size)
    assertEquals("She feels grounded and intriguing.", decodedTurns[1].text)
    assertEquals(true, decodedTurns[1].proposal?.applied)
    assertEquals("Thunder rolls above the alley.", decodedTurns[1].proposal?.intro)
    assertEquals("Never break character or rush intimacy.", decodedTurns[1].proposal?.limitations)
    assertEquals(listOf("Clocktower"), decodedTurns[1].proposal?.worldbookReplacesTitles)
    assertEquals(2, decodedTurns[1].thinkingSteps.size)
    assertEquals(listOf("Strong visual contrast", "Good trigger keyword coverage"), decodedTurns[1].analysisNotes)
    assertEquals("Deep", decodedTurns[1].modeLabel)
  }
}

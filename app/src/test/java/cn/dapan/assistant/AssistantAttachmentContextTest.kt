package cn.dapan.assistant

import org.junit.Assert.*
import org.junit.Test

class AssistantAttachmentContextTest {
 private val old=AssistantFile("old","旧资料.txt","text/plain",10,"/fixture/old","文本")
 private val fresh=old.copy(id="fresh",name="新资料.txt")
 @Test fun historicalAvailabilityDoesNotClaimCurrentUploadOrRead(){
  val items=AssistantAttachmentContext.describe(listOf(old,fresh,old),listOf(fresh),listOf(fresh))
  assertEquals(2,items.length())
  assertEquals("history",items.getJSONObject(0).getString("origin"))
  assertFalse(items.getJSONObject(0).getBoolean("selectedForRead"))
  assertEquals("current",items.getJSONObject(1).getString("origin"))
  assertTrue(items.getJSONObject(1).getBoolean("selectedForRead"))
 }
 @Test fun explicitFollowupCanReadHistoryWithoutPretendingItWasJustUploaded(){
  val item=AssistantAttachmentContext.describe(listOf(old),emptyList(),listOf(old)).getJSONObject(0)
  assertEquals("history",item.getString("origin"));assertTrue(item.getBoolean("selectedForRead"))
 }
}

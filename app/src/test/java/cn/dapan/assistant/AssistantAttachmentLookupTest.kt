package cn.dapan.assistant

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AssistantAttachmentLookupTest {
 private fun attached(file:File,name:String="说明.txt",mime:String="text/plain")=
  AssistantFile("cache-id",name,mime,file.length(),file.absolutePath,"本地附件")
 private fun withText(text:String,block:(File)->Unit){
  val file=File.createTempFile("dapan-attachment-",".txt")
  try{file.writeText(text);block(file)}finally{file.delete()}
 }

 @Test fun metadataListingDoesNotReadBodiesOrExposePaths()=withText("正文") {file->
  val result=JSONObject(AssistantAttachmentLookup.read(listOf(attached(file)),query="说明",extract={error("Listing must not extract")}))
  assertEquals("metadata_only",result.getString("status"))
  assertEquals("cache-id",result.getJSONArray("items").getJSONObject(0).getString("id"))
  assertFalse(result.toString().contains(file.absolutePath))
  assertFalse(result.has("text"));assertFalse(result.getJSONArray("items").getJSONObject(0).has("evidence"))
 }

 @Test fun queryWithoutNameMatchStillOffersAvailableCandidates()=withText("文件内容") {file->
  val result=JSONObject(AssistantAttachmentLookup.read(listOf(attached(file)),query="如何命名",extract={error("Metadata only")}))
  assertFalse(result.getBoolean("metadataMatched"));assertEquals(1,result.getJSONArray("items").length())
 }

 @Test fun metadataListingHasStablePagination()=withText("文本") {file->
  val files=listOf(attached(file),attached(file).copy(id="cache-second",name="另一份.txt"))
  val first=JSONObject(AssistantAttachmentLookup.read(files,limit=1))
  assertTrue(first.getBoolean("hasMore"));assertEquals(1,first.getInt("nextOffset"))
  val second=JSONObject(AssistantAttachmentLookup.read(files,offset=first.getInt("nextOffset"),limit=1))
  assertEquals("cache-second",second.getJSONArray("items").getJSONObject(0).getString("id"))
  assertFalse(second.getBoolean("hasMore"))
 }

 @Test fun unknownIdCannotReadAnExistingFileByPath()=withText("不应读取") {file->
  var extracted=false
  val result=JSONObject(AssistantAttachmentLookup.read(listOf(attached(file)),id=file.absolutePath,extract={extracted=true;"bad" to "bad"}))
  assertEquals("not_found",result.getString("status"));assertFalse(extracted)
 }

 @Test fun existingTemporaryTextCanBeReadWithoutSaving()=withText("实验报告命名：学号_姓名_实验名称.pdf\n请按时提交") {file->
  val result=JSONObject(AssistantAttachmentLookup.read(listOf(attached(file)),id="cache-id",query="命名"))
  assertEquals("附件",result.getString("module"));assertEquals("readable",result.getString("status"))
  assertFalse(result.getBoolean("persisted"));assertFalse(result.getBoolean("remoteProcessing"))
  assertTrue(result.toString().contains("学号_姓名_实验名称.pdf"))
  assertEquals("cache-id",result.getJSONObject("file").getString("id"))
 }

 @Test fun expiredCacheReportsExpiryWithoutInvokingExtraction()=withText("旧文本") {file->
  val attachment=attached(file);assertTrue(file.delete())
  val result=JSONObject(AssistantAttachmentLookup.read(listOf(attachment),id="cache-id",extract={error("Expired files must not be read")}))
  assertEquals("expired",result.getString("status"));assertFalse(result.getJSONObject("file").getBoolean("available"))
 }

 @Test fun imagesNeverTriggerTheExtractorOrCloudProcessing()=withText("fake image") {file->
  val result=JSONObject(AssistantAttachmentLookup.read(listOf(attached(file,"图片.png","image/png")),id="cache-id",extract={error("No implicit OCR")}))
  assertEquals("unreadable",result.getString("status"));assertTrue(result.getBoolean("requiresVisualProcessing"))
  assertFalse(result.getBoolean("remoteProcessing"));assertFalse(result.has("text"))
 }

 @Test fun partialExtractionAndPaginationAreExplicit()=withText("placeholder") {file->
  val source="原文".repeat(900)
  val extract:(AssistantFile)->Pair<String,String> = {source to "部分正文索引（长度限制）"}
  val first=JSONObject(AssistantAttachmentLookup.read(listOf(attached(file)),id="cache-id",limit=500,extract=extract))
  assertEquals("partial",first.getString("status"));assertTrue(first.getBoolean("partialIndex"));assertTrue(first.getBoolean("hasMore"))
  val second=JSONObject(AssistantAttachmentLookup.read(listOf(attached(file)),id="cache-id",offset=first.getInt("nextOffset"),limit=500,extract=extract))
  assertEquals(first.getInt("endOffset"),second.getInt("startOffset"))
  assertEquals(first.getJSONObject("file").getString("indexVersion"),second.getJSONObject("file").getString("indexVersion"))
 }

 @Test fun extractionFailureIsNotPresentedAsReadContent()=withText("bad") {file->
  val result=JSONObject(AssistantAttachmentLookup.read(listOf(attached(file)),id="cache-id",extract={throw IllegalArgumentException("sensitive/path")}))
  assertEquals("unreadable",result.getString("status"));assertFalse(result.has("text"))
  assertFalse(result.toString().contains("sensitive/path"))
 }
}

package cn.dapan.assistant

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

/** Independent protocol-level regressions. No network, Android state or language matching. */
class AssistantRsiAdversarialTest {
 private fun chat()=JSONObject().put("action","chat").put("reply","尚未执行，保留原请求。")
 private fun task(effect:String)=JSONObject().put("goal","原始用户目标").put("effect",effect).put("status","active")
 private fun focus(effect:String?)=JSONObject().put("action","focus").put("minutes",25).also{
  if(effect!=null)it.put("task",task(effect))
 }
 private fun event(title:String)=JSONObject().put("action","event").put("entry",entryToJson(
  CalendarEntry(title=title,start=LocalDateTime.parse("2026-11-28T09:00"),end=LocalDateTime.parse("2026-11-28T10:00"))))

 @Test fun repairCannotUpgradeReadIntentToWrite()=runBlocking {
  var calls=0;var validations=0;val persisted=mutableListOf<String>()
  try {
   AssistantEngine.resolve(request={calls++;focus(if(calls==1)"read" else "write")},
    lookup={error("unused")},validate={validations++},onTask={persisted+=it})
   fail("A repair cannot authorize writes for the same read-only request")
  }catch(expected:AssistantValidationFailure){
   assertEquals(2,calls);assertEquals(0,validations)
   assertEquals("read",JSONObject(persisted.last()).getString("effect"))
  }
 }

 @Test fun lookupAndMissingTaskCannotEraseReadIntent()=runBlocking {
  var calls=0;var lookups=0;var validations=0
  try {
   AssistantEngine.resolve(request={
    calls++
    if(calls==1)JSONObject().put("task",task("read")).put("action","lookup").put("module","日历").put("query","体检")
    else focus(if(calls==2)"write" else null)
   },lookup={lookups++;"{\"items\":[]}"},validate={validations++})
   fail("The read-only goal must survive both lookup and a task-less repair")
  }catch(expected:AssistantValidationFailure){
   assertEquals(3,calls);assertEquals(1,lookups);assertEquals(0,validations)
  }
 }

 @Test fun readIntentDoesNotLeakIntoTheNextUserRequest()=runBlocking {
  AssistantEngine.resolve(request={chat().put("task",task("read"))},lookup={error("unused")},validate={})
  val next=AssistantEngine.resolve(request={focus("write")},lookup={error("unused")},validate={})
  assertTrue(next is AssistantAction.Focus)
 }

 @Test fun lifecycleStatusCannotUpgradeReadEffectDuringRepair()=runBlocking {
  var calls=0;var validations=0;val persisted=mutableListOf<String>()
  try {
   AssistantEngine.resolve(request={
    calls++
    focus("write").put("task",task(if(calls==1)"read" else "write").put("status",if(calls==1)"closed" else "active"))
   },lookup={error("unused")},validate={validations++},onTask={persisted+=it})
   fail("Changing lifecycle metadata cannot upgrade a read-only task into a write")
  }catch(expected:AssistantValidationFailure){
   assertEquals(2,calls);assertEquals(0,validations)
   assertEquals("read",JSONObject(persisted.last()).getString("effect"))
  }
  // The next request may write; closed can describe completion of an older draft and is not permission.
  assertTrue(AssistantEngine.resolve(request={focus("write").put("task",task("write").put("status","closed"))},lookup={error("unused")},validate={}) is AssistantAction.Focus)
 }

 @Test fun malformedTaskFieldsCannotSilentlyDisableChecks(){
  listOf(
   JSONObject().put("missing","开始时间"),
   JSONObject().put("facts",JSONArray().put("没有对象结构")),
   JSONObject().put("corrections",JSONObject().put("time","15:00")),
   JSONObject().put("effect",true),
   JSONObject().put("status",7)
  ).forEach{bad->assertThrows(IllegalArgumentException::class.java){AssistantTaskMemory.sanitize(bad)}}
 }

 @Test fun invalidTaskIsNotPersistedBeforeRepair()=runBlocking {
  var calls=0;val persisted=mutableListOf<String>()
  val result=AssistantEngine.resolve(request={
   calls++
   if(calls==1)focus("write").put("task",task("write").put("missing","待确认时长"))
   else chat().put("task",task("read").put("missing",JSONArray().put("时长")))
  },lookup={error("unused")},validate={},onTask={persisted+=it})
  assertTrue(result is AssistantAction.Reply)
  assertEquals(2,calls);assertEquals(1,persisted.size)
  assertEquals("时长",JSONObject(persisted.single()).getJSONArray("missing").getString(0))
 }

 @Test fun presentButMalformedTaskCannotBeDiscardedAsLegacy()=runBlocking {
  listOf<Any>("not-an-object",JSONArray(),JSONObject.NULL).forEach{bad->
   var calls=0;var validations=0
   val result=AssistantEngine.resolve(request={
    calls++
    if(calls==1)focus(null).put("task",bad) else chat()
   },lookup={error("unused")},validate={validations++})
   assertTrue(result is AssistantAction.Reply)
   assertEquals(2,calls);assertEquals("Only the repaired chat reaches execution validation",1,validations)
  }
 }

 @Test fun omittedEffectAfterLookupRetainsReadInPersistedDraft()=runBlocking {
  var calls=0;val persisted=mutableListOf<String>()
  AssistantEngine.resolve(request={
   calls++
   if(calls==1)JSONObject().put("task",task("read")).put("action","lookup").put("module","日历").put("query","体检")
   else chat().put("task",JSONObject().put("goal","继续查询体检").put("status","active"))
  },lookup={"{\"items\":[]}"},validate={},onTask={persisted+=it})
  assertEquals(2,calls)
  assertEquals("read",JSONObject(persisted.last()).getString("effect"))
 }

 @Test fun formatRepairKeepsWorkingDraftAndTheOriginalBrokenProposal()=runBlocking {
  var calls=0
  val broken="{\"action\":\"chat\",\"reply\":\"未闭合"
  val result=AssistantEngine.resolve(request={observations->
   calls++
   when(calls){
    1->JSONObject().put("task",task("read").put("corrections",JSONArray().put("不要保存附件")))
      .put("action","lookup").put("module","资料库").put("query","物理")
    2->StructuredReplies.parse(broken)
    else->{
     val rows=JSONArray(observations).objects()
     assertTrue(rows.any{it.optString("kind")=="working_task"&&it.getJSONObject("task").getJSONArray("corrections").getString(0)=="不要保存附件"})
     assertEquals(broken,rows.single{it.optString("kind")=="format_error"}.getString("proposalText"))
     chat()
    }
   }
  },lookup={"{\"items\":[]}"},validate={})
  assertTrue(result is AssistantAction.Reply);assertEquals(3,calls)
 }

 @Test fun executionRepairCannotDropAnOriginallyRequestedNewEvent()=runBlocking {
  var calls=0;var validations=0
  try {
   AssistantEngine.resolve(request={
    calls++
    if(calls==1)JSONObject().put("action","batch").put("actions",JSONArray().put(event("体检")).put(event("讨论")))
    else event("体检")
   },lookup={error("unused")},validate={validations++;throw IllegalArgumentException("存储状态已经变化")})
   fail("Repair must not silently lose one new event")
  }catch(expected:AssistantValidationFailure){
   assertEquals(2,calls)
   assertEquals("A changed event count must fail before the execution validator",1,validations)
  }
 }

 @Test fun conflictingEnvelopesCannotChooseAnArbitraryWrite(){
  val invalid=listOf(
   """{"task":{"effect":"read"},"operation":{"action":"chat","reply":"查询"},"action":"focus","minutes":25}""",
   """{"task":{"effect":"read"},"operation":{"task":{"effect":"write"},"action":"focus","minutes":25}}""",
   """{"action":"focus","minutes":25}{"action":"focus","minutes":50}"""
  )
  invalid.forEach{assertThrows(ModelReplyFormatException::class.java){StructuredReplies.parse(it)}}
 }
}

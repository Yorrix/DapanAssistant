package cn.dapan.assistant

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class AssistantEngineTest {
 @Test fun closedOldDraftDoesNotCancelTheNewWriteRequest()=runBlocking {
  var calls=0
  val result=AssistantEngine.resolve(request={calls++;JSONObject("""{"task":{"goal":"放弃看牙，改记待办买牙膏","effect":"write","status":"closed","missing":[]},"action":"create_event","entry":{"title":"买牙膏","kind":"TODO"}}""")},lookup={error("unused")},validate={})
  assertEquals(1,calls)
  assertTrue(result is AssistantAction.Event)
  assertEquals("买牙膏",(result as AssistantAction.Event).value.title)
 }
 @Test fun optionalToolNarrationDoesNotChangeExecutionOrAddModelRound()=runBlocking {
  val raw=JSONObject("""{"action":"tool","module":"设置","op":"pet","args":{"enabled":false},"reply":"正在关闭小助手。"}""")
  var calls=0
  val result=AssistantEngine.resolve(request={calls++;raw},lookup={error("unused")},validate={}) as AssistantAction.Tool
  assertEquals(1,calls)
  assertEquals("pet",result.operation)
  assertEquals(false,result.args.getBoolean("enabled"))
  assertEquals(setOf("enabled"),result.args.keys().asSequence().toSet())
  assertEquals("正在关闭小助手。",raw.getString("reply"))
 }
 @Test fun toolNarrationCompatibilityDoesNotSwallowInvalidFields(){
  val base=JSONObject("""{"action":"tool","module":"设置","op":"pet","args":{"enabled":false},"reply":"说明"}""")
  assertTrue(AssistantActions.decode(AssistantWireFormat.normalize(JSONObject(base.toString()).put("reply","x".repeat(2000)))) is AssistantAction.Tool)
  listOf(JSONObject(),org.json.JSONArray(),JSONObject.NULL,"x".repeat(2001)).forEach{bad->
   val raw=JSONObject(base.toString()).put("reply",bad)
   assertThrows(IllegalArgumentException::class.java){AssistantWireFormat.normalize(raw)}
  }
  assertThrows(IllegalArgumentException::class.java){AssistantActions.decode(AssistantWireFormat.normalize(JSONObject(base.toString()).put("unknown",true)))}
  val extraArgs=JSONObject(base.toString()).also{it.getJSONObject("args").put("unknown",true)}
  val action=AssistantActions.decode(AssistantWireFormat.normalize(extraArgs)) as AssistantAction.Tool
  val context=JSONObject().put("globalOperations",JSONObject("""{"设置":[{"op":"pet","fields":["enabled","autoHide"],"writes":true}]}"""))
  assertThrows(IllegalArgumentException::class.java){AssistantToolContract.validate(action,context)}
 }
 @Test fun referenceShiftAcrossMidnightDoesNotAskModelToShortenDuration()=runBlocking {
  val course=CalendarEntry(id="late",title="晚课",start=LocalDateTime.parse("2026-11-26T22:30"),end=LocalDateTime.parse("2026-11-26T23:30"))
  val proposal=JSONObject("""{"action":"event","timeReference":{"eventId":"late","anchor":"END"},"entry":{"title":"整理笔记","start":"2026-11-26T09:00","end":"2026-11-26T10:00"}}""")
  var calls=0
  val result=AssistantEngine.resolve(request={calls++;proposal},lookup={error("unused")},
   prepare={AssistantWireFormat.normalize(it,listOf(course))},normalize={AssistantExecutionChecks.normalize(it,listOf(course))},validate={error("Must not execute")})
  assertTrue(result is AssistantAction.Reply);assertEquals(1,calls)
 }
 @Test fun referencedDurationDoesNotBecomeAnEarlyReminder(){
  val course=CalendarEntry(id="course",title="习概",start=LocalDateTime.parse("2026-10-27T08:00"),end=LocalDateTime.parse("2026-10-27T09:35"))
  val raw=JSONObject("""{"action":"create_event","timeReference":{"eventId":"course","anchor":"END","offsetMinutes":0},"durationMinutes":1,"entry":{"title":"想英语作业","kind":"TIMED","reminder":"ABSOLUTE"}}""")
  val action=AssistantActions.decode(AssistantWireFormat.normalize(raw,listOf(course))) as AssistantAction.Event
  val final=AssistantExecutionChecks.normalize(action,listOf(course)) as AssistantAction.Event
  assertEquals(course.end,final.value.start)
  assertEquals(course.end.plusMinutes(1),final.value.end)
  assertEquals(course.end,final.value.reminderTime())
  assertTrue(raw.has("durationMinutes"))
  raw.put("durationMinutes",1.5)
  assertThrows(IllegalArgumentException::class.java){AssistantWireFormat.normalize(raw,listOf(course))}
 }
 @Test fun incompatibleCalendarCapabilityDoesNotAskModelToInventWorkaround()=runBlocking {
  var calls=0
  val result=AssistantEngine.resolve(request={calls++;JSONObject("""{"action":"create_event","entry":{"title":"夜跑","start":"2026-10-23T23:00","end":"2026-10-24T01:00"}}""")},lookup={error("unused")},validate={error("Unsupported proposal must never reach execution")})
  assertTrue(result is AssistantAction.Reply)
  assertTrue((result as AssistantAction.Reply).text.contains("暂不支持"))
  assertEquals(1,calls)
 }
 @Test fun readTaskCannotAccidentallySaveAttachment()=runBlocking {
  var calls=0
  val result=AssistantEngine.resolve(request={observations->
   calls++
   if(calls==1)JSONObject("""{"task":{"effect":"read","status":"active"},"action":"tool","module":"资料库","op":"save_attachments","args":{"ids":["a"]}}""")
   else {assertTrue(observations.contains("任务声明仅查询"));reply("未保存，继续查询资料库。")}
  },lookup={error("unused")},validate={})
  assertTrue(result is AssistantAction.Reply);assertEquals(2,calls)
 }
 @Test fun readTaskCanFilterWithoutAnotherRound()=runBlocking {
  var calls=0
  val result=AssistantEngine.resolve(request={calls++;JSONObject("""{"task":{"effect":"read","status":"active"},"action":"tool","module":"资料库","op":"search","args":{"kind":"图片"}}""")},lookup={error("unused")},validate={})
  assertTrue(result is AssistantAction.Tool);assertEquals(1,calls)
 }
 private fun reply(text:String)=JSONObject().put("action","chat").put("reply",text)
 @Test fun structuredReferenceCanSupplyClockWithoutAnotherModelTurn(){
  val course=CalendarEntry(id="course",title="英语",start=LocalDateTime.parse("2026-10-27T10:05"),end=LocalDateTime.parse("2026-10-27T11:40"),travelMinutes=20)
  val raw=JSONObject("""{"action":"event","timeReference":{"eventId":"course","anchor":"DEPARTURE"},"entry":{"title":"想assignment","start":"","end":"","reminder":"DEPARTURE","travel":0}}""")
  val decoded=AssistantActions.decode(AssistantWireFormat.normalize(raw,listOf(course))) as AssistantAction.Event
  assertEquals(LocalDateTime.parse("2026-10-27T09:45"),decoded.value.start)
  assertEquals(decoded.value.start,decoded.value.reminderTime())
  assertEquals(decoded.value.start.plusHours(1),decoded.value.end)
  assertThrows(IllegalArgumentException::class.java){AssistantExecutionChecks.validate(AssistantActions.decode(AssistantWireFormat.normalize(raw)),JSONObject(),"完全控制")}
 }
 @Test fun explicitEnvelopeKeepsTaskAndRejectsCompetingOperations(){
  listOf("action","operation").forEach{key->
   val parsed=StructuredReplies.parse("""{"task":{"goal":"体检"},"$key":{"action":"chat","reply":"几点？"}}""")
   assertEquals("chat",parsed.getString("action"));assertEquals("体检",parsed.getJSONObject("task").getString("goal"))
  }
  assertThrows(ModelReplyFormatException::class.java){StructuredReplies.parse("""{"task":{},"operation":{"action":"focus","minutes":25},"action":"delete"}""")}
 }
 @Test fun formatRetryReceivesOriginalProposal()=runBlocking {
  var calls=0
  val invalid="""{"action":"chat","reply":"未闭合"""
  AssistantEngine.resolve(request={observations->
   if(calls++==0)StructuredReplies.parse(invalid)
   else{assertTrue(observations.contains("proposalText"));assertTrue(observations.contains("未闭合"));reply("请补充时间")}
  },lookup={error("No lookup")},validate={})
  assertEquals(2,calls)
 }
 @Test fun zeroLeadAndNestedReferenceAreLosslessWireCompatibility(){
  val raw=JSONObject("""{"action":"event","entry":{"title":"发邮件","start":"2026-10-27T11:40","end":"2026-10-27T12:40","reminder":"BEFORE","before":0,"timeReference":{"eventId":"course","anchor":"END"}}}""")
  val decoded=AssistantActions.decode(AssistantWireFormat.normalize(raw)) as AssistantAction.Event
  assertEquals(decoded.value.start,decoded.value.reminderTime())
  assertEquals("course",decoded.timeReference!!.eventId)
  assertEquals("BEFORE",raw.getJSONObject("entry").getString("reminder"))
  raw.getJSONObject("entry").put("before",-1)
  assertThrows(IllegalArgumentException::class.java){AssistantExecutionChecks.validate(AssistantActions.decode(AssistantWireFormat.normalize(raw)),JSONObject(),"完全控制")}
 }
 @Test fun completeReadOnlyAliasDoesNotTriggerPaidRetry(){
  assertEquals("chat",StructuredReplies.parse("""{"type":"chat","reply":"几点开始？"}""").getString("action"))
  assertThrows(ModelReplyFormatException::class.java){StructuredReplies.parse("""{"type":"event","entry":{}}""")}
 }
 @Test fun incompleteTaskCannotExecuteInventedParameters()=runBlocking {
  var calls=0
  val result=AssistantEngine.resolve(request={
   calls++
   if(calls==1)JSONObject().put("action","focus").put("minutes",25).put("task",JSONObject().put("status","awaiting_input").put("missing",org.json.JSONArray().put("时长")))
   else reply("专注多久？")
  },lookup={error("No lookup")},validate={})
  assertEquals("专注多久？",(result as AssistantAction.Reply).text);assertEquals(2,calls)
 }
 @Test fun taskCorrectionReplacesOldDraftAndNeverClaimsExecution() {
  val first=ChatLine("user","等会儿跟外教聊完就提醒我，赶紧登GPT要重置了。玉兰卡、大盘助手。",taskState="""{"goal":"聊天后提醒","facts":{"notes":"玉兰卡"},"status":"active"}""")
  val correction=ChatLine("user","不是不是，那些是错误识别。",taskState="""{"goal":"聊天后提醒","facts":{"notes":""},"corrections":["不要玉兰卡和大盘助手"],"status":"active"}""")
  val memory=AssistantTaskMemory.latest(listOf(first,correction,ChatLine("assistant","处理失败，未执行")))!!
  assertEquals("",memory.getJSONObject("draft").getJSONObject("facts").getString("notes"))
  assertTrue(memory.getJSONArray("subsequentResults").toString().contains("未执行"))
  assertNull(AssistantTaskMemory.latest(emptyList()))
 }
 @Test fun modelReplyIsNotOverruledByPromiseOrQuestionRegex()=runBlocking {
  var calls=0
  val result=AssistantEngine.resolve(request={calls++;reply("我会修改这个功能的设计，但这里先解释一下。")},lookup={error("No forced lookup")},validate={})
  assertTrue(result is AssistantAction.Reply);assertEquals(1,calls)
 }
 @Test fun realCompactInputNeedsNoLocalLanguageApproval()=runBlocking {
  val event=CalendarEntry(title="体检",start=LocalDateTime.parse("2026-11-28T09:00"),end=LocalDateTime.parse("2026-11-28T09:15"),travelMinutes=20,reminderMode=ReminderMode.DEPARTURE)
  var calls=0;var task=""
  val result=AssistantEngine.resolve(request={calls++;JSONObject().put("action","event").put("entry",entryToJson(event)).put("task",JSONObject().put("goal","周六体检").put("status","active"))},lookup={error("No lookup")},validate={AssistantExecutionChecks.validate(it,JSONObject(),"完全控制")},onTask={task=it})
  assertEquals(1,calls);assertEquals("周六体检",JSONObject(task).getString("goal"))
  assertEquals(LocalDateTime.parse("2026-11-28T08:40"),(result as AssistantAction.Event).value.reminderTime())
 }
 @Test fun onlyOneRepairAndNoWritesInsideLoop()=runBlocking {
  var calls=0
  try{AssistantEngine.resolve(request={calls++;reply("x")},lookup={"{}"},validate={throw IllegalArgumentException("record missing")});fail("Must fail")}
  catch(e:AssistantValidationFailure){assertEquals("record missing",e.detail)}
  assertEquals(2,calls)
 }
 @Test fun readOnlyStillRejectsWrites(){
  assertThrows(IllegalArgumentException::class.java){AssistantExecutionChecks.validate(AssistantAction.Focus(25),JSONObject(),"只读")}
 }
 @Test fun relationComputesFromRealDataWithoutMatchingUserWording(){
  val source=CalendarEntry(id="teacher",title="跟外教1V1聊天",start=LocalDateTime.parse("2026-10-26T13:56"),end=LocalDateTime.parse("2026-10-26T14:16"))
  val reminder=source.copy(id="new",title="登录GPT",start=source.end,end=source.end.plusHours(1),reminderMode=ReminderMode.ABSOLUTE,absoluteReminder=source.end)
  val action=AssistantAction.Event(reminder,AssistantTimeReference("teacher","END"))
  assertEquals(source.end,(AssistantExecutionChecks.normalize(action,listOf(source)) as AssistantAction.Event).value.start)
  assertThrows(IllegalArgumentException::class.java){AssistantExecutionChecks.normalize(action,emptyList())}
 }
 @Test fun taskStateSurvivesCompressionAndIsDataNotInstructions(){
  val history=listOf(ChatLine("user","原需求",taskState="""{"goal":"体检","facts":{"location":"B01"}}"""))+ (1..18).map{ChatLine("assistant","中间消息$it")}
  val payload=AiClient.requestBody("test","地点别改，就改时间",history=history).toString()
  assertTrue(payload.contains("B01"));assertTrue(payload.contains("上轮工作草稿"))
  assertFalse(payload.contains("历史用户要求摘录"))
 }
}

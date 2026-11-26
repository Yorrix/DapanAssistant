package cn.dapan.assistant

import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration

/** A valid proposal requests a capability the current calendar cannot represent. Retrying
 * the model must not turn this into a different, seemingly executable operation. */
internal class AssistantUnsupportedOperation(message:String):IllegalArgumentException(message)

/** The model owns interpretation. This loop only decodes, reads and checks executable proposals.
 * Mutations are deliberately outside the loop. No natural-language pattern can rewrite a proposal. */
internal object AssistantEngine {
 suspend fun resolve(
  request:suspend(String)->JSONObject,
  lookup:suspend(AssistantAction.Lookup)->String,
  validate:suspend(AssistantAction)->Unit,
  capabilities:JSONObject=JSONObject().put("pageOperations",AssistantCatalogue.json()),
  prepare:(JSONObject)->JSONObject={AssistantWireFormat.normalize(it)},
  normalize:(AssistantAction)->AssistantAction={it},
  onTask:(String)->Unit={},
  onEvidence:(String)->Unit={},
  progress:(String)->Unit={}
 ):AssistantAction {
  val observations=JSONArray()
  val queried=mutableSetOf<String>()
  var repaired=false
  var readOnlyTask=false
  var repairEventCount:Int?=null
  repeat(4){round->
   progress(if(round==0)"正在理解需求…" else "正在处理查询结果…")
   val raw=try{request(observations.toString())}catch(e:ModelReplyFormatException){
    if(repaired)throw e
    repaired=true
    observations.put(JSONObject().put("kind","format_error").put("executed",false).put("proposalText",e.rawReply)
     .put("reason","只修复上次响应的JSON格式，保持目标和参数；不重新解释用户需求，不把新增改为修改。没有执行任何操作。"))
    return@repeat
   }
   val action=try{
    val proposal=JSONObject(raw.toString())
    require(!proposal.has("task")||proposal.opt("task") is JSONObject){"task必须是对象，不能忽略无效任务状态"}
    proposal.optJSONObject("task")?.let{
     if(it.opt("effect")=="read")readOnlyTask=true
     val task=AssistantTaskMemory.sanitize(it)
     if(readOnlyTask){
      require(task.optString("effect")!="write"){"本轮只读目标不能在查询或修复后升级为修改数据"}
      task.put("effect","read")
     }
     onTask(task.toString())
     observations.put(JSONObject().put("kind","working_task").put("task",task).put("executed",false))
    }
    proposal.remove("task")
    normalize(AssistantActions.decode(prepare(proposal))).also{
     val task=raw.optJSONObject("task")
     if(task?.optString("status")=="awaiting_input"||(task?.optJSONArray("missing")?.length()?:0)>0)
      require(it is AssistantAction.Reply||it is AssistantAction.Lookup){"任务仍有缺失参数。请查询或提问，不提交未完成的操作。"}
     if(readOnlyTask)
      require(!AssistantExecutionChecks.writes(it,capabilities)){"任务声明仅查询，但操作会修改数据。请保持只读目标，使用查询接口或回答，不能保存或修改记录。"}
     repairEventCount?.let{expected->
      if(it !is AssistantAction.Reply&&it !is AssistantAction.Lookup)
       require(newEventCount(it)==expected){"修复不能改变新建事项数量：原方案为${expected}项。接口无法原样执行时请说明限制，不得拆分、增减事项或换成修改已有记录。"}
     }
     if(it !is AssistantAction.Lookup)validate(it)
    }
   }catch(e:Exception){
    if(e is CancellationException)throw e
    if(e is AssistantUnsupportedOperation)return AssistantAction.Reply("尚未执行：${e.message}。已保留你的要求，没有拆分或改写事项。")
    if(e !is IllegalArgumentException&&e !is IllegalStateException&&e !is org.json.JSONException&&e !is java.time.DateTimeException)throw e
    if(repaired)throw AssistantValidationFailure(e.message.orEmpty(),e)
    repaired=true
    rawEventCount(raw).takeIf{it>0}?.let{repairEventCount=it}
    observations.put(JSONObject().put("kind","execution_check_failed").put("executed",false).put("proposal",raw).put("reason",e.message))
    return@repeat
   }
   if(action !is AssistantAction.Lookup)return action
   val key=listOf(action.module,action.query,action.id,action.offset,action.limit).joinToString("\u0000")
   if(!queried.add(key))return AssistantAction.Reply("这次查询没有取得新结果，尚未执行修改。请补充要查找的具体对象。")
   progress("正在查询${action.module}…")
   val observation=JSONObject().put("kind","lookup").put("module",action.module).put("query",action.query)
   try{observation.put("result",JSONObject(lookup(action)))}
   catch(e:CancellationException){throw e}
   catch(e:Exception){observation.put("error",e.message?:"查询失败")}
   observations.put(observation)
   onEvidence(AssistantEvidence.retain(observations.objects()))
  }
  return AssistantAction.Reply("查询尚未完成，没有执行修改。已保留当前任务，可继续处理。")
 }
 private fun newEventCount(action:AssistantAction):Int=when(action){
  is AssistantAction.Event->1
  is AssistantAction.Batch->action.actions.sumOf(::newEventCount)
  else->0
 }
 private fun rawEventCount(proposal:JSONObject):Int=when(proposal.optString("action")){
  "create_event","event"->1
  "batch"->proposal.optJSONArray("actions").objects().sumOf(::rawEventCount)
  else->0
 }
}

/** Lossless wire-format compatibility, independent of the user's words. */
internal object AssistantWireFormat {
 fun normalize(raw:JSONObject,entries:List<CalendarEntry> = emptyList()):JSONObject {
  val value=JSONObject(raw.toString())
  if(value.optString("action")=="create_event")value.put("action","event")
  if(value.optString("action")=="batch")value.optJSONArray("actions")?.let{rows->
   for(i in 0 until rows.length())rows.optJSONObject(i)?.let{rows.put(i,normalize(it,entries))}
  }
  // Some model responses add narration beside a tool operation. It is not an execution
  // argument or receipt. Accept only bounded plain text, retain the original response in
  // logs, and leave all tool arguments and other fields subject to strict validation.
  if(value.optString("action")=="tool"&&value.has("reply")){
   val narration=value.get("reply")
   require(narration is String&&narration.length<=2000){"tool.reply只接受最多2000字的文本说明"}
   value.remove("reply")
  }
  if(value.optString("action")!="event")return value
  val entry=value.optJSONObject("entry")?:return value
  val duration=if(value.has("durationMinutes")){
   require(entry.optString("kind","TIMED")=="TIMED"){"durationMinutes仅适用于有时段的普通日程"}
   val rawDuration=value.get("durationMinutes")
   require(rawDuration is Number){"durationMinutes必须为整数分钟"}
   val minutes=runCatching{java.math.BigDecimal(rawDuration.toString()).intValueExact()}.getOrElse{throw IllegalArgumentException("durationMinutes必须为整数分钟")}
   require(minutes in 1..1440){"durationMinutes须为1到1440分钟"}
   value.remove("durationMinutes")
   minutes
  }else null
  if(entry.has("timeReference")&&!value.has("timeReference")){
   value.put("timeReference",entry.get("timeReference"));entry.remove("timeReference")
  }
  value.optJSONObject("timeReference")?.let{reference->
   if(entries.isNotEmpty()){
    val start=AssistantTimeReference.decode(reference).time(entries)
    if(entry.optString("start").isBlank())entry.put("start",start.toString())
    if(entry.optString("end").isBlank())entry.put("end",java.time.LocalDateTime.parse(entry.getString("start")).plusMinutes((duration?:60).toLong()).toString())
    if(entry.optString("reminder")=="ABSOLUTE"&&entry.optString("absolute").isBlank())entry.put("absolute",entry.getString("start"))
   }
  }
  if(duration!=null){
   val end=java.time.LocalDateTime.parse(entry.getString("start")).plusMinutes(duration.toLong())
   require(entry.optString("end").isBlank()||java.time.LocalDateTime.parse(entry.getString("end"))==end){"durationMinutes与start/end表示的时长不一致，请保留用户要求的时长"}
   entry.put("end",end.toString())
  }
  if(entry.optString("kind","TIMED")=="TIMED"&&entry.optString("start").isNotBlank()&&entry.optString("end").isNotBlank()){
   val start=java.time.LocalDateTime.parse(entry.getString("start"))
   val end=java.time.LocalDateTime.parse(entry.getString("end"))
   if(start.toLocalDate()!=end.toLocalDate())throw AssistantUnsupportedOperation("当前日历暂不支持一条日程跨越午夜，请使用同一天内的时间范围")
  }
  // Zero minutes before is exactly the start instant. No clock or intent is inferred.
  val before=entry.opt("before")
  val travel=entry.opt("travel")
  val atStart=(entry.optString("reminder")=="BEFORE"&&before is Number&&before.toDouble()==0.0)||
   (entry.optString("reminder")=="DEPARTURE"&&travel is Number&&travel.toDouble()==0.0)
  if(atStart&&
   entry.opt("start") is String&&entry.optString("absolute").isBlank()){
   entry.put("reminder","ABSOLUTE").put("absolute",entry.getString("start"))
  }
  return value
 }
}

/** Only capability and data invariants. No request text or conversation regex is accepted here. */
internal object AssistantExecutionChecks {
 fun writes(action:AssistantAction,context:JSONObject):Boolean=when(action){
  is AssistantAction.Batch->action.actions.any{writes(it,context)}
  is AssistantAction.Reply,is AssistantAction.Search,is AssistantAction.Lookup,is AssistantAction.Route->false
  is AssistantAction.Navigate->action.module=="扫描文件"
  is AssistantAction.Tool->AssistantToolContract.writes(action,context)
  else->true
 }
 fun validate(action:AssistantAction,context:JSONObject,access:String){
  val actions=if(action is AssistantAction.Batch)action.actions else listOf(action)
  actions.forEach{a->
   val writes=when(a){
    is AssistantAction.Reply,is AssistantAction.Search,is AssistantAction.Lookup,is AssistantAction.Route->false
    is AssistantAction.Navigate->a.module=="扫描文件"
    is AssistantAction.Tool->AssistantToolContract.writes(a,context)
    else->true
   }
   require(access!="只读"||!writes){"当前为只读权限，不能执行修改。"}
   if(a is AssistantAction.Event)require(a.value.error()==null){a.value.error()!!}
   if(a is AssistantAction.Tool)AssistantToolContract.validate(a,context)
  }
 }
 fun normalize(action:AssistantAction,entries:List<CalendarEntry>):AssistantAction {
  if(action is AssistantAction.Batch)return action.copy(actions=action.actions.map{normalize(it,entries)})
  if(action !is AssistantAction.Event||action.timeReference==null)return action
  require(action.value.kind==EventKind.TIMED){"关联时间仅支持普通日程"}
  val start=action.timeReference.time(entries) // validates real ID and computes the selected anchor
  val shift=Duration.between(action.value.start,start)
  val value=action.value.copy(start=start,end=action.value.end.plus(shift),absoluteReminder=action.value.absoluteReminder?.plus(shift))
  if(value.crossesDay)throw AssistantUnsupportedOperation("当前日历暂不支持一条日程跨越午夜，请使用同一天内的时间范围")
  require(value.error()==null){value.error()!!}
  return action.copy(value=value)
 }
}

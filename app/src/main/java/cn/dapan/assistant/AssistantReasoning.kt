package cn.dapan.assistant

import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

internal class AssistantValidationFailure(val detail:String,cause:Throwable):IllegalArgumentException(
 "这次操作仍有信息冲突，尚未执行。你的要求已保留，可以重试。",cause)

internal object AssistantToolContract {
 fun writes(action:AssistantAction.Tool,context:JSONObject):Boolean{
  val module=AssistantSurfaces.canonical(action.module)
  return listOf("globalOperations","pageOperations").firstNotNullOfOrNull{key->
   context.optJSONObject(key)?.let{catalogue->catalogue.keys().asSequence().filter{AssistantSurfaces.canonical(it)==module}
    .flatMap{catalogue.optJSONArray(it).objects().asSequence()}.firstOrNull{it.optString("op")==action.operation}?.optBoolean("writes",true)}
  }?:true
 }
 fun validate(action:AssistantAction.Tool,context:JSONObject){
  val module=AssistantSurfaces.canonical(action.module)
  val operations=linkedMapOf<String,JSONObject>()
  listOf("pageOperations","globalOperations").forEach{key->
   context.optJSONObject(key)?.let{catalogue->catalogue.keys().forEach{name->
    if(AssistantSurfaces.canonical(name)==module)catalogue.optJSONArray(name).objects().forEach{operations[it.getString("op")]=it}
   }}
  }
  context.optJSONObject("current")?.let{current->
   if(AssistantSurfaces.canonical(current.optString("screen"))==module)
    current.optJSONArray("operations").objects().forEach{operations[it.getString("op")]=it}
  }
  val operation=operations[action.operation]?:throw IllegalArgumentException(
   "$module 不支持 ${action.operation}；可用操作：${operations.keys.joinToString()}，不得编造接口")
  val fields=(operation.optJSONArray("fields")?:JSONArray()).objectsAsText()
  val extra=action.args.keys().asSequence().filter{it !in fields}.toList()
  require(extra.isEmpty()){"${action.operation} 不支持参数 ${extra.joinToString()}；允许参数：${fields.joinToString()}"}
  if(module=="资料库"&&action.operation!="save_attachments"&&action.args.has("id")){
   require(context.optJSONArray("attachments").objects().none{it.optString("id")==action.args.optString("id")}){
    "这是临时附件ID，不能读取/修改资料库。先lookup资料库，用空id和文件名检索真实id，再继续完成用户请求。"
   }
  }
  AssistantToolArguments.validate(module,action.operation,action.args)
 }
}

internal object AssistantRecordSelection {
 fun calendar(entries:List<CalendarEntry>,now:java.time.LocalDateTime,limit:Int=500):List<CalendarEntry> =
  entries.sortedWith(compareBy<CalendarEntry>(
   {if(it.kind==EventKind.TODO&&!it.completed)0 else if(!it.completed&&it.end>=now)1 else 2},
   {kotlin.math.abs(java.time.Duration.between(now,it.start).toMinutes())}
  )).take(limit).sortedBy{it.start}
}


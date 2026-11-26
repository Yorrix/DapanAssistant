package cn.dapan.assistant

import org.json.JSONArray
import org.json.JSONObject

/** A model-maintained working draft, never an authorization or an execution receipt. */
internal object AssistantTaskMemory {
 fun sanitize(value:JSONObject):JSONObject {
  require(value.toString().length<=12000){"任务状态过长，请只保留当前目标和参数"}
  listOf("goal","status","effect").filter(value::has).forEach{key->require(value.get(key) is String){"task.${key}必须是文本"}}
  if(value.has("facts"))require(value.get("facts") is JSONObject){"task.facts必须是对象"}
  listOf("references","targets","missing","corrections").filter(value::has).forEach{key->require(value.get(key) is JSONArray){"task.${key}必须是数组"}}
  if(value.has("status"))require(value.getString("status") in setOf("active","awaiting_input","closed")){"task.status必须是active/awaiting_input/closed"}
  if(value.has("effect"))require(value.getString("effect") in setOf("read","write")){"task.effect必须是read/write"}
  val result=JSONObject()
  listOf("goal","facts","references","targets","missing","corrections").forEach{key->value.opt(key)?.let{result.put(key,it)}}
  result.put("status",value.optString("status").takeIf{it in setOf("active","awaiting_input","closed")}?:"active")
  value.optString("effect").takeIf{it in setOf("read","write")}?.let{result.put("effect",it)}
  return result
 }
 fun latest(history:List<ChatLine>)=history.lastOrNull{it.taskState.isNotBlank()}?.let{line->
  JSONObject().put("draft",JSONObject(line.taskState)).put("sourceMessageId",line.id)
   .put("subsequentResults",JSONArray(history.dropWhile{it.id!=line.id}.drop(1).filter{it.role=="assistant"}.takeLast(8).map{
    JSONObject().put("text",it.text.take(1800)).put("operation",it.operation?.let{op->JSONObject().put("status",op.status.name).put("summary",op.summary)})
   }))
 }
}

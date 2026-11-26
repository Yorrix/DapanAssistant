package cn.dapan.assistant

import org.json.JSONArray
import org.json.JSONObject

/** Availability is distinct from a fresh upload or from content read for this request. */
internal object AssistantAttachmentContext {
 fun describe(available:List<AssistantFile>,current:List<AssistantFile>,selectedForRead:List<AssistantFile>):JSONArray {
  val currentIds=current.map{it.id}.toSet()
  val selectedIds=selectedForRead.map{it.id}.toSet()
  return JSONArray(available.distinctBy{it.id}.map{file->JSONObject()
   .put("id",file.id).put("name",file.name).put("hint",file.hint)
   .put("origin",if(file.id in currentIds)"current" else "history")
   .put("selectedForRead",file.id in selectedIds)})
 }
}

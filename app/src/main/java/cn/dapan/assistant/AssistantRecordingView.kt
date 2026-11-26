package cn.dapan.assistant

import org.json.JSONObject

internal data class RecordingViewSelection(val folderId:String,val clipId:String?,val all:Boolean)

/** Explicit folder selection is folder-wide; omitted scope retains the visible selection. */
internal object AssistantRecordingView {
 fun resolve(args:JSONObject,currentFolderId:String?,currentClipId:String?,currentAll:Boolean,
             folderIds:Set<String>,clipFolders:Map<String,String>):RecordingViewSelection {
  val folderId=if(args.has("folderId"))args.text("folderId",100)else currentFolderId.orEmpty()
  require(folderId in folderIds){"请指定录音记录"}
  val clip=args.optString("clipId").trim()
  require(clip.isBlank()||clipFolders[clip]==folderId){"录音不属于指定记录，请重新选择"}
  val all=when {
   args.has("all")->args.getBoolean("all")
   clip.isNotBlank()->false
   args.has("folderId")->true
   else->currentAll
  }
  require(!all||clip.isBlank()){"全部与单条录音不能同时选择"}
  val target=if(all)null else (clip.takeIf{it.isNotBlank()}
   ?:currentClipId?.takeIf{folderId==currentFolderId&&clipFolders[it]==folderId})
  require(all||target!=null){"请选择录音或全部"}
  return RecordingViewSelection(folderId,target,all)
 }
}

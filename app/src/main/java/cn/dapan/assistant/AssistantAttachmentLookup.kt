package cn.dapan.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException

/** Read-only access to explicitly available temporary attachments. This does not import into
 * the library, write an index, run OCR, upload an image, or accept a path supplied by the model. */
internal object AssistantAttachmentLookup {
 private fun metadata(file:AssistantFile)=JSONObject()
  .put("id",file.id).put("name",file.name).put("mime",file.mime).put("bytes",file.bytes)
  .put("source","temporary_attachment").put("persisted",false)
  .put("available",File(file.path).isFile)
  .put("requiresVisualProcessing",LibrarySearch.format(file.name,file.mime)==LibraryTextFormat.IMAGE)

 private fun envelope(query:String)=JSONObject().put("module","附件").put("query",query)
  .put("source","temporary_attachment").put("persisted",false).put("remoteProcessing",false)

 private fun unavailable(file:AssistantFile,query:String,status:String,hint:String)=envelope(query)
  .put("mode","unavailable").put("status",status).put("file",metadata(file))
  .put("evidence",JSONArray()).put("hint",hint)

 /** Without id, list/rank metadata only; with id, query or page the locally extracted text.
  * The injected extractor is for isolated tests; production uses AssistantFiles.extractText. */
 fun read(
  available:List<AssistantFile>,query:String="",id:String="",offset:Int=0,limit:Int=10000,
  extract:(AssistantFile)->Pair<String,String> = {file->AssistantFiles.extractText(File(file.path),file.name,file.mime)}
 ):String {
  val files=available.distinctBy{it.id}
  if(id.isBlank()){
   val ranked=files.map{file->file to LibrarySearch.match(file.name,file.hint,"",query)}
   val matches=ranked.filter{it.second.matchedTerms.isNotEmpty()}
   val selected=if(query.isNotBlank()&&matches.isNotEmpty())matches.sortedByDescending{it.second.score}else ranked
   val start=offset.coerceIn(0,selected.size)
   val page=selected.drop(start).take(limit.coerceIn(1,12))
   val more=start+page.size<selected.size
   return envelope(query).put("mode","list_attachments").put("status","metadata_only")
    .put("metadataMatched",query.isBlank()||matches.isNotEmpty()).put("total",selected.size)
    .put("offsetUnit","附件列表序号；此处未读取正文")
    .put("items",JSONArray(page.map{(file,match)->metadata(file).put("matchedTerms",JSONArray(match.matchedTerms))}))
    .put("hasMore",more).put("nextOffset",if(more)start+page.size else JSONObject.NULL)
    .put("hint","这里只列出缓存附件信息。query按文件名/类型提示匹配；无匹配时仍列出候选，不能据名称猜正文。用真实附件id继续lookup附件读取；id不能用于lookup资料库，读取不需要先保存。")
    .toString()
  }
  val file=files.singleOrNull{it.id==id}?:return envelope(query).put("mode","unavailable").put("status","not_found")
   .put("evidence",JSONArray()).put("hint","该id不在当前附件列表内，不能读取任意路径或资料库id。先用空id列出附件；若已保存，请另用lookup资料库检索真实资料库id。")
   .toString()
  val path=File(file.path)
  if(!path.isFile)return unavailable(file,query,"expired","附件缓存已失效，尚未重新读取。可先按文件名查询资料库中的已保存副本；找不到副本时才请用户重新选择原文件。").toString()
  if(path.length()>AssistantFiles.MAX_BYTES)return unavailable(file,query,"unreadable","缓存附件超过本地读取大小上限，尚未读取正文，请拆分文件。").toString()
  if(LibrarySearch.format(file.name,file.mime)==LibraryTextFormat.IMAGE)
   return unavailable(file,query,"unreadable","这是图片，当前只读缓存接口不能提供图片正文，也没有执行OCR或上传原图。请通过现有附件选择/视觉处理入口读取，或查询已有资料库文字索引；公用图片识别仍须走原有告知与确认流程。")
    .put("requiresVisualProcessing",true).toString()
  val (text,state)=try{extract(file)}catch(e:CancellationException){throw e}catch(e:Exception){
   return unavailable(file,query,"unreadable","本机文字提取失败（${e.javaClass.simpleName}），没有可引用正文；未上传文件或执行云端识别。可改用可读格式或现有视觉处理入口。").toString()
  }
  if(text.isBlank())return unavailable(file,query,"unreadable","未取得可读正文：$state。不能根据文件名回答。此接口没有上传文件或自动识别图片；可使用现有视觉入口或查询资料库已生成的文字索引。")
   .put("indexState",state).toString()
  val version="attachment-text-v1-"+MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
  val document=LibraryDocument(file.id,file.name,file.mime,"",path.length(),path.lastModified(),"",text,state,"临时附件",textVersion=version)
  val partial=LibrarySearch.isPartial(state)
  return LibraryRetrieval.document(document,query,offset.coerceIn(0,200000),limit.coerceIn(500,16000))
   .put("module","附件").put("source","temporary_attachment").put("persisted",false).put("remoteProcessing",false)
   .put("status",if(partial)"partial"else"readable").put("partialIndex",partial)
   .put("textSource","本机从临时缓存提取的文字；未上传原文件、未执行OCR，未包含图片、样式和嵌入对象")
   .put("idNamespace","附件id；后续使用lookup附件，不是lookup资料库")
   .toString()
 }
}

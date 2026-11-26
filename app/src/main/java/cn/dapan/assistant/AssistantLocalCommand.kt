package cn.dapan.assistant
internal object AssistantLocalCommand {
 fun directDestination(request:String):String? {
  val text=request.trim().trimEnd('。','！','!','.')
  val target=if(text in AssistantActions.destinations)text else
   Regex("^(?:(?:请你|请|麻烦你|麻烦|帮我|给我)\\s*)*(?:打开|进入|切换到|跳到)\\s*(.+?)(?:页面|功能)?(?:一下)?$").matchEntire(text)?.groupValues?.get(1)?:return null
  return target.takeIf{it in AssistantActions.destinations}?.let{if(it in setOf("录音摘要","会议摘要"))"会议纪要"else it}
 }
}

package cn.dapan.assistant

import org.json.JSONArray
import org.json.JSONObject

/** Keeps the transcript intact. Only the copy sent to the model is compressed. */
internal object ConversationCompression {
    const val MARKER="已压缩此前对话，原聊天记录仍可查看。"
    private fun excerpt(text:String,limit:Int):String {
        if(text.length<=limit) return text
        return text.take(limit*2/3)+"\n[…节选…]\n"+text.takeLast(limit/3-10)
    }
    fun messages(history:List<ChatLine>,request:String):List<JSONObject>{
        val eligible=history.filter{it.includeInModel || it.role=="user" || it.operation!=null}
        var budget=10500
        val recent=mutableListOf<JSONObject>()
        // Pre-upgrade conversations have no task draft yet: retain recent original turns
        // until a model-maintained state exists, rather than lose the current task at migration.
        val boundary=if(history.any{it.taskState.isNotBlank()})eligible.indexOfLast{it.role=="assistant" && it.text==MARKER}else -1
        for(line in eligible.drop(boundary+1).asReversed().take(12)){
            val body=excerpt(line.modelText,if(line.role=="user") 2400 else 3200)
            if(body.length>budget) break
            recent+=JSONObject().put("role",line.role).put("content",body)
            budget-=body.length
        }
        // Old prose snippets can resurrect values the user already corrected. The explicit
        // task draft and execution receipts are carried separately, without excerpting fields.
        return recent.asReversed()
    }
}

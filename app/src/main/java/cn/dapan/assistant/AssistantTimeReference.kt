package cn.dapan.assistant

import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/** The model selects a real record and relation; the device computes the clock.
 * This avoids requiring a spoken sentence to match one hard-coded course-name grammar. */
data class AssistantTimeReference(val eventId:String,val anchor:String,val offsetMinutes:Int=0) {
 companion object {
  fun decode(o:JSONObject):AssistantTimeReference {
   require(o.keys().asSequence().all{it in setOf("eventId","anchor","offsetMinutes")}){"timeReference只接受eventId、anchor、offsetMinutes"}
   require(o.get("eventId") is String&&o.getString("eventId").isNotBlank()){"关联时间需要真实日程eventId"}
   require(o.get("anchor") is String&&o.getString("anchor") in setOf("START","END","DEPARTURE")){"anchor为START/END/DEPARTURE"}
   val offset=if(o.has("offsetMinutes")){
    require(o.get("offsetMinutes") is Number){"offsetMinutes必须为整数"}
    runCatching{java.math.BigDecimal(o.get("offsetMinutes").toString()).intValueExact()}.getOrElse{throw IllegalArgumentException("offsetMinutes必须为整数")}
   }else 0
   require(offset in -1440..1440){"关联时间偏移超出一天，请说明日期"}
   return AssistantTimeReference(o.getString("eventId"),o.getString("anchor"),offset)
  }
 }
 fun source(entries:List<CalendarEntry>)=entries.singleOrNull{it.id==eventId&&it.kind==EventKind.TIMED}
  ?:throw IllegalArgumentException("关联日程不存在或不是有时段的日程，请查询真实记录后重新选择")
 fun time(entries:List<CalendarEntry>):LocalDateTime {
  val e=source(entries)
  val base=when(anchor){"START"->e.start;"END"->e.end;else->e.start.minusMinutes(e.travelMinutes.toLong())}
  return base.plusMinutes(offsetMinutes.toLong())
 }
}

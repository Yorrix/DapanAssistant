package cn.dapan.assistant

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import java.time.LocalDate
import kotlinx.coroutines.runBlocking

class AssistantCompactClockTest {
 @Test fun submittedFeedbackPassesFirstAttempt()=runBlocking {
  val today=LocalDate.of(2026,11,26)
  val day=today.plusDays(2)
  val event=CalendarEntry(title="体检",start=day.atTime(9,0),end=day.atTime(9,15),location="B01网球馆",travelMinutes=20,reminderMode=ReminderMode.DEPARTURE)
  listOf("周六","这周六").forEach{date->
   val text="$date b01网球馆 9.-9.15体检 路程20min 出发提醒"
   assertEquals("$date b01网球馆 09:00-09:15体检 路程20min 出发提醒",AssistantCompactClock.normalize(text))
   var calls=0
   val result=AssistantReasoning.resolve(request={calls++;JSONObject().put("action","event").put("entry",entryToJson(event))},lookup={error("No lookup needed")},validate={AssistantRequestChecks.validate(it,text,emptyList(),JSONObject(),"完全控制",today)})
   assertEquals(1,calls)
   assertEquals(day.atTime(8,40),(result as AssistantAction.Event).value.reminderTime())
  }
 }
 @Test fun datesInvalidTimesAndUnrelatedNumbersRemainUntouched(){
  listOf("11.10-11.15", "9.-9.99", "29.-9.15", "9.-29.15", "9.-9.150", "版本1.0.12", "B01 路程20min", "9:00-9:15").forEach{assertEquals(it,it,AssistantCompactClock.normalize(it))}
 }
 @Test fun absentTimeStillFails(){
  val day=LocalDate.of(2026,11,28)
  val event=CalendarEntry(title="体检",start=day.atTime(9,0),end=day.atTime(9,15))
  assertThrows(IllegalArgumentException::class.java){AssistantRequestChecks.validate(AssistantAction.Event(event),"周六B01体检路程20min",emptyList(),JSONObject(),"完全控制",day.minusDays(2))}
 }
}

// Historical regression baseline; not used by the production assistant.
package cn.dapan.assistant

/** Dot notation is a clock only in a range with an unambiguous bare-hour endpoint.
 * Two dotted endpoints alone could instead mean dates (11.10-11.15). */
internal object AssistantCompactClock {
 private val range=Regex("(?<![\\d.])([01]?\\d|2[0-3])\\.\\s*[-—–~～至到]\\s*([01]?\\d|2[0-3])[.．]([0-5]\\d)(?![\\d.])")
 fun normalize(text:String)=range.replace(text){m->
  "%02d:00-%02d:%s".format(java.util.Locale.ROOT,m.groupValues[1].toInt(),m.groupValues[2].toInt(),m.groupValues[3])
 }
}

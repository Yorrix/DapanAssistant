package cn.dapan.assistant

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AssistantRecordingViewTest {
 private val folders=setOf("math","english")
 private val clips=mapOf("math-1" to "math","math-2" to "math","english-1" to "english")
 private fun select(args:String,currentFolder:String?="math",currentClip:String?="math-1",all:Boolean=false)=
  AssistantRecordingView.resolve(JSONObject(args),currentFolder,currentClip,all,folders,clips)

 @Test fun explicitSameFolderClearsOldSingleClipScope() {
  val result=select("""{"folderId":"math","query":"极限"}""")
  assertEquals(RecordingViewSelection("math",null,true),result)
 }
 @Test fun explicitOtherFolderNeverInheritsTheOldClip() {
  assertEquals(RecordingViewSelection("english",null,true),select("""{"folderId":"english"}"""))
 }
 @Test fun firstOpenWithFolderSearchesAllClips() {
  assertEquals(RecordingViewSelection("math",null,true),select("""{"folderId":"math","query":"极限"}""",null,null,true))
 }
 @Test fun queryWithoutScopeRetainsTheSelectedClip() {
  assertEquals(RecordingViewSelection("math","math-1",false),select("""{"query":"极限","tab":"转写"}"""))
 }
 @Test fun queryWithoutScopeRetainsAllMode() {
  assertEquals(RecordingViewSelection("math",null,true),select("""{"query":"极限"}""","math",null,true))
 }
 @Test fun explicitClipWinsOverTheFolderDefault() {
  assertEquals(RecordingViewSelection("math","math-2",false),select("""{"folderId":"math","clipId":"math-2"}"""))
 }
 @Test fun explicitAllFalseCanRetainASingleClipInTheSameFolder() {
  assertEquals(RecordingViewSelection("math","math-1",false),select("""{"folderId":"math","all":false}"""))
 }
 @Test fun explicitAllTrueClearsSingleClipSelection() {
  assertEquals(RecordingViewSelection("math",null,true),select("""{"all":true}"""))
 }
 @Test fun conflictingOrInvalidSelectionsAreRejected() {
  listOf(
   """{"folderId":"math","clipId":"english-1"}""",
   """{"folderId":"math","clipId":"math-1","all":true}""",
   """{"folderId":"english","all":false}""",
   """{"folderId":"unknown"}""",
   """{"folderId":""}"""
  ).forEach{assertThrows(it,IllegalArgumentException::class.java){select(it)}}
 }
 @Test fun staleSelectedClipCannotSilentlyChooseAnotherClip() {
  assertThrows(IllegalArgumentException::class.java){select("""{"query":"极限"}""","math","removed-clip",false)}
 }
}

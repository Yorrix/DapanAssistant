package cn.dapan.assistant

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Execution/state regressions, separate from the model's interpretation tests. */
class PlannerRsiTest {
    private var rows=listOf<NoteRow>()
    private var writes=0
    private fun prepare(module:String,op:String,args:String)=preparePlanner(module,op,JSONObject(args),{rows},{rows=it;writes++})

    @Test fun siblingCreationPreservesHierarchyAndOnlyUnfoldsItsParent()=runBlocking {
        val parent=NoteRow(id="study",title="学习",folded=true)
        val sibling=NoteRow(id="math",title="数学",parent="study",folded=true)
        val descendant=NoteRow(id="calculus",title="高等数学",parent="math")
        val unrelated=NoteRow(id="research",title="科研",folded=true)
        rows=listOf(parent,sibling,descendant,unrelated)
        val action=prepare("大纲","add","""{"title":"英语","parentId":"study"}""")
        assertEquals(0,writes)
        assertEquals(parent,rows.first())
        action.run()
        val english=rows.single{it.title=="英语"}
        assertEquals("study",english.parent)
        assertFalse(rows.single{it.id=="study"}.folded)
        assertEquals(sibling,rows.single{it.id=="math"})
        assertEquals(descendant,rows.single{it.id=="calculus"})
        assertEquals(unrelated,rows.single{it.id=="research"})
        val depths=outline(rows,includeFolded=true).associate{it.first.id to it.second}
        assertEquals(depths["math"],depths[english.id])
        assertEquals(1,writes)
    }

    @Test fun outlineRenameDoesNotMoveOrExpandTheNode()=runBlocking {
        val root=NoteRow(id="root",title="学习",folded=false)
        val child=NoteRow(id="child",title="数学",parent="root",folded=true)
        rows=listOf(root,child)
        prepare("大纲","edit","""{"id":"child","title":"高等数学"}""").run()
        assertEquals(listOf(root,child.copy(title="高等数学")),rows)
    }

    @Test fun singleClockDoesNotInventFinishOrDateRange()=runBlocking {
        prepare("TTB","add","""{"title":"答辩","day":"2026-12-15","start":"09:00","important":true}""").run()
        val item=rows.single()
        assertEquals("2026-12-15",item.day)
        assertEquals("09:00",item.start)
        assertEquals("",item.finish)
        assertEquals("",item.last)
        assertTrue(item.important)
        assertFalse(item.crossed)
    }

    @Test fun crossingAndEmphasisPreserveTheRecordAndUnspecifiedFields()=runBlocking {
        val original=NoteRow(id="exam",title="英语四级",day="2026-12-12",start="09:00",finish="11:20",important=true)
        val other=NoteRow(id="other",title="竞赛",day="2026-12-15")
        rows=listOf(original,other)
        prepare("TTB","edit","""{"id":"exam","crossed":true}""").run()
        assertEquals(listOf(original.copy(crossed=true),other),rows)
        prepare("TTB","edit","""{"id":"exam","crossed":false,"important":false}""").run()
        assertEquals(listOf(original.copy(important=false),other),rows)
        assertEquals(2,rows.size)
    }

    @Test fun clearingOnlyFinishPreservesTheKnownStart()=runBlocking {
        val original=NoteRow(id="exam",title="答辩",day="2026-12-15",start="09:00",finish="10:00",important=true)
        rows=listOf(original)
        prepare("TTB","edit","""{"id":"exam","finish":""}""").run()
        assertEquals(listOf(original.copy(finish="")),rows)
    }

    @Test fun invalidDatesAndUnknownParentNeverWrite() {
        val original=NoteRow(id="exam",title="答辩",day="2026-12-15",start="09:00",finish="10:00")
        rows=listOf(original)
        listOf(
            """{"id":"exam","day":"2026-02-30"}""",
            """{"id":"exam","day":""}""",
            """{"id":"exam","last":"2026-12-14"}""",
            """{"id":"exam","start":"24:00"}""",
            """{"id":"exam","finish":"08:59"}"""
        ).forEach { args->assertTrue(args,runCatching{prepare("TTB","edit",args)}.isFailure) }
        assertTrue(runCatching{prepare("大纲","add","""{"title":"英语","parentId":"unknown"}""")}.isFailure)
        assertEquals(listOf(original),rows)
        assertEquals(0,writes)
    }

    @Test fun reviewedEditCannotOverwriteAConcurrentChange()=runBlocking {
        val original=NoteRow(id="exam",title="答辩",day="2026-12-15")
        rows=listOf(original)
        val action=prepare("TTB","edit","""{"id":"exam","important":true}""")
        rows=listOf(original.copy(title="答辩已取消"))
        assertTrue(runCatching{action.run()}.isFailure)
        assertEquals("答辩已取消",rows.single().title)
        assertFalse(rows.single().important)
        assertEquals(0,writes)
    }

    @Test fun collapsedBranchesRemainSearchableWithRealParentIds() {
        rows=listOf(NoteRow(id="root",title="学习",folded=true),NoteRow(id="child",title="数学",parent="root",folded=true),NoteRow(id="leaf",title="高等数学",parent="child"))
        val found=plannerLookup(rows,"大纲","高等数学","",0,JSONObject()).getJSONArray("items").getJSONObject(0)
        assertEquals("leaf",found.getString("id"))
        assertEquals("child",found.getString("parentId"))
        assertEquals("学习 / 数学 / 高等数学",found.getString("path"))
    }
}

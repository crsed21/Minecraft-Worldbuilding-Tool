package dev.npcstudio.quest;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class JournalPersistenceTest {
 @Test void worldSaveRetainsLongTextUnreadTrackingAndView() {
  var state=new QuestState();var id=java.util.UUID.randomUUID();var p=state.of(id);var e=new JournalData.Entry();e.id="story";e.description="История ".repeat(6000);e.record(20,"Получено");p.journal.put(e.id,e);p.active.add(e.id);p.trackedQuest=e.id;p.failed.add("other");p.journalView.selected=e.id;p.journalView.detailScroll=120;p.journalView.listScroll=30;p.journalView.expanded.add(e.id);p.journalView.categorySelections.put("active",e.id);p.journalView.categorySelections.put("failed","other");
  var saved=state.writeNbt(new net.minecraft.nbt.NbtCompound());var next=QuestState.fromNbt(saved).of(id);
  assertEquals(e.description,next.journal.get(e.id).description);assertTrue(next.journal.get(e.id).unread);assertEquals("story",next.trackedQuest);assertEquals(120,next.journalView.detailScroll);assertTrue(next.journalView.expanded.contains(e.id));assertTrue(next.failed.contains("other"));assertEquals(java.util.Map.of("active","story","failed","other"),next.journalView.categorySelections);
 }
}

package dev.npcstudio.quest;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class JournalDataTest {
 private JournalData.Entry entry(){var e=new JournalData.Entry();e.id="quest";e.description="Story";var o=new JournalData.Objective();o.required=3;o.text="Apples";e.objectives.add(o);return e;}
 @Test void progressRevisionsPreventClearingNewerUnreadUpdates(){var e=entry();e.record(0,"Started");int old=e.revision;assertTrue(e.progress(2,20));e.read(old);assertTrue(e.unread);e.read(e.revision);assertFalse(e.unread);assertFalse(e.progress(2,21));assertEquals(2,e.history.size());}
 @Test void completionPreservesHistoryAndStopsProgressChanges(){var e=entry();e.record(0,"Started");e.progress(1,20);assertTrue(e.end("finished",40));assertFalse(e.progress(0,60));assertFalse(e.end("failed",80));assertEquals(3,e.objectives.get(0).current);assertEquals(3,e.history.size());assertEquals("Story",e.description);}
 @Test void failedQuestRetainsPartialProgress(){var e=entry();e.progress(1,20);e.end("failed",40);assertEquals(1,e.objectives.get(0).current);assertEquals("failed",e.objectives.get(0).state);}
 @Test void savedSnapshotRoundTrips(){var e=entry();e.record(5,"Started");e.progress(3,50);var gson=new com.google.gson.Gson();var copy=gson.fromJson(gson.toJson(e),JournalData.Entry.class);assertEquals(e.id,copy.id);assertEquals(e.history.size(),copy.history.size());assertTrue(copy.unread);assertEquals(3,copy.objectives.get(0).current);}
}

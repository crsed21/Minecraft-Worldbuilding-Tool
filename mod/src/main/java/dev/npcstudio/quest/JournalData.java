package dev.npcstudio.quest;

import java.util.*;

/** Saved quest snapshots, independent of Minecraft rendering and packet handling. */
public final class JournalData {
    public static final class Objective {
        public String id="", text="";
        public int current, required=1;
        public String state="pending";
    }
    public static final class Update {
        public long time;
        public String text="";
        public Update() {}
        public Update(long time,String text) { this.time=time;this.text=text; }
    }
    public static final class Entry {
        public String id="", title="", type="side", description="", status="active", reward="";
        public List<Objective> objectives=new ArrayList<>();
        public List<Update> history=new ArrayList<>();
        public boolean unread=true;
        public int revision;
        public void record(long time,String text) {
            history.add(new Update(time,text));
            if(history.size()>100)history.remove(0);
            unread=true;revision++;
        }
        public boolean progress(int value,long time) {
            if(!status.equals("active")||objectives.isEmpty())return false;
            Objective o=objectives.get(0);value=Math.max(0,Math.min(o.required,value));
            if(o.current==value)return false;
            o.current=value;o.state=value>=o.required?"complete":"pending";
            record(time,o.text+": "+value+"/"+o.required);return true;
        }
        public boolean end(String next,long time) {
            if(!status.equals("active")||!Set.of("finished","failed").contains(next))return false;
            status=next;
            for(Objective o:objectives) {
                if(next.equals("finished")){o.current=o.required;o.state="complete";}
                else if(!o.state.equals("complete"))o.state="failed";
            }
            record(time,next.equals("finished")?"Задание завершено":"Задание провалено");return true;
        }
        public void read(int seenRevision) { if(revision==seenRevision)unread=false; }
    }
    public static final class View {
        public String tab="active", selected="", search="";
        public int listScroll, detailScroll;
        public Map<String,String> categorySelections = new LinkedHashMap<>();
        public Set<String> expanded=new LinkedHashSet<>();
    }
}

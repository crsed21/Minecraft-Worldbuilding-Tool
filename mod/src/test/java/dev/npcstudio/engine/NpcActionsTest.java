package dev.npcstudio.engine;
import dev.npcstudio.pack.PackModel;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class NpcActionsTest {
 @Test void disappearanceStopsActionsAndBothActionsEndDialogue() {
  for (String action : new String[]{"disappearNpc", "moveNpc"}) {
   var g=new PackModel.Graph();var a=new PackModel.Node();a.id="a";a.kind="action";a.data.params.addProperty("action",action);
   var b=new PackModel.Node();b.id="b";b.kind="action";b.data.params.addProperty("action","say");
   g.nodes.add(a);g.nodes.add(b);g.startNodeId="a";
   var e=new PackModel.Edge();e.source="a";e.target="b";g.edges.add(e);
   var fx=new GraphEngineTest.Fake();assertInstanceOf(GraphEngine.End.class,GraphEngine.start(g,fx));assertEquals(1,fx.log.size());
   fx.log.clear();GraphEngine.run(g,"a",fx);assertEquals(action.equals("disappearNpc")?1:2,fx.log.size());
  }
 }
}

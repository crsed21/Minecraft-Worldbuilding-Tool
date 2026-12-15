import test from 'node:test';
import assert from 'node:assert/strict';
import {demoProject,makeQuest,validateProject} from '../shared/project.mjs';
import {copyBlocks,pasteBlocks,copyQuests,pasteQuests,reconnect,reconnectQuest} from '../shared/clipboard.mjs';

test('several blocks are copied with the links between them and pasted with new ids',()=>{
  const p=demoProject(),g=p.npcs[0].dialogue;
  const line=g.nodes.find(n=>n.data.title==='Знакомство');
  const replies=g.edges.filter(e=>e.source===line.id).map(e=>e.target);
  const clip=copyBlocks(g,'dialogue',[line.id,...replies]);
  assert.equal(clip.nodes.length,3);assert.equal(clip.edges.length,2);       // links to outside blocks are left behind
  const before=g.nodes.length,result=pasteBlocks(g,'dialogue',clip,{x:1000,y:2000});
  assert.equal(g.nodes.length,before+3);
  const pasted=g.nodes.filter(n=>result.ids.includes(n.id));
  assert.equal(Math.min(...pasted.map(n=>n.position.x)),1000);
  assert.equal(Math.min(...pasted.map(n=>n.position.y)),2000);
  assert.ok(g.edges.filter(e=>result.ids.includes(e.source)).every(e=>result.ids.includes(e.target)));
  assert.equal(validateProject(p).filter(i=>i.severity==='error').length,0);   // ids unique, links valid
});

test('blocks paste into another character but not into another kind of graph',()=>{
  const p=demoProject(),g=p.npcs[0].dialogue,other={startNodeId:null,nodes:[],edges:[]};
  const clip=copyBlocks(g,'dialogue',[g.nodes[0].id]);
  assert.match(pasteBlocks(other,'behavior',clip,{x:0,y:0}).error,/нельзя/);
  assert.equal(pasteBlocks(other,'dialogue',clip,{x:0,y:0}).ids.length,1);
  assert.match(pasteBlocks(other,'dialogue',null,{x:0,y:0}).error,/пуст/);
});

test('copied quest chains keep inner links only',()=>{
  const p=demoProject(),a=p.quests[0],b=makeQuest(p.npcs[0].id),c=makeQuest(p.npcs[0].id);
  a.nextQuestId=b.id;b.nextQuestId=c.id;p.quests.push(b,c);
  const r=pasteQuests(p.quests,copyQuests(p.quests,[a.id,b.id]),{x:0,y:0});
  const [na,nb]=r.ids.map(id=>p.quests.find(q=>q.id===id));
  assert.equal(na.nextQuestId,nb.id);assert.equal(nb.nextQuestId,null);
  assert.match(na.title,/копия/);
});

test('a connection end can be moved to another block within the rules',()=>{
  const p=demoProject(),g=p.npcs[0].dialogue;
  const hello=g.nodes.find(n=>n.data.title==='Знакомство'),edge=g.edges.find(e=>e.source===hello.id);
  const otherReply=g.nodes.find(n=>n.kind==='player'&&!g.edges.some(e=>e.source===hello.id&&e.target===n.id));
  assert.equal(reconnect(g,'dialogue',edge.id,{source:hello.id,target:otherReply.id,sourceHandle:'next'}),null);
  assert.equal(g.edges.find(e=>e.id===edge.id).target,otherReply.id);
  const action=g.nodes.find(n=>n.kind==='action');
  assert.match(reconnect(g,'dialogue',edge.id,{source:action.id,target:otherReply.id,sourceHandle:'next'}),/Ответ игрока/);
  assert.equal(g.edges.find(e=>e.id===edge.id).target,otherReply.id);       // unchanged after a refused move
});

test('moving a quest link refuses cycles',()=>{
  const p=demoProject(),a=p.quests[0],b=makeQuest(p.npcs[0].id),c=makeQuest(p.npcs[0].id);
  p.quests.push(b,c);a.nextQuestId=b.id;b.nextQuestId=c.id;
  assert.match(reconnectQuest(p.quests,a.id,{source:c.id,target:b.id}),/цикл/);   // would make b → c → b
  assert.equal(a.nextQuestId,b.id);                                                  // nothing changed
  assert.equal(reconnectQuest(p.quests,a.id,{source:a.id,target:c.id}),null);
  assert.equal(a.nextQuestId,c.id);
});

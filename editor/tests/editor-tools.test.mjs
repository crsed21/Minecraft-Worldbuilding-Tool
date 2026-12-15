import test from 'node:test';
import assert from 'node:assert/strict';
import {demoProject,makeNode,makeQuest} from '../shared/project.mjs';
import {autoLayout,questLayout,COLUMN} from '../shared/layout.mjs';
import {scriptOrder,countMatches,replaceAll} from '../shared/script.mjs';

test('auto layout puts every block right of the block that leads to it, without overlaps',()=>{
  const p=demoProject(),g=p.npcs[0].dialogue,note=makeNode('dialogue','note',{x:5,y:5});g.nodes.push(note);
  const pos=autoLayout(g,'dialogue');
  assert.equal(pos[note.id],undefined);                                     // notes stay where they are
  assert.equal(pos[g.startNodeId].x,60);
  const ids=g.nodes.filter(n=>n.kind!=='note').map(n=>n.id);
  assert.equal(Object.keys(pos).length,ids.length);
  const spots=new Set(ids.map(id=>`${pos[id].x}:${pos[id].y}`));assert.equal(spots.size,ids.length);
  const hello=g.nodes.find(n=>n.data.title==='Знакомство'),reply=g.edges.find(e=>e.source===hello.id).target;
  assert.equal(pos[reply].x,pos[hello.id].x+COLUMN);
});

test('quest chains are laid out one per row',()=>{
  const p=demoProject(),a=p.quests[0],b=makeQuest(p.npcs[0].id),c=makeQuest(p.npcs[0].id);a.nextQuestId=b.id;p.quests.push(b,c);
  const pos=questLayout(p.quests);
  assert.equal(pos[a.id].y,pos[b.id].y);assert.ok(pos[b.id].x>pos[a.id].x);assert.ok(pos[c.id].y>pos[a.id].y);
});

test('script order starts at the start block and numbers every block once',()=>{
  const g=demoProject().npcs[0].dialogue,order=scriptOrder(g);
  assert.equal(order[0].node.id,g.startNodeId);
  assert.equal(order.length,g.nodes.length);
  assert.deepEqual(order.map(o=>o.number),order.map((_,i)=>i+1));
});

test('search and replace covers lines, variants, answers and quests',()=>{
  const p=demoProject(),line=p.npcs[0].dialogue.nodes.find(n=>n.kind==='npc');line.data.variants=['Яблоки, яблоки!'];
  const before=countMatches(p,'яблок');
  assert.ok(before>=4);
  assert.equal(countMatches(p,'Яблок',true)<before,true);                     // case-sensitive counts fewer
  assert.equal(replaceAll(p,'яблок','груш'),before);
  assert.equal(countMatches(p,'яблок'),0);
  assert.match(p.quests[0].title,/груш/i);
  assert.equal(line.data.variants[0],'груши, груши!');
});

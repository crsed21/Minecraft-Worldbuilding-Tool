import test from 'node:test';
import assert from 'node:assert/strict';
import {adoptUserNodes} from '@xyflow/system';
import {updateNodeView,withNodeView,clearDragPositions,commitNodePositions} from '../shared/flow-state.mjs';
import {demoProject} from '../shared/project.mjs';

test('React Flow nodes remain measured across repeated drag updates and release',()=>{
  const node={id:'a',position:{x:0,y:0},data:{}},lookup=new Map(),parents=new Map();
  let view=updateNodeView({},[{id:'a',type:'dimensions',dimensions:{width:245,height:150}}]);
  for(let x=0;x<200;x++){
    view=updateNodeView(view,[{id:'a',type:'position',position:{x,y:30},dragging:true}]);
    const rendered=withNodeView(node,view);
    const result=adoptUserNodes([rendered],lookup,parents);
    assert.equal(result.nodesInitialized,true);
    assert.deepEqual(lookup.get('a').measured,{width:245,height:150});
    assert.equal(rendered.position.x,x);
  }
  view=clearDragPositions(view);
  const result=adoptUserNodes([withNodeView({...node,position:{x:199,y:30}},view)],lookup,parents);
  assert.equal(result.nodesInitialized,true);
  assert.equal(view.a.dragging,false);
});

test('size updates retain the current drag position and unchanged measurements are a no-op',()=>{
  const view=updateNodeView({},[{id:'a',type:'position',position:{x:120,y:80},dragging:true},{id:'a',type:'dimensions',dimensions:{width:245,height:180}}]);
  assert.deepEqual(view.a.position,{x:120,y:80});
  assert.equal(updateNodeView(view,[{id:'a',type:'dimensions',dimensions:{width:245,height:180}}]),view);
  assert.equal(updateNodeView(view,[{id:'a',type:'select',selected:true}]),view);
});

test('group drag commits final positions without leaking renderer metadata into project',()=>{
  const p=demoProject(),npc=p.npcs[0],before=structuredClone(p),moved=npc.dialogue.nodes.slice(0,2).map((n,i)=>({...n,position:{x:100+i*300,y:400},measured:{width:245,height:150},dragging:false}));
  commitNodePositions(p,npc.id,'dialogue',moved);
  for(const n of moved){const stored=npc.dialogue.nodes.find(x=>x.id===n.id);assert.deepEqual(stored.position,n.position);assert.equal('measured' in stored,false);assert.equal('dragging' in stored,false);}
  assert.deepEqual(npc.dialogue.nodes[2],before.npcs[0].dialogue.nodes[2]);
  commitNodePositions(p,npc.id,'quests',[{id:p.quests[0].id,position:{x:9,y:10}}]);
  assert.deepEqual(p.quests[0].position,{x:9,y:10});
});

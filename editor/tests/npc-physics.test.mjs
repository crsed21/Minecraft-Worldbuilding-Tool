import test from 'node:test';
import assert from 'node:assert/strict';
import {ProjectSchema,createProject,makeNode,validateProject} from '../shared/project.mjs';
import {dialogueStep} from '../shared/dialogue.mjs';
test('old movement settings retain defaults and new settings survive parsing',()=>{
 const p=createProject();p.npcs[0].movement={mode:'stand',radius:8};
 assert.deepEqual(ProjectSchema.parse(p).npcs[0].movement,{mode:'stand',radius:8,frozen:false,collision:'pushable'});
 p.npcs[0].movement={mode:'stand',radius:8,frozen:true,collision:'solid'};
 assert.equal(ProjectSchema.parse(p).npcs[0].movement.frozen,true);
 p.npcs[0].movement.collision='invalid';assert.equal(ProjectSchema.safeParse(p).success,false);
});
test('NPC transfer and disappearance end preview; transfer coordinates are validated',()=>{
 const p=createProject(),g=p.npcs[0].dialogue;
 for(const action of ['moveNpc','disappearNpc']){
  const n=makeNode('dialogue','action');n.data.params={action,x:1,y:64,z:2};g.nodes.push(n);
  g.edges.push({id:action,source:n.id,target:g.startNodeId,port:'next'});
  assert.deepEqual(dialogueStep(g,n.id,{}).next,[]);
 }
 assert.equal(validateProject(p).some(x=>x.severity==='error'),false);
 g.nodes.find(n=>n.data.params.action==='moveNpc').data.params.x=40000000;
 assert.equal(validateProject(p).some(x=>x.severity==='error'),true);
});

import test from 'node:test';import assert from 'node:assert/strict';
import {createProject,makeQuest,makeNode,ProjectSchema} from '../shared/project.mjs';import {dialogueStep} from '../shared/dialogue.mjs';
test('quest types default for old packs and failed preview quests cannot restart',()=>{
 const p=createProject(),q=makeQuest(p.npcs[0].id);delete q.type;p.quests.push(q);assert.equal(ProjectSchema.parse(p).quests[0].type,'side');q.type='main';assert.equal(ProjectSchema.parse(p).quests[0].type,'main');
 const n=makeNode('dialogue','action');n.data.params={action:'failQuest',questId:q.id};const g={nodes:[n],edges:[]};const result=dialogueStep(g,n.id,{active:[q.id],ready:[q.id]});assert.deepEqual(result.state.failed,[q.id]);assert.deepEqual(result.state.active,[]);n.data.params.action='startQuest';assert.deepEqual(dialogueStep(g,n.id,result.state).state.active,[]);
});

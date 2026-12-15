import test from 'node:test';
import assert from 'node:assert/strict';
import JSZip from 'jszip';
import {demoProject,createProject,makeNode,makeQuest,parseProject,validateProject,encodePack,decodePack,canConnect,removeNode,dialogueStep,projectFlags,answerVisible} from '../shared/project.mjs';

test('demo is valid and survives pack export/import with stable IDs and layout',async()=>{
  const p=demoProject();assert.deepEqual(validateProject(p),[]);const bytes=await encodePack(p);assert.deepEqual(await decodePack(bytes),p);
  const zip=await JSZip.loadAsync(bytes);assert.deepEqual(Object.keys(zip.files).sort(),['manifest.json','project.json']);
});
test('unknown versions, executable-shaped objects and invalid numbers are rejected',()=>{
  const p=createProject();p.version=2;assert.throws(()=>parseProject(p));p.version=1;p.npcs[0].stats.health=Infinity;assert.throws(()=>parseProject(p));p.npcs[0].stats.health=20;p.execute='process.exit()';assert.throws(()=>parseProject(p));
});
test('behaviour connections reject cycles and two outgoing links on one port',()=>{
  const a=makeNode('behavior','event'),b=makeNode('behavior','action'),c=makeNode('behavior','action');
  const g={nodes:[a,b,c],edges:[{id:'ab',source:a.id,target:b.id,port:'next'}],startNodeId:a.id};
  assert.match(canConnect(g,'behavior',a.id,c.id),/существующую связь/);
  g.edges.push({id:'bc',source:b.id,target:c.id,port:'next'});assert.match(canConnect(g,'behavior',c.id,b.id),/Циклы/);assert.match(canConnect(g,'behavior',b.id,a.id),/соединения/);
});
test('deleting a start node removes edges and reports missing entry point',()=>{
  const p=demoProject(),g=p.npcs[0].dialogue,id=g.startNodeId;removeNode(g,id);assert.equal(g.startNodeId,null);assert.ok(!g.edges.some(e=>e.source===id||e.target===id));assert.ok(validateProject(p).some(i=>i.message.includes('стартовую')));
});
test('broken quest references and duplicate IDs block export',async()=>{
  const p=demoProject();p.quests=[];assert.ok(validateProject(p).some(i=>i.message.includes('задание')));await assert.rejects(()=>encodePack(p));
  const q=demoProject();q.npcs[0].dialogue.nodes[1].id=q.npcs[0].id;assert.ok(validateProject(q).some(i=>i.message.includes('Повторяется ID')));
});
test('quest chains cannot cycle',()=>{
  const p=demoProject(),a=p.quests[0],b=makeQuest(p.npcs[0].id);p.quests.push(b);a.nextQuestId=b.id;b.nextQuestId=a.id;assert.ok(validateProject(p).some(i=>i.message.includes('Цикл')));
});
test('dialogue preview changes only simulated state and branches correctly',()=>{
  const p=demoProject(),g=p.npcs[0].dialogue,q=p.quests[0],action=g.nodes.find(n=>n.kind==='action'&&n.data.params.action==='startQuest');
  const state={health:8,active:[],finished:[]};const result=dialogueStep(g,action.id,state);assert.deepEqual(state.active,[]);assert.deepEqual(result.state.active,[q.id]);
  const condition=makeNode('dialogue','condition');condition.data.params={test:'questActive',questId:q.id};g.nodes.push(condition);g.edges.push({id:'yes-edge',source:condition.id,target:action.id,port:'yes'});assert.deepEqual(dialogueStep(g,condition.id,result.state).next,[action.id]);assert.deepEqual(dialogueStep(g,condition.id,state).next,[]);
});
test('unsupported archives and unrelated JSON are not silently accepted',async()=>{
  const z=new JSZip();z.file('project.json','{}');const bytes=await z.generateAsync({type:'uint8array'});await assert.rejects(()=>decodePack(bytes),/Ожидаются/);
  await assert.rejects(()=>decodePack(new Uint8Array([1,2,3])));
  assert.throws(()=>parseProject({foo:'bar'}));
});
test('extra package entries are rejected without extracting files',async()=>{
  const z=await JSZip.loadAsync(await encodePack(demoProject()));z.file('extra.js','throw new Error()');
  const bytes=await z.generateAsync({type:'uint8array'});await assert.rejects(()=>decodePack(bytes),/Ожидаются/);
});
test('incomplete drafts can be saved but cannot be exported',async()=>{
  const p=demoProject();p.name='';p.npcs[0].stats.health=0;assert.deepEqual(parseProject(JSON.stringify(p)),p);await assert.rejects(()=>encodePack(p));
});
test('a starting condition selects an entirely different branch after quest completion',async()=>{
  const p=demoProject(),npc=p.npcs[0],q=p.quests[0],g=npc.dialogue;
  const condition=makeNode('dialogue','condition');condition.data.params={test:'questFinished',questId:q.id};
  const after=makeNode('dialogue','npc');after.data.text='Спасибо за яблоки! Теперь у меня другая просьба.';
  const previousStart=g.startNodeId;g.startNodeId=condition.id;g.nodes.push(condition,after);
  g.edges.push({id:'branch-finished',source:condition.id,target:after.id,port:'yes'},{id:'branch-unfinished',source:condition.id,target:previousStart,port:'no'});
  assert.deepEqual(validateProject(p).filter(i=>i.severity==='error'),[]);
  for(const state of [{health:20,active:[],finished:[]},{health:20,active:[q.id],finished:[]}]){
    assert.deepEqual(dialogueStep(g,g.startNodeId,state).next,[previousStart]);
  }
  const completed={health:20,active:[],finished:[q.id]};
  assert.deepEqual(dialogueStep(g,g.startNodeId,completed).next,[after.id]);
  const restored=await decodePack(await encodePack(p));
  assert.equal(restored.npcs[0].dialogue.startNodeId,condition.id);
  assert.deepEqual(dialogueStep(restored.npcs[0].dialogue,condition.id,completed).next,[after.id]);
  g.startNodeId=g.nodes.find(n=>n.kind==='player').id;
  assert.ok(validateProject(p).some(i=>i.message.includes('стартовую')));
});

test('a quest can be finished only when its objective is met, like in the game',()=>{
  const p=demoProject(),q=p.quests[0],g=p.npcs[0].dialogue;
  const ready=makeNode('dialogue','condition');ready.data.params={test:'questReady',questId:q.id};
  const finish=makeNode('dialogue','action');finish.data.params={action:'finishQuest',questId:q.id};g.nodes.push(ready,finish);
  g.edges.push({id:'ready-yes',source:ready.id,target:finish.id,port:'yes'});
  assert.equal(validateProject(p).filter(i=>i.severity==='error').length,0);
  const taken={health:20,active:[q.id],finished:[],ready:[]};
  assert.deepEqual(dialogueStep(g,ready.id,taken).next,[]);
  const early=dialogueStep(g,finish.id,taken);assert.equal(early.note,'notReady');assert.deepEqual(early.state.finished,[]);
  const done={...taken,ready:[q.id]};
  assert.deepEqual(dialogueStep(g,ready.id,done).next,[finish.id]);
  const after=dialogueStep(g,finish.id,done).state;assert.deepEqual(after.finished,[q.id]);assert.deepEqual(after.active,[]);
});

test('player flags remember choices and are validated',()=>{
  const p=demoProject(),g=p.npcs[0].dialogue;
  const set=makeNode('dialogue','action');set.data.params={action:'setFlag',flag:'обещал'};
  const check=makeNode('dialogue','condition');check.data.params={test:'flagSet',flag:'обещал'};
  const clear=makeNode('dialogue','action');clear.data.params={action:'clearFlag',flag:'обещал'};
  g.nodes.push(set,check,clear);g.edges.push({id:'f1',source:check.id,target:clear.id,port:'yes'});
  assert.deepEqual(projectFlags(p),['обещал']);
  const empty={health:20,active:[],finished:[]};
  assert.deepEqual(dialogueStep(g,check.id,empty).next,[]);
  const marked=dialogueStep(g,set.id,empty).state;assert.deepEqual(marked.flags,['обещал']);
  assert.deepEqual(dialogueStep(g,check.id,marked).next,[clear.id]);
  assert.deepEqual(dialogueStep(g,clear.id,marked).state.flags,[]);
  set.data.params.flag='';
  assert.ok(validateProject(p).some(i=>i.severity==='error'&&i.message.includes('отметки')));
});

test('projects saved before character features open with defaults',()=>{
  const p=demoProject(),npc=p.npcs[0];
  for(const key of ['equipment','life','movement','sounds','trade'])delete npc[key];delete npc.appearance.model;delete npc.appearance.slim;
  const parsed=parseProject(JSON.parse(JSON.stringify(p)));
  assert.equal(parsed.npcs[0].appearance.model,'player');
  assert.deepEqual(parsed.npcs[0].life,{invulnerable:true,respawn:true,respawnDelay:30});
  assert.deepEqual(parsed.npcs[0].trade.offers,[]);
  assert.deepEqual(validateProject(p),[]);
});

test('character card and new actions are validated',()=>{
  const p=demoProject(),npc=p.npcs[0],g=npc.dialogue;
  npc.equipment.head='железный шлем';npc.trade.offers[0].sell.count=0;npc.movement.radius=500;
  const trade=makeNode('dialogue','action');trade.data.params={action:'giveItem',item:'minecraft:diamond',count:0};g.nodes.push(trade);
  const msgs=validateProject(p).filter(i=>i.severity==='error').map(i=>i.message).join('\n');
  for(const part of ['снаряжение «Голова»','товар 1: количество','радиус прогулки','Сколько штук'])assert.ok(msgs.includes(part),part);
  npc.trade.offers=[];trade.data.params={action:'openTrade'};
  assert.ok(validateProject(p).some(i=>i.message.includes('нет товаров')));
});

test('preview asks the tester about conditions it cannot know',()=>{
  const p=demoProject(),g=p.npcs[0].dialogue;
  const has=makeNode('dialogue','condition');has.data.params={test:'hasItem',item:'minecraft:apple',count:3};g.nodes.push(has);
  const yes=g.nodes[1];g.edges.push({id:'h1',source:has.id,target:yes.id,port:'yes'});
  assert.deepEqual(dialogueStep(g,has.id,{health:20,active:[],finished:[]}).next,[]);
  assert.deepEqual(dialogueStep(g,has.id,{health:20,active:[],finished:[],answers:{[has.id]:true}}).next,[yes.id]);
});

test('talk and visit objectives need a character or a point, not a typed id',()=>{
  const p=demoProject(),q=p.quests[0];
  q.objective={kind:'talk',target:'',count:10,area:{x:0,y:64,z:0,radius:5}};
  assert.ok(validateProject(p).some(i=>i.message.includes('выберите, с кем поговорить')));
  q.objective.target=p.npcs[0].id;assert.deepEqual(validateProject(p),[]);         // count is ignored for talk
  q.objective={kind:'visit',target:'',count:1,area:{x:120,y:70,z:-40,radius:0}};
  assert.ok(validateProject(p).some(i=>i.message.includes('радиус')));
  q.objective.area.radius=6;assert.deepEqual(validateProject(p),[]);
  const old=JSON.parse(JSON.stringify(p));delete old.quests[0].objective.area;
  assert.deepEqual(parseProject(old).quests[0].objective.area,{x:0,y:64,z:0,radius:5});
});

test('answers can be shown only when a condition holds',()=>{
  const p=demoProject(),g=p.npcs[0].dialogue,q=p.quests[0];
  const answer=g.nodes.find(n=>n.kind==='player');
  answer.data.params={when:'questFinished',questId:q.id};
  assert.deepEqual(validateProject(p),[]);
  assert.equal(answerVisible(answer,{health:20,active:[],finished:[]}),false);
  assert.equal(answerVisible(answer,{health:20,active:[],finished:[q.id]}),true);
  answer.data.params.invert=true;
  assert.equal(answerVisible(answer,{health:20,active:[],finished:[q.id]}),false);
  answer.data.params={when:'hasItem',item:'minecraft:apple',count:2};                  // answered by the tester
  assert.equal(answerVisible(answer,{health:20,active:[],finished:[],answers:{[answer.id]:true}}),true);
  answer.data.params={when:'questActive',questId:''};
  assert.ok(validateProject(p).some(i=>i.message.includes('В условии ответа')));
});

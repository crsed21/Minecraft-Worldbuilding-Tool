import test from 'node:test';
import assert from 'node:assert/strict';
import {demoProject,makeNode,parseProject,validateProject,DEFAULT_SKILLS} from '../shared/project.mjs';
import {dialogueStep,answerOptions,conditionSet,checkChance,passiveFails} from '../shared/dialogue.mjs';

const base={health:20,active:[],finished:[],ready:[],flags:[],vars:{},seen:[],skills:{persuasion:3,perception:1},points:0};

test('projects get the default set of 10 skills, older ones too',()=>{
  const p=demoProject();
  assert.equal(p.skills.list.map(s=>s.id).join(),'logic,encyclopedia,perception,persuasion,authority,deception,empathy,intuition,occultism,luck');assert.equal(p.skills.startPoints,3);
  assert.ok(p.skills.list.some(s=>s.id==='perception'&&s.name==='Внимательность'));
  const old=JSON.parse(JSON.stringify(p));delete old.skills;delete old.quests[0].reward.skillPoints;
  const parsed=parseProject(old);
  assert.deepEqual(parsed.skills.list.map(s=>s.id),DEFAULT_SKILLS.map(s=>s.id));
  assert.equal(parsed.quests[0].reward.skillPoints,0);
  assert.deepEqual(validateProject(p),[]);
});

test('skill conditions, checks and requirements read the player\'s skills',()=>{
  const c=makeNode('dialogue','condition');c.data.params={test:'skillAtLeast',skill:'persuasion',value:3};
  assert.equal(conditionSet(c,'test',base),true);
  assert.equal(conditionSet(c,'test',{...base,skills:{persuasion:2}}),false);
  const g={startNodeId:null,nodes:[],edges:[]},line=makeNode('dialogue','npc'),ask=makeNode('dialogue','player'),order=makeNode('dialogue','player');
  ask.data.params={check:true,checkSkill:'persuasion',checkSkillPer:10,checkBase:20};
  order.data.params={when:'skillAtLeast',skill:'authority',value:4,locked:true,lockText:'нужен Авторитет 4'};
  g.nodes.push(line,ask,order);g.edges.push({id:'e1',source:line.id,target:ask.id,port:'next'},{id:'e2',source:line.id,target:order.id,port:'next'});
  assert.equal(checkChance(ask,base),50);                                     // 20 + 3 × 10
  const [check,locked]=answerOptions(g,line,base);
  assert.equal(check.chance,50);
  assert.deepEqual(locked.require,{skill:'authority',value:4});assert.equal(locked.locked,'нужен Авторитет 4');
  assert.equal(answerOptions(g,line,{...base,skills:{authority:4}})[1].locked,null);
});

test('passive lines appear only with enough skill',()=>{
  const n=makeNode('dialogue','npc');n.data.params={speaker:'narrator',passiveSkill:'perception',passiveValue:3};
  assert.equal(passiveFails(n,base),true);
  assert.equal(passiveFails(n,{...base,skills:{perception:3}}),false);
  assert.equal(passiveFails(makeNode('dialogue','npc'),base),false);
});

test('actions give skill points and raise skills within their maximum',()=>{
  const g={startNodeId:null,nodes:[],edges:[]},give=makeNode('dialogue','action'),raise=makeNode('dialogue','action');
  give.data.params={action:'giveSkillPoints',count:2};raise.data.params={action:'changeSkill',skill:'persuasion',op:'add',value:20};g.nodes.push(give,raise);
  let s=dialogueStep(g,give.id,base).state;assert.equal(s.points,2);
  s=dialogueStep(g,raise.id,s,{skillMax:()=>10}).state;assert.equal(s.skills.persuasion,10);
});

test('skills and passive lines are validated',()=>{
  const p=demoProject(),g=p.npcs[0].dialogue,line=g.nodes.find(n=>n.data.title==='Знакомство');
  line.data.params.passiveSkill='perception';line.data.params.passiveValue=2;                 // this line has answers
  assert.ok(validateProject(p).some(i=>i.message.includes('Пассивная проверка')));
  delete line.data.params.passiveSkill;
  const c=makeNode('dialogue','condition');c.data.params={test:'skillAtLeast',skill:'flying',value:1};g.nodes.push(c);
  assert.ok(validateProject(p).some(i=>i.message.includes('выберите навык')));
  g.nodes.pop();
  p.skills.list.push({...p.skills.list[0]});p.quests[0].reward.skillPoints=1.5;
  const msgs=validateProject(p).map(i=>i.message).join('\n');
  assert.match(msgs,/повторяется навык/);assert.match(msgs,/Очки навыков в награде/);
});

import test from 'node:test';
import assert from 'node:assert/strict';
import {demoProject,makeNode,makeNpc,validateProject,canConnect,projectVars} from '../shared/project.mjs';
import {dialogueStep,answerOptions,conditionSet,checkChance,lineText,fillText} from '../shared/dialogue.mjs';

const base={health:20,active:[],finished:[],ready:[],flags:[],vars:{},seen:[]};
const edge=(g,a,b,port='next')=>{const e={id:`e_${a.id}_${b.id}_${port}`,source:a.id,target:b.id,port};g.edges.push(e);return e;};
function lineWithAnswers(...answers){
  const g={startNodeId:null,nodes:[],edges:[]},line=makeNode('dialogue','npc');line.data.text='Слушаю';g.nodes.push(line);g.startNodeId=line.id;
  const nodes=answers.map(([text,params])=>{const a=makeNode('dialogue','player');a.data.text=text;a.data.params=params||{};g.nodes.push(a);edge(g,line,a);return a;});
  return {g,line,nodes};
}

test('variables change by actions and are compared by conditions',()=>{
  const g={startNodeId:null,nodes:[],edges:[]};
  const add=makeNode('dialogue','action');add.data.params={action:'setVar',var:'доверие',op:'add',value:2};
  const sub=makeNode('dialogue','action');sub.data.params={action:'setVar',var:'доверие',op:'sub',value:1};
  const check=makeNode('dialogue','condition');check.data.params={test:'varCompare',var:'доверие',cmp:'>=',value:1};
  g.nodes.push(add,sub,check);
  let s=dialogueStep(g,add.id,base).state;assert.equal(s.vars['доверие'],2);
  s=dialogueStep(g,sub.id,s).state;assert.equal(s.vars['доверие'],1);
  assert.equal(conditionSet(check,'test',s),true);
  assert.equal(conditionSet(check,'test',base),false);                     // unknown variable counts as 0
  assert.equal(fillText('Ты помог {var:доверие} раз, {player}',s),'Ты помог 1 раз, Игрок');
});

test('answers remember being chosen, disappear when "once" and show greyed when locked',()=>{
  const {g,line,nodes:[ask,once,locked]}=lineWithAnswers(['Кто ты?',{}],['Дай денег',{once:true}],
    ['Я принёс амулет',{when:'flagSet',flag:'амулет',locked:true,lockText:'нужен амулет'}]);
  let opts=answerOptions(g,line,base);
  assert.deepEqual(opts.map(o=>[o.node.data.text,o.chosen,o.locked]),[['Кто ты?',false,null],['Дай денег',false,null],['Я принёс амулет',false,'нужен амулет']]);
  let s=dialogueStep(g,ask.id,base).state;s=dialogueStep(g,once.id,s).state;   // both chosen once
  opts=answerOptions(g,line,{...s,flags:['амулет']});
  assert.deepEqual(opts.map(o=>[o.node.data.text,o.chosen,o.locked]),[['Кто ты?',true,null],['Я принёс амулет',false,null]]);
});

test('extra conditions join with AND or OR',()=>{
  const c=makeNode('dialogue','condition');c.data.params={test:'flagSet',flag:'a'};c.data.extra=[{test:'flagSet',flag:'b'}];
  assert.equal(conditionSet(c,'test',{...base,flags:['a']}),false);
  assert.equal(conditionSet(c,'test',{...base,flags:['a','b']}),true);
  c.data.params.join='or';
  assert.equal(conditionSet(c,'test',{...base,flags:['b']}),true);
  c.data.extra.push({test:'hasItem',item:'minecraft:apple',count:1});          // tester answers it by key "id#3"
  c.data.params.join='and';
  assert.equal(conditionSet(c,'test',{...base,flags:['a','b'],answers:{[`${c.id}#3`]:true}}),true);
});

test('a skill check rolls its chance and leads to success or failure',()=>{
  const {g,line,nodes:[talk]}=lineWithAnswers(['Отдай ключ',{check:true,checkName:'Убеждение',checkBase:40,checkVar:'харизма',checkPer:10}]);
  const win=makeNode('dialogue','npc'),lose=makeNode('dialogue','npc');g.nodes.push(win,lose);edge(g,talk,win,'yes');edge(g,talk,lose,'no');
  assert.equal(checkChance(talk,{...base,vars:{харизма:3}}),70);
  assert.equal(checkChance(talk,{...base,vars:{харизма:20}}),95);             // never certain
  assert.equal(answerOptions(g,line,base)[0].chance,40);
  assert.deepEqual(dialogueStep(g,talk.id,base,{checkMode:'success'}).next,[win.id]);
  assert.deepEqual(dialogueStep(g,talk.id,base,{checkMode:'fail'}).next,[lose.id]);
  assert.equal(canConnect(g,'dialogue',talk.id,win.id,'next'),'У проверки два выхода: «успех» и «провал»');
});

test('a line picks one of its variants',()=>{
  const n=makeNode('dialogue','npc');n.data.text='Привет';n.data.variants=['Здравствуй','  ','Доброго дня'];
  assert.equal(lineText(n,()=>0),'Привет');
  assert.equal(lineText(n,()=>0.5),'Здравствуй');
  assert.equal(lineText(n,()=>0.99),'Доброго дня');                         // empty variants are skipped
});

test('a jump continues in another character\'s dialogue and keeps the target reachable',()=>{
  const p=demoProject(),elias=p.npcs[0],shop=makeNpc('Лавочник');p.npcs.push(shop);
  const shared=shop.dialogue.nodes[0];shared.data.text='Что желаете купить?';
  const jump=makeNode('dialogue','jump');jump.data.params={npc:shop.id,node:shared.id};elias.dialogue.nodes.push(jump);
  const ask=elias.dialogue.nodes.find(n=>n.data.title==='Небольшая просьба'),reply=makeNode('dialogue','player');reply.data.text='Покажи товары';
  elias.dialogue.nodes.push(reply);edge(elias.dialogue,ask,reply);edge(elias.dialogue,reply,jump);
  const r=dialogueStep(elias.dialogue,jump.id,base,{graphOf:id=>p.npcs.find(n=>n.id===id).dialogue});
  assert.deepEqual(r.next,[shared.id]);assert.equal(r.graph,shop.dialogue);
  assert.deepEqual(validateProject(p).filter(i=>i.severity==='error'),[]);
  assert.ok(canConnect(elias.dialogue,'dialogue',jump.id,ask.id,'next'));     // a jump has no exit
  jump.data.params.node='nowhere';
  assert.ok(validateProject(p).some(i=>i.message.includes('Переход')));
});

test('notes and frames stay out of the game logic',()=>{
  const p=demoProject(),g=p.npcs[0].dialogue,note=makeNode('dialogue','note'),frame=makeNode('dialogue','frame');
  g.nodes.push(note,frame);
  assert.deepEqual(validateProject(p),[]);                                     // no "unreachable" warnings
  assert.equal(canConnect(g,'dialogue',g.nodes[0].id,note.id,'next'),'Заметки и рамки не соединяются');
});

test('variables used in a project are listed for the editor',()=>{
  const p=demoProject(),g=p.npcs[0].dialogue,a=makeNode('dialogue','action'),c=makeNode('dialogue','condition');
  a.data.params={action:'setVar',var:'страх',op:'add',value:1};c.data.params={test:'flagSet',flag:'x'};c.data.extra=[{test:'varCompare',var:'доверие',cmp:'>=',value:2}];
  g.nodes.push(a,c);
  assert.deepEqual(projectVars(p),['доверие','страх']);
});

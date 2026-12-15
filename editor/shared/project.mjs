import { z } from 'zod';
import JSZip from 'jszip';
import {CONDITIONS,ACTIONS,EVENTS,FIELDS,fieldError,optionalId,isId,isVarName,SLOTS} from './catalog.mjs';
import {defaultSkillSet} from './skills.mjs';
export {DEFAULT_SKILLS,defaultSkillSet,skillLevel,skillName} from './skills.mjs';

const id=z.string().min(1).max(120);
const text=z.string().max(50000);
const position=z.strictObject({x:z.number().finite(),y:z.number().finite()});
const params=z.record(z.string().max(100),z.union([z.string().max(50000),z.number().finite(),z.boolean()]));
// variants: other texts of an NPC line (one is picked at random); extra: more conditions joined by params.join (and/or).
const node=z.strictObject({id,kind:z.string().max(60),position,data:z.strictObject({title:z.string().max(200),text,params,
  variants:z.array(text).max(20).optional(),extra:z.array(params).max(10).optional()})});
const edge=z.strictObject({id,source:id,target:id,port:z.enum(['next','yes','no'])});
// resume: the NPC continues an interrupted conversation from the line where it stopped.
const graph=z.strictObject({startNodeId:id.nullable(),nodes:z.array(node).max(500),edges:z.array(edge).max(2000),resume:z.boolean().optional()});
const itemRef=z.string().max(200);
const stack=z.strictObject({item:itemRef,count:z.number().finite()});
const offer=z.strictObject({id,buy:stack,buy2:stack,sell:stack,stock:z.number().finite()});
const defaultEquipment=()=>Object.fromEntries(SLOTS.map(([slot])=>[slot,'']));
const defaultLife=()=>({invulnerable:true,respawn:true,respawnDelay:30});
const defaultMovement=()=>({mode:'stand',radius:8,frozen:false,collision:'pushable'});
const defaultSounds=()=>({ambient:'',interval:20,hurt:'',death:'',talk:'',voice:''});
const defaultTrade=()=>({restockMinutes:20,offers:[]});
export const makeOffer=()=>({id:uid('offer'),buy:{item:'minecraft:emerald',count:1},buy2:{item:'',count:1},sell:{item:'minecraft:bread',count:4},stock:12});
export const ProjectSchema=z.strictObject({
  format:z.literal('npc-studio'),version:z.literal(1),id,name:z.string().max(200),
  npcs:z.array(z.strictObject({id,name:z.string().max(200),role:z.string().max(200),
    appearance:z.strictObject({skin:z.string().max(500),accent:z.string().regex(/^#[0-9a-fA-F]{6}$/),
      model:z.string().max(100).default('player'),slim:z.boolean().default(false),
      // invisible: no body, gear or shadow, still clickable; hideName: no name tag (creative players still see it).
      invisible:z.boolean().default(false),hideName:z.boolean().default(false)}),
    stats:z.strictObject({health:z.number().finite(),speed:z.number().finite()}),
    // Fields added after version 1 have defaults, so older projects open unchanged.
    equipment:z.strictObject(Object.fromEntries(SLOTS.map(([slot])=>[slot,itemRef.default('')]))).default(defaultEquipment),
    life:z.strictObject({invulnerable:z.boolean().default(true),respawn:z.boolean().default(true),respawnDelay:z.number().finite().default(30)}).default(defaultLife),
    movement:z.strictObject({mode:z.enum(['stand','wander','patrol']).default('stand'),radius:z.number().finite().default(8),frozen:z.boolean().default(false),collision:z.enum(['pushable','solid','ghost']).default('pushable')}).default(defaultMovement),
    sounds:z.strictObject({ambient:itemRef.default(''),interval:z.number().finite().default(20),hurt:itemRef.default(''),death:itemRef.default(''),talk:itemRef.default(''),voice:itemRef.default('')}).default(defaultSounds),
    trade:z.strictObject({restockMinutes:z.number().finite().default(20),offers:z.array(offer).max(50).default([])}).default(defaultTrade),
    dialogue:graph,behavior:graph})).min(1).max(200),
  quests:z.array(z.strictObject({id,type:z.enum(['main','side']).default('side'),title:z.string().max(200),description:text,
    npcId:id,objective:z.strictObject({kind:z.enum(['collect','talk','kill','visit']),target:z.string().max(500),count:z.number().finite(),
      area:z.strictObject({x:z.number().finite(),y:z.number().finite(),z:z.number().finite(),radius:z.number().finite()}).default(()=>({x:0,y:64,z:0,radius:5}))}),
    reward:z.strictObject({item:z.string().max(200),count:z.number().finite(),xp:z.number().finite(),skillPoints:z.number().finite().default(0)}),
    nextQuestId:id.nullable(),position})).max(500),
  // Character skills the player levels up with points from quests and dialogue events.
  skills:z.strictObject({startPoints:z.number().finite(),list:z.array(z.strictObject({id,name:z.string().max(60),group:z.string().max(60),
    description:z.string().max(500),start:z.number().finite(),max:z.number().finite()})).max(60)}).default(defaultSkillSet)
});
export const uid=(prefix='id')=>`${prefix}_${globalThis.crypto.randomUUID()}`;
export const emptyGraph=()=>({startNodeId:null,nodes:[],edges:[]});
/** Notes and frames only help in the editor; the game ignores them. */
export const EDITOR_ONLY={
  note:{label:'Заметка',color:'#d8c35a',icon:'note',text:'Заметка для себя'},
  frame:{label:'Рамка',color:'#5d6f88',icon:'frame',text:'',params:{width:720,height:440}}
};
export const isEditorOnly=n=>n?.kind==='note'||n?.kind==='frame';
export const DIALOGUE={
  npc:{label:'Реплика NPC',color:'#6e9fff',icon:'message',text:'Что привело тебя сюда?'},
  player:{label:'Ответ игрока',color:'#74ce98',icon:'reply',text:'Расскажи подробнее.'},
  condition:{label:'Условие',color:'#e7b469',icon:'branch',text:'',params:{test:'questFinished',questId:''}},
  action:{label:'Действие',color:'#b395ef',icon:'bolt',text:'',params:{action:'startQuest',questId:''}},
  end:{label:'Конец диалога',color:'#a5adb9',icon:'end',text:''},
  jump:{label:'Переход',color:'#7fc8c8',icon:'jump',text:'',params:{npc:'',node:''}},
  ...EDITOR_ONLY
};
export const BEHAVIOR={
  event:{label:'Событие',color:'#b395ef',text:'',params:{event:'interact'}},
  condition:{label:'Условие',color:'#e7b469',text:'',params:{test:'healthBelow',value:10}},
  action:{label:'Действие',color:'#6e9fff',text:'Привет, путник!',params:{action:'say'}},
  delay:{label:'Задержка',color:'#74ce98',text:'',params:{ticks:20}},
  ...EDITOR_ONLY
};
export function makeNode(mode,kind,pos={x:100,y:100}){
  const def=(mode==='dialogue'?DIALOGUE:BEHAVIOR)[kind];if(!def)throw Error('Неизвестный тип узла');
  return {id:uid('node'),kind,position:pos,data:{title:def.label,text:def.text,params:{...def.params}}};
}
export function makeNpc(name='Новый персонаж'){
  const first=makeNode('dialogue','npc',{x:70,y:140});
  return {id:uid('npc'),name,role:'Житель',appearance:{skin:'minecraft:player/steve',accent:'#6e9fff',model:'player',slim:false,invisible:false,hideName:false},stats:{health:20,speed:0.25},
    equipment:defaultEquipment(),life:defaultLife(),movement:defaultMovement(),sounds:defaultSounds(),trade:defaultTrade(),
    dialogue:{startNodeId:first.id,nodes:[first],edges:[]},behavior:emptyGraph()};
}
export function makeQuest(npcId){return {id:uid('quest'),title:'Новое задание',type:'side',description:'Опиши историю и цель задания.',npcId,objective:{kind:'collect',target:'minecraft:apple',count:10,area:{x:0,y:64,z:0,radius:5}},reward:{item:'minecraft:emerald',count:3,xp:25,skillPoints:0},nextQuestId:null,position:{x:100,y:100}};}
export function createProject(){return {format:'npc-studio',version:1,id:uid('project'),name:'Новая история',npcs:[makeNpc()],quests:[],skills:defaultSkillSet()};}
export function demoProject(){
  const p=createProject();p.name='Истории Тихой долины';const npc=p.npcs[0];npc.name='Элиас';npc.role='Торговец • Тихая долина';npc.appearance.accent='#d6aa69';
  const q=makeQuest(npc.id);q.title='Яблоки для Элиаса';q.description='Принеси торговцу 10 яблок для деревенской ярмарки.';p.quests.push(q);
  const a=makeNode('dialogue','npc',{x:40,y:180});a.data.title='Знакомство';a.data.text='Добро пожаловать в Тихую долину! Ищешь работу или просто заглянул поболтать?';
  const b=makeNode('dialogue','player',{x:385,y:70});b.data.text='Есть для меня работа?';
  const c=makeNode('dialogue','player',{x:385,y:315});c.data.text='Я просто осматриваюсь.';
  const d=makeNode('dialogue','npc',{x:730,y:45});d.data.title='Небольшая просьба';d.data.text='Для ярмарки мне нужны десять яблок. Поможешь? За это получишь три изумруда.';
  const e=makeNode('dialogue','player',{x:1075,y:45});e.data.text='Договорились!';
  const f=makeNode('dialogue','action',{x:1420,y:45});f.data.title='Выдать задание';f.data.params.questId=q.id;
  const g=makeNode('dialogue','npc',{x:730,y:315});g.data.title='До встречи';g.data.text='Тогда располагайся. В нашей деревне всегда рады гостям.';
  const h=makeNode('dialogue','end',{x:1765,y:170});
  const link=(s,t)=>({id:uid('edge'),source:s.id,target:t.id,port:'next'});
  // Returning visitors: hand in the apples, check progress, or hear thanks after the quest is done.
  const cond=(test,x,y)=>{const n=makeNode('dialogue','condition',{x,y});n.data.params={test,questId:q.id};return n;};
  const ready=cond('questReady',-1090,180),active=cond('questActive',-740,300),done=cond('questFinished',-390,420);
  ready.data.title='Яблоки собраны?';active.data.title='Задание взято?';done.data.title='Задание сдано?';
  const thanks=makeNode('dialogue','npc',{x:-740,y:-120});thanks.data.title='Сдача задания';thanks.data.text='Вот это яблоки! Ярмарка спасена. Держи обещанные изумруды.';
  const give=makeNode('dialogue','player',{x:-390,y:-120});give.data.text='Пожалуйста, вот они.';
  const finish=makeNode('dialogue','action',{x:-40,y:-120});finish.data.title='Завершить задание';finish.data.params={action:'finishQuest',questId:q.id};
  const wait=makeNode('dialogue','npc',{x:-390,y:150});wait.data.title='Как успехи?';wait.data.text='Как успехи с яблоками? Мне нужно десять штук.';
  const after=makeNode('dialogue','npc',{x:-40,y:560});after.data.title='Благодарность';after.data.text='Спасибо ещё раз! Ярмарка удалась на славу.';
  const port=(s,t,port)=>({id:uid('edge'),source:s.id,target:t.id,port});
  npc.dialogue={startNodeId:ready.id,nodes:[ready,active,done,thanks,give,finish,wait,after,a,b,c,d,e,f,g,h],edges:[
    port(ready,thanks,'yes'),port(ready,active,'no'),port(active,wait,'yes'),port(active,done,'no'),port(done,after,'yes'),port(done,a,'no'),
    link(thanks,give),link(give,finish),link(finish,h),link(wait,h),link(after,h),
    link(a,b),link(a,c),link(b,d),link(c,g),link(d,e),link(e,f),link(f,h),link(g,h)]};
  const ev=makeNode('behavior','event',{x:70,y:150});const act=makeNode('behavior','action',{x:420,y:150});act.data.params={action:'openDialogue'};act.data.text='';
  npc.behavior={startNodeId:ev.id,nodes:[ev,act],edges:[link(ev,act)]};
  npc.trade.offers=[{...makeOffer(),buy:{item:'minecraft:emerald',count:1},sell:{item:'minecraft:apple',count:6},stock:16},
    {...makeOffer(),buy:{item:'minecraft:emerald',count:3},sell:{item:'minecraft:golden_apple',count:1},stock:3},
    {...makeOffer(),buy:{item:'minecraft:wheat',count:20},sell:{item:'minecraft:emerald',count:1},stock:10}];
  return p;
}
export function canConnect(g,mode,source,target,port='next'){
  const a=g.nodes.find(n=>n.id===source),b=g.nodes.find(n=>n.id===target);
  if(!a||!b)return 'Узел не найден';
  if(isEditorOnly(a)||isEditorOnly(b))return 'Заметки и рамки не соединяются';
  if(a.kind==='jump')return 'Переход сам ведёт в другое место — у него нет выхода';
  if(a.kind==='end'||b.kind==='event')return 'У этих узлов нет подходящего соединения';
  const branching=a.kind==='condition'||a.kind==='player'&&a.data.params.check;
  if(branching&&!['yes','no'].includes(port))return a.kind==='player'?'У проверки два выхода: «успех» и «провал»':'Выберите выход «да» или «нет»';
  if(!branching&&port!=='next')return 'Неверный выход';
  if(mode==='dialogue'&&b.kind==='player'&&a.kind!=='npc')return 'Ответ игрока должен следовать за репликой NPC';
  if(g.edges.some(e=>e.source===source&&e.target===target&&e.port===port))return 'Такая связь уже существует';
  if(!(mode==='dialogue'&&a.kind==='npc')&&g.edges.some(e=>e.source===source&&e.port===port))return 'Сначала удалите существующую связь этого выхода';
  if(mode==='behavior'){
    const visited=new Set(),queue=[target];while(queue.length){const at=queue.pop();if(at===source)return 'Циклы поведения пока не поддерживаются';if(visited.has(at))continue;visited.add(at);queue.push(...g.edges.filter(e=>e.source===at).map(e=>e.target));}
  }return null;
}
export function validateProject(input){
  const parsed=ProjectSchema.safeParse(input);
  if(!parsed.success)return parsed.error.issues.slice(0,30).map(i=>({severity:'error',message:`${i.path.join('.')}: ${i.message}`}));
  const p=parsed.data,issues=[],allIds=new Set(),questIds=new Set(p.quests.map(q=>q.id)),npcIds=new Set(p.npcs.map(n=>n.id));
  const skillIds=new Set(p.skills.list.map(s=>s.id));
  const nodeIds=new Set(p.npcs.flatMap(n=>n.dialogue.nodes.filter(x=>['npc','player'].includes(x.kind)).map(x=>x.id)));
  // Blocks that are entered by a «Переход» count as reachable in their own graph.
  const jumpTargets=new Set(p.npcs.flatMap(n=>n.dialogue.nodes.filter(x=>x.kind==='jump').map(x=>x.data.params.node)));
  const add=(severity,message,npcId,tab,nodeId)=>issues.push({severity,message,npcId,tab,nodeId});
  validateSkills(p.skills,m=>add('error',m,null,'skills'));
  const checkId=(id)=>{if(allIds.has(id))add('error',`Повторяется ID: ${id}`);allIds.add(id);};checkId(p.id);
  if(!p.name.trim())add('error','Введите название проекта');
  for(const npc of p.npcs){checkId(npc.id);
    if(!npc.name.trim())add('error','Введите имя персонажа',npc.id,'character');
    if(npc.stats.health<1||npc.stats.health>100000)add('error','Здоровье NPC: от 1 до 100000',npc.id,'character');
    if(npc.stats.speed<0||npc.stats.speed>10)add('error','Скорость NPC: от 0 до 10',npc.id,'character');
    validateCharacter(npc,(m)=>add('error',`${npc.name}: ${m}`,npc.id,'character'));
    for(const mode of ['dialogue','behavior']){
      const g=npc[mode],nodes=new Map(g.nodes.map(n=>[n.id,n]));
      if(mode==='dialogue'&&(!g.startNodeId||!nodes.has(g.startNodeId)||!['npc','condition'].includes(nodes.get(g.startNodeId).kind)))add('error',`${npc.name}: выберите стартовую реплику NPC или условие`,npc.id,mode);
      if(mode==='behavior'&&g.nodes.length&&!g.nodes.some(n=>n.kind==='event'))add('error',`${npc.name}: нет события, запускающего поведение`,npc.id,mode);
      for(const n of g.nodes){checkId(n.id);const defs=mode==='dialogue'?DIALOGUE:BEHAVIOR;const params=n.data.params;
        const error=m=>add('error',m,npc.id,mode,n.id);
        if(!defs[n.kind]){error(`Неизвестный блок: ${n.kind}`);continue;}
        if(isEditorOnly(n))continue;
        const conds=(where,primary)=>{for(const c of [primary,...(n.data.extra||[])]){const def=CONDITIONS[c.test];if(!def){error(`${where}: неизвестное условие`);continue;}for(const fld of def.fields){const m=fieldError(fld,c[FIELDS[fld].key],{questIds,nodeIds,skillIds,where});if(m)error(m);}}};
        if(n.kind==='player'&&params.when)conds('В условии ответа',{...params,test:params.when});
        if(n.kind==='player'&&params.check){
          if(!(Number.isFinite(params.checkBase)&&params.checkBase>=1&&params.checkBase<=99))error('Проверка: базовый шанс от 1 до 99 %');
          if(params.checkVar&&!isVarName(params.checkVar))error('Проверка: название переменной до 40 символов');
          if(params.checkSkill&&!skillIds.has(params.checkSkill))error('Проверка: выбранный навык не найден');
          for(const port of ['yes','no'])if(!g.edges.some(e=>e.source===n.id&&e.port===port))add('warning',`У проверки не подключён выход «${port==='yes'?'успех':'провал'}»`,npc.id,mode,n.id);}
        if(n.kind==='npc'){
          if(params.speaker&&params.speaker!=='narrator'&&!npcIds.has(params.speaker))error('Реплика: выбранный говорящий персонаж не найден');
          if(params.sound&&!isId(params.sound))error('Реплика: звук в виде minecraft:entity.villager.ambient');
          if(params.passiveSkill){
            if(!skillIds.has(params.passiveSkill))error('Пассивная проверка: выберите навык');
            if(g.edges.some(e=>e.source===n.id&&nodes.get(e.target)?.kind==='player'))error('Пассивная проверка: у такой реплики не может быть ответов игрока — только переход дальше');}}
        if(n.kind==='jump'){
          const target=params.npc?p.npcs.find(x=>x.id===params.npc):npc,to=target?.dialogue.nodes.find(x=>x.id===params.node);
          if(!target)error('Переход: персонаж не найден');
          else if(!to||!['npc','condition'].includes(to.kind))error('Переход: выберите реплику или условие, куда перейти');}
        if(['npc','player'].includes(n.kind)&&!n.data.text.trim()&&!(n.data.variants||[]).some(v=>v.trim()))error('Заполните текст реплики');
        if(n.kind==='condition'){
          conds('В условии',params);
          for(const port of ['yes','no'])if(!g.edges.some(e=>e.source===n.id&&e.port===port))add('warning',`У условия не подключён выход «${port==='yes'?'да':'нет'}»`,npc.id,mode,n.id);
        }
        if(n.kind==='action'){
          const def=ACTIONS[params.action];
          if(!def)error('Неизвестное действие');
          else for(const f of def.fields){const m=fieldError(f,params[FIELDS[f].key],{questIds,nodeIds,skillIds,where:'В действии'});if(m)error(m);}
          if(params.action==='openTrade'&&!npc.trade.offers.length)error('У персонажа нет товаров: добавьте их в карточке персонажа');
          if(params.action==='say'&&!n.data.text.trim())error('Заполните текст действия');
          if(mode==='dialogue'&&params.action==='openDialogue')error('Открытие диалога доступно только в поведении');
        }
        if(n.kind==='event'&&!EVENTS[params.event])error('Неизвестное событие');
        if(n.kind==='delay'&&!(Number.isInteger(params.ticks)&&params.ticks>=1&&params.ticks<=72000))error('Задержка: от 1 до 72000 тиков');
        if(mode==='dialogue'&&n.kind==='npc'){
          const out=g.edges.filter(e=>e.source===n.id);const replies=out.filter(e=>nodes.get(e.target)?.kind==='player');
          if(replies.length&&replies.length!==out.length)error('У реплики должны быть либо ответы игрока, либо один автоматический переход');
          if(!replies.length&&out.length>1)error('У реплики может быть один автоматический переход');
        }
      }
      const checked={...g,edges:[]};
      for(const e of g.edges){checkId(e.id);const error=canConnect(checked,mode,e.source,e.target,e.port);if(error)add('error',error,npc.id,mode,e.source);checked.edges.push(e);}
      const reachable=new Set(),queue=mode==='dialogue'?[g.startNodeId,...g.nodes.filter(n=>jumpTargets.has(n.id)).map(n=>n.id)]:g.nodes.filter(n=>n.kind==='event').map(n=>n.id);
      while(queue.length){const id=queue.pop();if(!id||reachable.has(id))continue;reachable.add(id);queue.push(...g.edges.filter(e=>e.source===id).map(e=>e.target));}
      for(const n of g.nodes)if(!reachable.has(n.id)&&!isEditorOnly(n))add('warning',`Блок «${n.data.title}» недостижим`,npc.id,mode,n.id);
    }
  }
  for(const q of p.quests){checkId(q.id);if(!npcIds.has(q.npcId))add('error',`У задания «${q.title}» отсутствует NPC`,null,'quests',q.id);
    if(!q.title.trim())add('error','Введите название задания',null,'quests',q.id);
    const counted=['collect','kill'].includes(q.objective.kind);
    if(counted&&(!Number.isInteger(q.objective.count)||q.objective.count<1||q.objective.count>100000))add('error','Количество цели: целое число от 1 до 100000',null,'quests',q.id);
    if(q.objective.kind==='visit'){const a=q.objective.area;if(!(a.radius>=1&&a.radius<=256))add('error',`Задание «${q.title}»: радиус точки от 1 до 256 блоков`,null,'quests',q.id);if(!(a.y>=-64&&a.y<=320))add('error',`Задание «${q.title}»: высота Y от -64 до 320`,null,'quests',q.id);}
    if(!Number.isInteger(q.reward.count)||q.reward.count<0||q.reward.count>6400||!Number.isInteger(q.reward.xp)||q.reward.xp<0||q.reward.xp>100000)add('error','Некорректное количество предметов или опыта в награде',null,'quests',q.id);
    if(q.objective.kind==='talk'&&!npcIds.has(q.objective.target))add('error',`Задание «${q.title}»: выберите, с кем поговорить`,null,'quests',q.id);
    if(counted&&!q.objective.target.trim())add('error',`У задания «${q.title}» не указана цель`,null,'quests',q.id);
    if(!(Number.isInteger(q.reward.skillPoints)&&q.reward.skillPoints>=0&&q.reward.skillPoints<=100))add('error','Очки навыков в награде: от 0 до 100',null,'quests',q.id);
    if(q.reward.count>0&&!q.reward.item.trim())add('error','Укажите предмет награды',null,'quests',q.id);
    if(q.nextQuestId&&!questIds.has(q.nextQuestId))add('error','Следующее задание не найдено',null,'quests',q.id);
    const seen=new Set([q.id]);let next=q.nextQuestId;while(next){if(seen.has(next)){add('error',`Цикл в цепочке «${q.title}»`,null,'quests',q.id);break;}seen.add(next);next=p.quests.find(x=>x.id===next)?.nextQuestId;}
  }return issues;
}
/** Player flags remember choices across NPCs ("what did the player tell Vera?"). */
const flagName=f=>typeof f==='string'&&f.trim().length>0&&f.length<=60;
export function projectVars(p){const vars=new Set();for(const npc of p.npcs)for(const g of [npc.dialogue,npc.behavior])for(const n of g.nodes)for(const c of [n.data.params,...(n.data.extra||[])]){if(typeof c.var==='string'&&c.var.trim()&&(c.test==='varCompare'||c.when==='varCompare'||c.action==='setVar'))vars.add(c.var);if(typeof c.checkVar==='string'&&c.checkVar.trim())vars.add(c.checkVar);}return [...vars].sort();}
export function projectFlags(p){const flags=new Set();for(const npc of p.npcs)for(const g of [npc.dialogue,npc.behavior])for(const n of g.nodes){const f=n.data.params.flag;if((n.data.params.test==='flagSet'||['setFlag','clearFlag'].includes(n.data.params.action))&&typeof f==='string'&&f.trim())flags.add(f);}return [...flags].sort();}
/** Skills tab checks. */
function validateSkills(skills,error){
  if(!(Number.isInteger(skills.startPoints)&&skills.startPoints>=0&&skills.startPoints<=100))error('Навыки: стартовые очки от 0 до 100');
  const ids=new Set();
  for(const s of skills.list){
    if(ids.has(s.id))error(`Навыки: повторяется навык ${s.name}`);ids.add(s.id);
    if(!s.name.trim())error('Навыки: у навыка нет названия');
    if(!(Number.isInteger(s.max)&&s.max>=1&&s.max<=100))error(`Навык «${s.name}»: максимум от 1 до 100`);
    if(!(Number.isInteger(s.start)&&s.start>=0&&s.start<=s.max))error(`Навык «${s.name}»: стартовое значение от 0 до максимума`);
  }
}
/** Character card checks (look, equipment, survival, movement, sounds, trade). */
function validateCharacter(npc,error){
  const a=npc.appearance;
  if(a.model!=='player'&&!isId(a.model))error('модель: выберите из списка или укажите minecraft:название');
  for(const [slot,label] of SLOTS)if(!optionalId(npc.equipment[slot]))error(`снаряжение «${label}»: укажите предмет в виде minecraft:название`);
  if(npc.life.respawn&&!(npc.life.respawnDelay>=1&&npc.life.respawnDelay<=3600))error('возрождение: от 1 до 3600 секунд');
  if(!(npc.movement.radius>=1&&npc.movement.radius<=64))error('радиус прогулки: от 1 до 64 блоков');
  const s=npc.sounds;for(const key of ['ambient','hurt','death','talk'])if(!optionalId(s[key]))error('звуки: укажите звук в виде minecraft:entity.villager.ambient');
  if(!(s.interval>=1&&s.interval<=600))error('интервал фонового звука: от 1 до 600 секунд');
  if(!(npc.trade.restockMinutes>=0&&npc.trade.restockMinutes<=1440))error('пополнение товара: от 0 до 1440 минут');
  npc.trade.offers.forEach((o,i)=>{const n=`товар ${i+1}`;
    if(!isId(o.buy.item)||!isId(o.sell.item))error(`${n}: укажите цену и товар в виде minecraft:название`);
    if(o.buy2.item&&!isId(o.buy2.item))error(`${n}: вторая цена в виде minecraft:название или пусто`);
    for(const st of [o.buy,o.sell,...(o.buy2.item?[o.buy2]:[])])if(!(Number.isInteger(st.count)&&st.count>=1&&st.count<=64))error(`${n}: количество от 1 до 64`);
    if(!(Number.isInteger(o.stock)&&o.stock>=0&&o.stock<=999))error(`${n}: запас от 0 (без ограничений) до 999`);});
}
export function parseProject(value){return ProjectSchema.parse(typeof value==='string'?JSON.parse(value):value);}
export function removeNode(g,id){g.nodes=g.nodes.filter(n=>n.id!==id);g.edges=g.edges.filter(e=>e.source!==id&&e.target!==id);if(g.startNodeId===id)g.startNodeId=null;}
export async function encodePack(project){
  const parsed=parseProject(project),errors=validateProject(parsed).filter(x=>x.severity==='error');if(errors.length)throw Error(`Исправьте ошибки перед экспортом: ${errors[0].message}`);
  const zip=new JSZip();zip.file('manifest.json',JSON.stringify({format:'npcpack',version:1,project:'project.json',editor:'NPC Studio 0.1.0',runtime:'npcstudio-runtime-1'},null,2));zip.file('project.json',JSON.stringify(parsed,null,2));
  return zip.generateAsync({type:'uint8array',compression:'DEFLATE'});
}
export async function decodePack(bytes){
  if(!(bytes instanceof Uint8Array))throw Error('Ожидается содержимое файла');
  if(bytes.length>8*1024*1024)throw Error('Пакет слишком большой (максимум 8 МБ)');
  const zip=await JSZip.loadAsync(bytes);const files=Object.values(zip.files);
  if(files.length!==2||!zip.file('manifest.json')||!zip.file('project.json'))throw Error('Ожидаются manifest.json и project.json');
  // Inspect declared expanded sizes before decompressing untrusted packages.
  for(const file of files)if(file._data?.uncompressedSize>8*1024*1024)throw Error('Распакованные данные слишком велики');
  const manifest=JSON.parse(await readBounded(zip.file('manifest.json')));
  if(manifest.format!=='npcpack'||manifest.version!==1||manifest.project!=='project.json')throw Error('Версия пакета не поддерживается');
  return parseProject(await readBounded(zip.file('project.json')));
}
function readBounded(file){return new Promise((resolve,reject)=>{
  let size=0;const chunks=[],stream=file.internalStream('uint8array');
  stream.on('data',chunk=>{size+=chunk.length;if(size>8*1024*1024){stream.pause();reject(Error('Распакованные данные слишком велики'));return;}chunks.push(chunk);});
  stream.on('error',reject);stream.on('end',()=>{const bytes=new Uint8Array(size);let offset=0;for(const chunk of chunks){bytes.set(chunk,offset);offset+=chunk.length;}resolve(new TextDecoder().decode(bytes));});stream.resume();
});}
export {conditionHolds,conditionSet,answerVisible,answerOptions,checkChance,lineText,fillText,dialogueStep,passiveFails} from './dialogue.mjs';

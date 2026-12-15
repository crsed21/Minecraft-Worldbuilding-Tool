// Dialogue rules for the editor preview. The Minecraft mod implements the same rules in GraphEngine/NpcEffects.
import {CONDITIONS} from './catalog.mjs';

const list=v=>Array.isArray(v)?v:[];

export function compare(a,cmp,b){
  switch(cmp){case '>':return a>b;case '==':return a===b;case '<=':return a<=b;case '<':return a<b;case '!=':return a!==b;default:return a>=b;}
}

/**
 * One condition. Conditions the editor cannot know (items, weather, chance…) are answered by the tester:
 * state.answers[key], where key is the block id (or "id#2" for the second extra condition).
 */
export function conditionHolds(test,p,key,s){
  if(!CONDITIONS[test]?.simulated)return !!s.answers?.[key];
  switch(test){
    case 'flagSet':return list(s.flags).includes(p.flag);
    case 'healthBelow':return s.health<p.value;
    case 'questActive':return list(s.active).includes(p.questId);
    case 'questReady':return list(s.active).includes(p.questId)&&list(s.ready).includes(p.questId);
    case 'questFailed':return list(s.failed).includes(p.questId);
    case 'questFinished':return list(s.finished).includes(p.questId);
    case 'varCompare':return compare(Number(s.vars?.[p.var]??0),p.cmp,Number(p.value));
    case 'seenNode':return list(s.seen).includes(p.node);
    case 'skillAtLeast':return Number(s.skills?.[p.skill]??0)>=Number(p.value);
  }
  return false;
}

/** The main condition of a block plus its extra conditions ("Ещё условия"), joined with И (all) or ИЛИ (any). */
export function conditionSet(node,primaryKey,s){
  const p=node.data.params;
  const results=[conditionHolds(p[primaryKey],p,node.id,s),...list(node.data.extra).map((e,i)=>conditionHolds(e.test,e,`${node.id}#${i+2}`,s))];
  return p.join==='or'?results.some(Boolean):results.every(Boolean);
}

/** A player answer with "show only if" (params.when + extras, optional params.invert). */
export function answerVisible(node,s){
  const p=node.data.params;if(!p.when)return true;
  const ok=conditionSet(node,'when',s);return p.invert?!ok:ok;
}

/** Success chance of a skill check, %: base + skill × % per level + variable × % per point, kept within 5–95. */
export function checkChance(node,s){
  const p=node.data.params;
  const bonus=(p.checkSkill?Number(s.skills?.[p.checkSkill]??0)*Number(p.checkSkillPer??10):0)+(p.checkVar?Number(s.vars?.[p.checkVar]??0)*Number(p.checkPer||0):0);
  return Math.max(5,Math.min(95,Math.round(Number(p.checkBase??50)+bonus)));
}

/**
 * Answers of an NPC line as the player sees them: hidden ones left out, "once" answers gone after use,
 * locked ones shown greyed with a reason, already chosen ones marked.
 */
export function answerOptions(g,line,s){
  const out=[];
  for(const e of g.edges.filter(e=>e.source===line.id)){
    const n=g.nodes.find(x=>x.id===e.target);if(n?.kind!=='player')continue;
    const p=n.data.params,chosen=list(s.seen).includes(n.id);
    if(p.once&&chosen)continue;
    const visible=answerVisible(n,s);
    if(!visible&&!p.locked)continue;
    out.push({node:n,chosen,locked:visible?null:(p.lockText||'недоступно'),chance:p.check?checkChance(n,s):null,
      require:p.when==='skillAtLeast'&&!p.invert?{skill:p.skill,value:p.value}:null});
  }
  return out;
}

/** Passive check: the line is shown only when the player's skill is high enough; otherwise the talk goes past it. */
export function passiveFails(node,s){
  const p=node.data.params;return !!p.passiveSkill&&Number(s.skills?.[p.passiveSkill]??0)<Number(p.passiveValue??1);
}

/** Text shown for a line: the main text or one of its variants, at random. */
export function lineText(node,rnd=Math.random){
  const all=[node.data.text,...list(node.data.variants)].filter(t=>typeof t==='string'&&t.trim());
  return all.length?all[Math.min(all.length-1,Math.floor(rnd()*all.length))]:'';
}

/** Replaces {player}, {npc} and {var:name} for the preview. */
export function fillText(text,s,npcName='NPC'){
  return String(text).replace(/\{player\}/g,'Игрок').replace(/\{npc\}/g,npcName).replace(/\{var:([^}]+)\}/g,(_,name)=>String(s.vars?.[name.trim()]??0));
}

/**
 * One automatic step of the preview from {@code nodeId}. Never changes the project.
 * ctx.graphOf(npcId) resolves jumps into other characters' dialogues; ctx.checkMode is 'success', 'fail' or random.
 */
export function dialogueStep(g,nodeId,state,ctx={}){
  const n=g.nodes.find(n=>n.id===nodeId);if(!n)return {error:'Узел не найден'};
  const s={...state,active:[...list(state.active)],finished:[...list(state.finished)],ready:[...list(state.ready)],flags:[...list(state.flags)],
    vars:{...(state.vars||{})},seen:[...list(state.seen)],skills:{...(state.skills||{})},points:Number(state.points||0)};
  let port='next',note;
  const p=n.data.params;
  if(['npc','player'].includes(n.kind)&&!s.seen.includes(n.id))s.seen.push(n.id);
  if(n.kind==='condition')port=conditionSet(n,'test',s)?'yes':'no';
  if(n.kind==='player'&&p.check){
    const chance=checkChance(n,s),ok=ctx.checkMode==='success'?true:ctx.checkMode==='fail'?false:Math.random()*100<chance;
    port=ok?'yes':'no';note=`check:${ok?'success':'fail'}:${chance}`;
  }
  if(n.kind==='jump'){
    const target=p.npc?ctx.graphOf?.(p.npc):g;
    return {node:n,state:s,next:target&&p.node?[p.node]:[],graph:target||g};
  }
  if(n.kind==='action'){
    if(p.action==='startQuest'&&!s.active.includes(p.questId)&&!s.finished.includes(p.questId)&&!list(s.failed).includes(p.questId))s.active.push(p.questId);
    // Same rule as the game: only an active quest whose objective is met can be finished.
    if(p.action==='finishQuest'){if(s.active.includes(p.questId)&&s.ready.includes(p.questId)){s.active=s.active.filter(id=>id!==p.questId);s.ready=s.ready.filter(id=>id!==p.questId);s.finished.push(p.questId);}else note='notReady';}
    if(['disappearNpc','moveNpc'].includes(p.action))return {node:n,state:s,next:[],note:p.action};
    if(p.action==='failQuest'&&s.active.includes(p.questId)){s.active=s.active.filter(id=>id!==p.questId);s.ready=s.ready.filter(id=>id!==p.questId);s.failed=[...list(s.failed),p.questId];}
    if(p.action==='setHealth')s.health=p.value;
    if(p.action==='setFlag'&&!s.flags.includes(p.flag))s.flags.push(p.flag);
    if(p.action==='clearFlag')s.flags=s.flags.filter(f=>f!==p.flag);
    if(p.action==='giveSkillPoints')s.points+=Number(p.count||0);
    if(p.action==='changeSkill'){const cur=Number(s.skills[p.skill]??0),v=Number(p.value);s.skills[p.skill]=Math.max(0,Math.min(Number(ctx.skillMax?.(p.skill)??100),p.op==='set'?v:p.op==='sub'?cur-v:cur+v));}
    if(p.action==='setVar'){const cur=Number(s.vars[p.var]??0),v=Number(p.value);s.vars[p.var]=p.op==='set'?v:p.op==='sub'?cur-v:cur+v;}
  }
  const out=g.edges.filter(e=>e.source===n.id&&e.port===port);
  return {node:n,state:s,next:out.map(e=>e.target),note};
}

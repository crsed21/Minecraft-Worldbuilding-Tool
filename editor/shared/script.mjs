// "Сценарий": the dialogue as numbered text for proofreading, and search/replace over every text the player sees.
import {isEditorOnly} from './project.mjs';

/** Blocks in reading order: from the start, then jump targets, then anything else. Each gets a number. */
export function scriptOrder(graph){
  const nodes=graph.nodes.filter(n=>!isEditorOnly(n)),seen=new Set(),order=[];
  const visit=id=>{const stack=[id];while(stack.length){const at=stack.pop();if(!at||seen.has(at)||!nodes.some(n=>n.id===at))continue;seen.add(at);order.push(at);
    const next=graph.edges.filter(e=>e.source===at).map(e=>e.target);stack.push(...next.reverse());}};
  visit(graph.startNodeId);
  for(const n of [...nodes].sort((a,b)=>a.position.x-b.position.x||a.position.y-b.position.y))visit(n.id);
  return order.map((id,i)=>({node:nodes.find(n=>n.id===id),number:i+1}));
}

/** Every player-visible text field: [object, key] pairs (key may index an array). */
export function textFields(project){
  const fields=[];
  for(const npc of project.npcs)for(const g of [npc.dialogue,npc.behavior])for(const n of g.nodes){
    if(isEditorOnly(n))continue;
    fields.push([n.data,'text']);
    (n.data.variants||[]).forEach((_,i)=>fields.push([n.data.variants,i]));
    for(const key of ['lockText','checkName'])if(typeof n.data.params[key]==='string')fields.push([n.data.params,key]);
  }
  for(const q of project.quests)fields.push([q,'title'],[q,'description']);
  return fields;
}

const escape=s=>s.replace(/[.*+?^${}()|[\]\\]/g,'\\$&');
const pattern=(needle,caseSensitive)=>new RegExp(escape(needle),caseSensitive?'g':'gi');

/** How many times {@code needle} occurs in the project's texts. */
export function countMatches(project,needle,caseSensitive=false){
  if(!needle)return 0;
  return textFields(project).reduce((sum,[obj,key])=>sum+(String(obj[key]).match(pattern(needle,caseSensitive))||[]).length,0);
}

/** Replaces every occurrence (mutates the project); returns how many were replaced. */
export function replaceAll(project,needle,replacement,caseSensitive=false){
  if(!needle)return 0;
  let count=0;
  for(const [obj,key] of textFields(project)){
    const before=String(obj[key]),re=pattern(needle,caseSensitive);
    const after=before.replace(re,()=>{count++;return replacement;});
    if(after!==before)obj[key]=after;
  }
  return count;
}

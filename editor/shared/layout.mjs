// "Упорядочить": lays a graph out left to right in layers, keeping branches apart. Notes and frames stay where they are.
import {isEditorOnly} from './project.mjs';

export const COLUMN=390,ROW=230;

/** Returns new positions {id: {x, y}} for the blocks of a dialogue or behavior graph. */
export function autoLayout(graph,mode){
  const nodes=graph.nodes.filter(n=>!isEditorOnly(n)),ids=new Set(nodes.map(n=>n.id)),byId=new Map(nodes.map(n=>[n.id,n]));
  const portOrder={yes:0,next:1,no:2};
  const out=new Map(nodes.map(n=>[n.id,[]])),incoming=new Map(nodes.map(n=>[n.id,0]));
  for(const e of [...graph.edges].sort((a,b)=>portOrder[a.port]-portOrder[b.port]))
    if(ids.has(e.source)&&ids.has(e.target)){out.get(e.source).push(e.target);incoming.set(e.target,incoming.get(e.target)+1);}
  const byPlace=(a,b)=>byId.get(a).position.y-byId.get(b).position.y||byId.get(a).position.x-byId.get(b).position.x;
  const roots=[
    ...(mode==='dialogue'&&ids.has(graph.startNodeId)?[graph.startNodeId]:[]),
    ...nodes.filter(n=>mode==='behavior'&&n.kind==='event').map(n=>n.id).sort(byPlace),
    ...nodes.filter(n=>incoming.get(n.id)===0).map(n=>n.id).sort(byPlace)];
  // Breadth-first: a block's column is the first distance at which it is reached (loops back don't push it right).
  const depth=new Map(),order=[];
  const walk=from=>{if(depth.has(from))return;const queue=[from];depth.set(from,0);
    while(queue.length){const at=queue.shift();order.push(at);for(const next of out.get(at))if(!depth.has(next)){depth.set(next,depth.get(at)+1);queue.push(next);}}};
  roots.forEach(walk);
  nodes.map(n=>n.id).sort(byPlace).forEach(walk);          // blocks only reachable through loops
  const layers=[];
  for(const id of order)(layers[depth.get(id)]??=[]).push(id);
  // Order each column by the average row of its parents, so lines cross less.
  const row=new Map();
  layers.forEach((layer,d)=>{
    if(d>0){
      const parents=id=>graph.edges.filter(e=>e.target===id&&depth.get(e.source)===d-1).map(e=>row.get(e.source));
      const score=new Map(layer.map((id,i)=>{const p=parents(id);return [id,p.length?p.reduce((a,b)=>a+b,0)/p.length:i];}));
      layer.sort((a,b)=>score.get(a)-score.get(b));
    }
    layer.forEach((id,i)=>row.set(id,i));
  });
  const tallest=Math.max(1,...layers.map(l=>l.length)),positions={};
  layers.forEach((layer,d)=>{const shift=(tallest-layer.length)*ROW/2;layer.forEach((id,i)=>{positions[id]={x:60+d*COLUMN,y:Math.round(60+shift+i*ROW)};});});
  return positions;
}

/** Quests: chains left to right, one chain per row. */
export function questLayout(quests){
  const ids=new Set(quests.map(q=>q.id)),targets=new Set(quests.map(q=>q.nextQuestId).filter(id=>ids.has(id))),positions={};
  let rowIndex=0;const placed=new Set();
  for(const head of [...quests.filter(q=>!targets.has(q.id)),...quests]){
    if(placed.has(head.id))continue;
    let q=head,col=0;
    while(q&&!placed.has(q.id)){placed.add(q.id);positions[q.id]={x:60+col*COLUMN,y:60+rowIndex*ROW};col++;q=quests.find(x=>x.id===q.nextQuestId);}
    rowIndex++;
  }
  return positions;
}

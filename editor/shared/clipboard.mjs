// Copy/paste of several blocks and moving the ends of a connection. Pure functions over project data,
// so the rules are tested without the UI.
import {uid,canConnect} from './project.mjs';

const bounds=items=>({x:Math.min(...items.map(n=>n.position.x)),y:Math.min(...items.map(n=>n.position.y))});

/** Copies blocks of a dialogue/behavior graph together with the connections between them. */
export function copyBlocks(graph,mode,ids){
  const pick=new Set(ids);
  const nodes=graph.nodes.filter(n=>pick.has(n.id));
  return {mode,nodes:structuredClone(nodes),edges:structuredClone(graph.edges.filter(e=>pick.has(e.source)&&pick.has(e.target)))};
}

/**
 * Pastes copied blocks into {@code graph} with new ids, so the top-left block lands at {@code anchor}.
 * Returns the new ids, or an error text when the blocks do not belong in this kind of graph.
 */
export function pasteBlocks(graph,mode,clip,anchor){
  if(!clip?.nodes?.length)return {error:'Буфер обмена пуст: выделите блоки и нажмите Ctrl+C'};
  if(clip.mode!==mode)return {error:clip.mode==='dialogue'?'Блоки диалога нельзя вставить в поведение':'Блоки поведения нельзя вставить в диалог'};
  const from=bounds(clip.nodes),ids=new Map();
  for(const n of clip.nodes){
    const copy=structuredClone(n);copy.id=uid('node');ids.set(n.id,copy.id);
    copy.position={x:Math.round(anchor.x+n.position.x-from.x),y:Math.round(anchor.y+n.position.y-from.y)};
    graph.nodes.push(copy);
  }
  for(const e of clip.edges)graph.edges.push({...structuredClone(e),id:uid('edge'),source:ids.get(e.source),target:ids.get(e.target)});
  return {ids:[...ids.values()]};
}

/** Copies quests; "next quest" links survive only inside the copied group. */
export function copyQuests(quests,ids){
  const pick=new Set(ids);
  return {mode:'quests',nodes:structuredClone(quests.filter(q=>pick.has(q.id)))};
}

export function pasteQuests(quests,clip,anchor){
  if(!clip?.nodes?.length)return {error:'Буфер обмена пуст: выделите задания и нажмите Ctrl+C'};
  if(clip.mode!=='quests')return {error:'Блоки диалога и поведения нельзя вставить в задания'};
  const from=bounds(clip.nodes),ids=new Map(clip.nodes.map(q=>[q.id,uid('quest')]));
  for(const q of clip.nodes){
    const copy=structuredClone(q);copy.id=ids.get(q.id);copy.title=`${q.title} (копия)`;
    copy.nextQuestId=ids.get(q.nextQuestId)??null;
    copy.position={x:Math.round(anchor.x+q.position.x-from.x),y:Math.round(anchor.y+q.position.y-from.y)};
    quests.push(copy);
  }
  return {ids:[...ids.values()]};
}

/** Moves an existing connection to a new start or end, keeping every graph rule. Returns an error text or null. */
export function reconnect(graph,mode,edgeId,connection){
  const i=graph.edges.findIndex(e=>e.id===edgeId);
  if(i<0)return 'Связь не найдена';
  const old=graph.edges[i],rest={...graph,edges:graph.edges.filter(e=>e.id!==edgeId)};
  const port=connection.sourceHandle||'next';
  const error=canConnect(rest,mode,connection.source,connection.target,port);
  if(error)return error;
  graph.edges[i]={...old,source:connection.source,target:connection.target,port};
  return null;
}

/** Same for a "next quest" link between quests. */
export function reconnectQuest(quests,oldSourceId,connection){
  const source=quests.find(q=>q.id===connection.source),target=quests.find(q=>q.id===connection.target);
  if(!source||!target)return 'Задание не найдено';
  if(source.id===target.id)return 'Задание не может продолжать само себя';
  if(source.id!==oldSourceId&&source.nextQuestId)return 'У этого задания уже есть следующее';
  const next=new Map(quests.map(q=>[q.id,q.nextQuestId]));next.set(oldSourceId,null);next.set(source.id,target.id);
  for(let at=target.id,seen=new Set();at;at=next.get(at)){if(at===source.id)return 'Цепочка квестов не должна содержать цикл';if(seen.has(at))break;seen.add(at);}
  quests.find(q=>q.id===oldSourceId).nextQuestId=null;source.nextQuestId=target.id;
  return null;
}

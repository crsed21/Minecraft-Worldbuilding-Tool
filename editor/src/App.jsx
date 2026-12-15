import React,{useCallback,useEffect,useMemo,useRef,useState} from 'react';
import {ReactFlow,Background,Controls,MiniMap,Handle,Position,MarkerType,NodeResizer} from '@xyflow/react';
import {Box,Users,MessageSquare,GitBranch,ScrollText,FolderOpen,Save,Upload,Plus,Play,Undo2,Redo2,Search,ChevronRight,ChevronDown,Trash2,Copy,Flag,Check,AlertTriangle,X,Zap,CornerDownRight,Square,Clock,FilePlus2,Settings2,Send,FolderCog,PanelLeftClose,ArrowRight,CheckCircle2,Package,Mountain,RotateCcw,CornerUpRight,StickyNote,Frame,LayoutGrid,FileText,Replace,Shuffle,Lock,Dices,Repeat,Eye,Sparkles} from 'lucide-react';
import {demoProject,createProject,makeNpc,makeNode,makeQuest,uid,DIALOGUE,BEHAVIOR,canConnect,removeNode,validateProject,parseProject,encodePack,decodePack,dialogueStep,projectFlags,projectVars,makeOffer,isEditorOnly,answerOptions,lineText,fillText,passiveFails,skillName,DEFAULT_SKILLS} from '../shared/project.mjs';
import {autoLayout,questLayout} from '../shared/layout.mjs';
import {scriptOrder,countMatches,replaceAll} from '../shared/script.mjs';

import {EVENTS,CONDITIONS,ACTIONS,FIELDS,MODELS,SKINS,ITEMS,SOUNDS,PARTICLES,SLOTS,MOBS,defaultParams,describeParams} from '../shared/catalog.mjs';
import {copyBlocks,pasteBlocks,copyQuests,pasteQuests,reconnect,reconnectQuest} from '../shared/clipboard.mjs';
import {undoStep,typingField} from '../shared/history.mjs';
import {updateNodeView,clearDragPositions,withNodeView,commitNodePositions} from '../shared/flow-state.mjs';

const initial=demoProject();
const FIT_VIEW_OPTIONS={padding:.2,maxZoom:.8};
const PAN_BUTTONS=[1,2],MULTI_KEYS=['Control','Meta'],PRO_OPTIONS={hideAttribution:true};
const tabs=[['dialogue','Диалоги',MessageSquare],['behavior','Поведение',GitBranch],['quests','Квесты',ScrollText],['skills','Навыки',Sparkles],['character','Персонаж',Users]];
const icons={npc:MessageSquare,player:CornerDownRight,condition:GitBranch,action:Zap,event:Zap,delay:Clock,end:Square,quest:ScrollText,jump:CornerUpRight,note:StickyNote,frame:Frame};
const names={...EVENTS,...Object.fromEntries(Object.entries({...CONDITIONS,...ACTIONS}).map(([k,v])=>[k,v.label]))};
function summary(n,describe=describeParams){const p=n.data.params;
  if(n.kind==='condition')return `${names[p.test]||'Выберите условие'} ${describe('condition',p)}${(n.data.extra||[]).length?` ${p.join==='or'?'или':'и'} ещё ${n.data.extra.length}`:''}`.trim();
  if(n.kind==='action')return p.action==='say'?`${names.say}: ${n.data.text}`:`${names[p.action]||'Выберите действие'} ${describe('action',p)}`.trim();
  return n.kind==='event'?names[p.event]:n.kind==='delay'?`${p.ticks} тиков · ${p.ticks/20} сек.`:n.kind==='end'?'Разговор завершён':n.data.text;}
function NodeCard({data,selected}){
  const n=data.node,kind=n.kind,Icon=icons[kind]||Box,p=n.data.params,branching=kind==='condition'||kind==='player'&&p.check;
  return <div className={`story-node ${selected?'selected':''} ${data.previewing?'previewing':''}`} style={{'--node-color':data.color}}>
    {kind!=='event'&&<Handle type="target" position={Position.Left}/>}
    <div className="node-top"><span><Icon size={13}/>{data.kindLabel}</span><small>{data.start?'● СТАРТ':data.ordinal}</small></div>
    <div className="node-title">{n.data.title}</div>
    {kind==='npc'&&data.speakerLabel&&<div className="node-speaker">{data.speakerLabel}</div>}
    <div className="node-copy">{kind==='jump'?data.jumpLabel:summary(n,data.describe)}</div>
    {data.questName&&<div className="node-tag"><ScrollText size={12}/>{data.questName}</div>}
    {kind==='npc'&&(n.data.variants||[]).length>0&&<div className="node-tag"><Shuffle size={12}/>+{n.data.variants.length} {n.data.variants.length===1?'вариант':'варианта'} текста</div>}
    {kind==='player'&&p.when&&<div className="node-tag when"><GitBranch size={12}/>{p.invert?'Если НЕ: ':'Если: '}{names[p.when]} {data.describe('condition',{...p,test:p.when})}{(n.data.extra||[]).length?` ${p.join==='or'?'или':'и'} ещё ${n.data.extra.length}`:''}</div>}
    {kind==='player'&&(p.once||p.locked||p.check)&&<div className="node-flags">{p.once&&<span><Repeat size={11}/>один раз</span>}{p.locked&&<span><Lock size={11}/>виден запертым</span>}{p.check&&<span><Dices size={11}/>{p.checkName||'Проверка'} {p.checkBase}%</span>}</div>}
    {branching?<><span className="port-label yes">{kind==='player'?'успех':'да'}</span><Handle id="yes" type="source" position={Position.Right} style={{top:'40%'}}/><span className="port-label no">{kind==='player'?'провал':'нет'}</span><Handle id="no" type="source" position={Position.Right} style={{top:'75%'}}/></>:!['end','jump'].includes(kind)&&<Handle id="next" type="source" position={Position.Right}/>}
  </div>;
}
function NoteCard({data,selected}){
  return <div className={`note-node ${selected?'selected':''}`}><StickyNote size={13}/><div>{data.node.data.text||'Заметка'}</div></div>;
}
function FrameCard({id,data,selected}){
  return <div className={`frame-node ${selected?'selected':''}`}>
    <NodeResizer isVisible={selected} minWidth={240} minHeight={160} lineClassName="frame-resize-line" handleClassName="frame-resize-handle"
      onResize={(_,size)=>data.onResize(id,size,false)} onResizeEnd={(_,size)=>data.onResize(id,size,true)}/>
    <div className="frame-title"><Frame size={13}/>{data.node.data.title||'Рамка'}</div>
  </div>;
}
const nodeTypes={story:NodeCard,note:NoteCard,frame:FrameCard};
function Field({label,children,hint}){return <label className="field"><span>{label}</span>{children}{hint&&<small>{hint}</small>}</label>;}
function Select({value,onChange,options}){return <select value={value??''} onChange={e=>onChange(e.target.value)}>{options.map(([v,l])=><option value={v} key={v}>{l}</option>)}</select>;}
function Avatar({npc,small=false}){return <div className={`avatar ${small?'small':''}`} style={{'--accent':npc.appearance.accent}}><div className="hair"/><div className="face"><i/><i/></div><div className="shirt"/></div>;}
function download(bytes,name,type){const url=URL.createObjectURL(new Blob([bytes],{type}));const a=document.createElement('a');a.href=url;a.download=name;a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);}

export default function App(){
  const [project,setProject]=useState(initial),[saved,setSaved]=useState(JSON.stringify(initial));
  const [npcId,setNpcId]=useState(initial.npcs[0].id),[tab,setTab]=useState('dialogue'),[selection,setSelection]=useState([]),[selectedEdge,setSelectedEdge]=useState(null);
  // One selected block opens its properties; several can be copied, duplicated or deleted together.
  const selected=selection.length===1?selection[0]:null,setSelected=id=>setSelection(id?[id]:[]);
  const [history,setHistory]=useState([]),[future,setFuture]=useState([]),[palette,setPalette]=useState(false),[query,setQuery]=useState(''),[nodeSearch,setNodeSearch]=useState('');
  const [showIssues,setShowIssues]=useState(false),[preview,setPreview]=useState(false),[toast,setToast]=useState(''),[fileName,setFileName]=useState(''),[busy,setBusy]=useState(false),[ready,setReady]=useState(!window.studio),[confirm,setConfirm]=useState(null),[nodeView,setNodeView]=useState({});
  const [frameSizes,setFrameSizes]=useState({}),[previewAt,setPreviewAt]=useState(null),[script,setScript]=useState(false);
  const lastEdit=useRef(null),clipboard=useRef(null),pasteCount=useRef(0),flow=useRef(null),canvas=useRef(null),fileInput=useRef(null),projectRef=useRef(project);projectRef.current=project;
  const npc=project.npcs.find(n=>n.id===npcId)||project.npcs[0],dirty=JSON.stringify(project)!==saved;
  const issues=useMemo(()=>validateProject(project),[project]),errors=issues.filter(i=>i.severity==='error');
  const graph=tab==='dialogue'||tab==='behavior'?npc[tab]:null;
  const item=tab==='quests'?project.quests.find(q=>q.id===selected):graph?.nodes.find(n=>n.id===selected);
  const notify=useCallback(message=>setToast(message),[]);
  useEffect(()=>{if(!toast)return;const id=setTimeout(()=>setToast(''),5000);return()=>clearTimeout(id);},[toast]);
  useEffect(()=>{if(!window.studio)return;window.studio.initial().then(p=>{if(p){setProject(p);setSaved('');setNpcId(p.npcs[0].id);notify('Восстановлен несохранённый проект');}setReady(true);}).catch(e=>{notify(e.message);setReady(true);});return window.studio.onWarning(notify);},[]);
  useEffect(()=>{if(ready&&window.studio)window.studio.sync(project,dirty).catch(()=>{});},[project,dirty,ready]);
  useEffect(()=>{const f=e=>{if(!window.studio&&dirty){e.preventDefault();e.returnValue='';}};window.addEventListener('beforeunload',f);return()=>window.removeEventListener('beforeunload',f);},[dirty]);
  const edit=useCallback(fn=>{const old=projectRef.current,next=structuredClone(old);fn(next);if(JSON.stringify(next)===JSON.stringify(old))return;
    // Letters typed into one field in a row become one undo step.
    const step=undoStep(lastEdit.current,typingField(document.activeElement),Date.now());lastEdit.current=step.last;
    if(!step.merge)setHistory(h=>[...h.slice(-59),old]);setFuture([]);setProject(next);projectRef.current=next;},[]);
  const undo=()=>{if(!history.length)return;lastEdit.current=null;const old=history.at(-1);setFuture(f=>[project,...f]);setHistory(h=>h.slice(0,-1));setProject(old);setSelected(null);setNodeView(clearDragPositions);};
  const redo=()=>{if(!future.length)return;lastEdit.current=null;setHistory(h=>[...h,project]);setProject(future[0]);setFuture(f=>f.slice(1));setSelected(null);setNodeView(clearDragPositions);};
  const switchTab=t=>{setTab(t);setSelected(null);setSelectedEdge(null);setNodeView({});setPalette(false);setNodeSearch('');};
  const changeNpc=id=>{setNpcId(id);setSelected(null);setSelectedEdge(null);setNodeView({});};
  const reset=p=>{setProject(p);projectRef.current=p;setSaved(JSON.stringify(p));setNpcId(p.npcs[0].id);setSelected(null);setSelectedEdge(null);setHistory([]);setFuture([]);setNodeView({});};
  const run=async fn=>{if(busy)return;setBusy(true);try{await fn();}catch(e){notify(e.message);}finally{setBusy(false);}};
  const save=()=>run(async()=>{parseProject(project);if(window.studio){const result=await window.studio.save(project);if(!result)return;setFileName(result.name);}else download(JSON.stringify(project,null,2),`${project.name}.npcproj`,'application/json');setSaved(JSON.stringify(project));notify('Проект сохранён');});
  const open=()=>run(async()=>{if(window.studio){const result=await window.studio.open(project,dirty);if(result){reset(result.project);setFileName(result.name);}}else{if(dirty&&!window.confirm('Открыть другой проект и потерять несохранённые изменения?'))return;fileInput.current.click();}});
  const newProject=()=>run(async()=>{if(window.studio){if(!await window.studio.newProject(project,dirty))return;}else if(dirty&&!window.confirm('Создать новый проект без сохранения текущего?'))return;reset(createProject());setSaved('');setFileName('');switchTab('character');});
  const exportPack=()=>run(async()=>{if(errors.length){setShowIssues(true);notify('Сначала исправьте ошибки проекта');return;}if(window.studio){const result=await window.studio.exportPack(project);if(result)notify(`Экспортирован ${result}`);}else{download(await encodePack(project),`${project.name}.npcpack`,'application/zip');notify('Пакет экспортирован');}});
  const [gameFolder,setGameFolder]=useState(null);
  useEffect(()=>{window.studio?.gameFolder?.().then(setGameFolder).catch(()=>{});},[]);
  const chooseGame=()=>run(async()=>{const f=await window.studio.chooseGameFolder();if(f){setGameFolder(f);notify(`Папка для пакетов: ${f}`);}});
  const sendToGame=()=>run(async()=>{
    if(errors.length){setShowIssues(true);notify('Сначала исправьте ошибки проекта');return;}
    let folder=gameFolder;if(!folder){folder=await window.studio.chooseGameFolder();if(!folder)return;setGameFolder(folder);}
    const r=await window.studio.sendToGame(project);
    notify(`Отправлено в игру. Мод загрузит изменения за пару секунд (${r.path})`);
  });
  const currentGraph=p=>p.npcs.find(n=>n.id===npc.id)[tab];
  const patchNode=fn=>edit(p=>{const g=tab==='quests'?null:currentGraph(p),n=g?g.nodes.find(n=>n.id===selected):p.quests.find(q=>q.id===selected);if(n)fn(n,g);});
  const patchNpc=fn=>edit(p=>fn(p.npcs.find(n=>n.id===npc.id)));
  const addNode=kind=>{
    let position={x:120,y:100};if(flow.current&&canvas.current){const r=canvas.current.getBoundingClientRect();position=flow.current.screenToFlowPosition({x:r.left+r.width/2-120,y:r.top+r.height/2-80});}
    if(tab==='quests'){const q=makeQuest(npc.id);q.position=position;edit(p=>p.quests.push(q));setSelected(q.id);}
    else{const n=makeNode(tab,kind,position);edit(p=>{const g=currentGraph(p);g.nodes.push(n);if(!g.startNodeId&&n.kind==='npc')g.startNodeId=n.id;});setSelected(n.id);}
    setSelectedEdge(null);setPalette(false);
  };
  const removeSelected=()=>{if(selectedEdge){edit(p=>{if(tab==='quests'){const q=p.quests.find(q=>`quest-edge-${q.id}`===selectedEdge);if(q)q.nextQuestId=null;}else currentGraph(p).edges=currentGraph(p).edges.filter(e=>e.id!==selectedEdge);});setSelectedEdge(null);return;}
    const ids=[...selection];if(!ids.length||tab==='character')return;
    const what=tab==='quests'?(ids.length>1?`${ids.length} заданий`:'задание'):(ids.length>1?`${ids.length} блоков`:'блок');
    setConfirm({title:`Удалить ${what}?`,body:'Связи также будут удалены. Действие можно отменить (Ctrl+Z).',action:()=>{edit(p=>{if(tab==='quests'){p.quests=p.quests.filter(q=>!ids.includes(q.id));p.quests.forEach(q=>{if(ids.includes(q.nextQuestId))q.nextQuestId=null;});}else ids.forEach(id=>removeNode(currentGraph(p),id));});setSelection([]);}});
  };
  const takeCopy=()=>tab==='quests'?copyQuests(project.quests,selection):copyBlocks(graph,tab,selection);
  const copySelection=()=>{if(tab==='character'||!selection.length)return;clipboard.current=takeCopy();pasteCount.current=0;notify(`Скопировано: ${selection.length}. Ctrl+V — вставить (можно и у другого персонажа)`);};
  /** Pastes at {@code at}, or near the middle of the visible canvas (each next paste a bit lower-right). */
  const pasteClip=(clip,at)=>{
    if(tab==='character')return;
    if(!at){let a={x:100,y:100};if(flow.current&&canvas.current){const r=canvas.current.getBoundingClientRect();a=flow.current.screenToFlowPosition({x:r.left+r.width*.3,y:r.top+r.height*.3});}const k=pasteCount.current++*40;at={x:a.x+k,y:a.y+k};}
    const probe=tab==='quests'?pasteQuests(structuredClone(project.quests),clip,at):pasteBlocks(structuredClone(graph),tab,clip,at);
    if(probe.error){notify(probe.error);return;}
    let result;edit(p=>{result=tab==='quests'?pasteQuests(p.quests,clip,at):pasteBlocks(currentGraph(p),tab,clip,at);});
    setSelection(result.ids);setSelectedEdge(null);
  };
  const duplicate=()=>{if(!selection.length||tab==='character')return;const clip=takeCopy();pasteClip(clip,{x:Math.min(...clip.nodes.map(n=>n.position.x))+60,y:Math.min(...clip.nodes.map(n=>n.position.y))+60});};
  const selectAll=()=>{if(tab!=='character'){setSelection(rawNodes.map(n=>n.id));setSelectedEdge(null);}};
  useEffect(()=>{const listener=e=>{const typing=['INPUT','TEXTAREA','SELECT'].includes(e.target.tagName);if((e.ctrlKey||e.metaKey)&&e.key.toLowerCase()==='s'){e.preventDefault();save();}else if((e.ctrlKey||e.metaKey)&&e.key==='Enter'&&window.studio){e.preventDefault();sendToGame();}else if(!typing&&(e.ctrlKey||e.metaKey)&&e.key.toLowerCase()==='z'){e.preventDefault();e.shiftKey?redo():undo();}else if(!typing&&e.key==='Delete')removeSelected();
    else if(!typing&&(e.ctrlKey||e.metaKey)&&!e.shiftKey&&!e.altKey){const k=e.code;if(k==='KeyC'){e.preventDefault();copySelection();}else if(k==='KeyV'){e.preventDefault();pasteClip(clipboard.current);}else if(k==='KeyD'){e.preventDefault();duplicate();}else if(k==='KeyA'){e.preventDefault();selectAll();}}};window.addEventListener('keydown',listener);return()=>window.removeEventListener('keydown',listener);});
  const connect=connection=>{
    if(tab==='quests'){if(connection.source===connection.target){notify('Задание не может продолжать само себя');return;}const q=project.quests.find(q=>q.id===connection.source);if(q.nextQuestId){notify('Сначала удалите текущую связь');return;}let at=connection.target;const visited=new Set();while(at){if(at===connection.source){notify('Цепочка квестов не должна содержать цикл');return;}if(visited.has(at))break;visited.add(at);at=project.quests.find(q=>q.id===at)?.nextQuestId;}edit(p=>p.quests.find(q=>q.id===connection.source).nextQuestId=connection.target);return;}
    const port=connection.sourceHandle||'next',error=canConnect(graph,tab,connection.source,connection.target,port);if(error){notify(error);return;}
    edit(p=>currentGraph(p).edges.push({id:uid('edge'),source:connection.source,target:connection.target,port}));
  };
  const reconnectLink=(oldEdge,connection)=>{
    if(tab==='quests'){const error=reconnectQuest(structuredClone(project.quests),oldEdge.source,connection);if(error){notify(error);return;}edit(p=>reconnectQuest(p.quests,oldEdge.source,connection));return;}
    const error=reconnect(structuredClone(graph),tab,oldEdge.id,connection);if(error){notify(error);return;}
    edit(p=>reconnect(currentGraph(p),tab,oldEdge.id,connection));
  };
  /** Opens a graph readable: whole graph if it fits at a comfortable zoom, otherwise around the start block. */
  const initialView=instance=>{
    if(!rawNodes.length||!canvas.current)return;
    const r=canvas.current.getBoundingClientRect(),xs=rawNodes.map(n=>n.position.x),ys=rawNodes.map(n=>n.position.y);
    const w=Math.max(...xs)-Math.min(...xs)+320,h=Math.max(...ys)-Math.min(...ys)+200;
    if(Math.min(r.width/w,(r.height-70)/h)>=.7){instance.fitView({padding:.12,maxZoom:1});return;}
    const start=rawNodes.find(n=>n.id===graph?.startNodeId)||[...rawNodes].sort((a,b)=>a.position.x-b.position.x)[0],z=.85;
    instance.setViewport({x:r.width*.06-start.position.x*z,y:r.height*.42-(start.position.y+80)*z,zoom:z});
  };
  /** Readable names for node/quest pickers and block summaries. */
  const nodeLabel=id=>{for(const x of project.npcs){const n=x.dialogue.nodes.find(n=>n.id===id);if(n)return `${x.name}: ${(n.data.text||n.data.title).slice(0,40)}`;}return '';};
  const describe=(kind,params)=>describeParams(kind,params,{quest:id=>project.quests.find(q=>q.id===id)?.title,node:nodeLabel,skill:id=>skillName(project,id)});
  const ctx={project,npc,skills:project.skills.list,quests:project.quests,flags:projectFlags(project),vars:projectVars(project),
    nodeOptions:project.npcs.flatMap(x=>x.dialogue.nodes.filter(n=>['npc','player'].includes(n.kind)).map(n=>[n.id,`${x.name}: ${n.kind==='player'?'ответ ':''}«${(n.data.text||n.data.title).slice(0,45)}»`]))};
  const jumpLabel=n=>{const p=n.data.params,target=p.npc?project.npcs.find(x=>x.id===p.npc):npc,to=target?.dialogue.nodes.find(x=>x.id===p.node);
    return to?`→ ${p.npc&&p.npc!==npc.id?target.name+': ':''}${to.data.title||to.data.text}`:'→ выберите, куда перейти';};
  const speakerLabel=n=>{const sp=n.data.params.speaker;return sp==='narrator'?'Рассказчик':sp?`Говорит: ${project.npcs.find(x=>x.id===sp)?.name||'?'}`:'';};
  const onFrameResize=useCallback((id,size,done)=>{
    setFrameSizes(f=>({...f,[id]:{width:Math.round(size.width),height:Math.round(size.height)}}));
    if(done){edit(p=>{const f=p.npcs.find(x=>x.id===npc.id)?.[tab]?.nodes.find(n=>n.id===id);if(f){f.data.params.width=Math.round(size.width);f.data.params.height=Math.round(size.height);}});setFrameSizes({});}
  },[edit,npc.id,tab]);
  /** «Упорядочить»: lays the graph out again (undoable). */
  const arrange=()=>{edit(p=>{if(tab==='quests'){const pos=questLayout(p.quests);p.quests.forEach(q=>{if(pos[q.id])q.position=pos[q.id];});}else{const g=currentGraph(p),pos=autoLayout(g,tab);g.nodes.forEach(n=>{if(pos[n.id])n.position=pos[n.id];});}});setNodeView({});setTimeout(()=>flow.current?.fitView({padding:.12,maxZoom:1,duration:300}),60);};
  const rawNodes=tab==='quests'?project.quests.map(q=>({id:q.id,kind:'quest',position:q.position,data:{title:q.title,text:q.description,params:{}}})):graph?.nodes||[];
  const baseFlowNodes=rawNodes.map((n,i)=>({id:n.id,type:n.kind==='note'?'note':n.kind==='frame'?'frame':'story',position:n.position,selected:selection.includes(n.id),
    ...(n.kind==='frame'?{zIndex:-1,style:{width:frameSizes[n.id]?.width??n.data.params.width,height:frameSizes[n.id]?.height??n.data.params.height}}:{}),
    data:{node:n,describe,onResize:onFrameResize,jumpLabel:n.kind==='jump'?jumpLabel(n):'',speakerLabel:n.kind==='npc'?speakerLabel(n):'',previewing:tab==='dialogue'&&previewAt?.owner===npc.id&&previewAt?.nodeId===n.id,ordinal:String(i+1).padStart(2,'0'),kindLabel:tab==='quests'?'КВЕСТ':(tab==='dialogue'?DIALOGUE:BEHAVIOR)[n.kind]?.label.toUpperCase(),color:tab==='quests'?'#d6aa69':(tab==='dialogue'?DIALOGUE:BEHAVIOR)[n.kind]?.color,start:graph?.startNodeId===n.id&&tab==='dialogue',speaker:npc.name,questName:project.quests.find(q=>q.id===n.data.params.questId)?.title},style:{...(n.kind==='frame'?{width:frameSizes[n.id]?.width??n.data.params.width,height:frameSizes[n.id]?.height??n.data.params.height}:{}),opacity:nodeSearch&&!`${n.data.title} ${n.data.text} ${(n.data.variants||[]).join(' ')}`.toLowerCase().includes(nodeSearch.toLowerCase())?.25:1}}));
  const flowNodes=baseFlowNodes.map(n=>withNodeView(n,nodeView));
  const onNodesChange=useCallback(changes=>{
    setNodeView(view=>updateNodeView(view,changes));
    const picks=changes.filter(c=>c.type==='select');
    if(picks.length){setSelection(cur=>{const set=new Set(cur);for(const c of picks)c.selected?set.add(c.id):set.delete(c.id);return [...set];});setSelectedEdge(null);}
  },[]);
  const onDragStop=useCallback((_,node,movedNodes)=>{
    edit(p=>{
      const moved=movedNodes?.length?movedNodes:[node],ids=new Set(moved.map(m=>m.id)),g=tab==='quests'?null:p.npcs.find(x=>x.id===npc.id)?.[tab];
      // A frame takes along the blocks that were inside it.
      if(g)for(const m of moved){const f=g.nodes.find(n=>n.id===m.id);if(f?.kind!=='frame')continue;
        const dx=m.position.x-f.position.x,dy=m.position.y-f.position.y,w=f.data.params.width,h=f.data.params.height;
        for(const n of g.nodes)if(!ids.has(n.id)&&n.kind!=='frame'&&n.position.x>=f.position.x&&n.position.y>=f.position.y&&n.position.x<f.position.x+w&&n.position.y<f.position.y+h)n.position={x:n.position.x+dx,y:n.position.y+dy};}
      commitNodePositions(p,npc.id,tab,moved);
    });
    setNodeView(clearDragPositions);
  },[edit,npc.id,tab]);
  const onSelectionDragStop=useCallback((event,nodes)=>onDragStop(event,nodes[0],nodes),[onDragStop]);
  const rawEdges=tab==='quests'?project.quests.filter(q=>q.nextQuestId).map(q=>({id:`quest-edge-${q.id}`,source:q.id,target:q.nextQuestId,port:'next'})):graph?.edges||[];
  const flowEdges=rawEdges.map(e=>({...e,sourceHandle:e.port,selected:e.id===selectedEdge,type:'smoothstep',interactionWidth:22,label:e.port==='yes'?'да':e.port==='no'?'нет':undefined,style:{stroke:e.id===selectedEdge?'#f1c078':e.port==='no'?'#bd8b9a':'#718bae',strokeWidth:e.id===selectedEdge?2.5:1.6},markerEnd:{type:MarkerType.ArrowClosed,color:'#718bae'}}));
  /** The preview follows the conversation on the canvas: it opens the speaking NPC's dialogue and centres the current block. */
  const showPreviewAt=(owner,nodeId)=>{setPreviewAt(nodeId?{owner,nodeId}:null);if(!nodeId)return;
    if(owner!==npc.id)changeNpc(owner);if(tab!=='dialogue')switchTab('dialogue');
    setTimeout(()=>{const n=project.npcs.find(x=>x.id===owner)?.dialogue.nodes.find(x=>x.id===nodeId);if(n&&flow.current)flow.current.setCenter(n.position.x+150,n.position.y+90,{zoom:flow.current.getZoom(),duration:250});},owner!==npc.id?200:30);};
  const seekIssue=i=>{if(i.npcId)setNpcId(i.npcId);switchTab(i.tab||'dialogue');setSelected(i.nodeId||null);setShowIssues(false);setTimeout(()=>flow.current?.fitView({nodes:[{id:i.nodeId}],maxZoom:1,duration:300}),100);};

  return <div className="app-shell"><Datalists/>
    <input ref={fileInput} type="file" hidden accept=".npcproj,.npcpack,.json" onChange={e=>run(async()=>{const f=e.target.files[0];if(!f)return;if(f.size>8*1024*1024)throw Error('Файл слишком большой');const p=f.name.endsWith('.npcpack')?await decodePack(new Uint8Array(await f.arrayBuffer())):parseProject(await f.text());reset(p);setFileName(f.name);e.target.value='';})}/>
    <header className="app-header"><div className="brand"><div className="brand-mark"><Box size={22}/></div><strong>NPC<span>STUDIO</span></strong><small>ALPHA 0.1</small></div>
      <div className="project-crumb">Проекты<ChevronRight size={13}/><span>{project.name}</span><span className={`save-dot ${dirty?'dirty':''}`} title={dirty?'Есть изменения':'Сохранено'}/></div>
      <div className="header-actions"><button className="icon-button" title="Новый проект" onClick={newProject} disabled={busy}><FilePlus2 size={17}/></button><button className="icon-button" title="Открыть проект или пакет" onClick={open} disabled={busy}><FolderOpen size={17}/></button><span className="separator"/><button onClick={save} disabled={busy}><Save size={15}/>Сохранить</button>{window.studio&&<><button className="icon-button" title={gameFolder?`Папка игры: ${gameFolder}\nНажмите, чтобы выбрать другую`:'Выбрать папку игры'} onClick={chooseGame} disabled={busy}><FolderCog size={17}/></button><button className="send-game" title={gameFolder?`Записать пакет в ${gameFolder}`:'Выбрать папку игры и отправить'} onClick={sendToGame} disabled={busy}><Send size={15}/>В игру</button></>}<button className="primary" onClick={exportPack} disabled={busy}><Upload size={15}/>Экспорт пакета</button></div>
    </header>
    <div className="workspace">
      <aside className="project-panel"><div className="panel-heading">ОБОЗРЕВАТЕЛЬ ПРОЕКТА<FolderOpen size={14}/></div><Field label="Название проекта"><input value={project.name} onChange={e=>edit(p=>p.name=e.target.value)}/></Field>
        <div className="search"><Search size={14}/><input placeholder="Найти персонажа…" value={query} onChange={e=>setQuery(e.target.value)}/><kbd>⌕</kbd></div>
        <div className="group-title"><span><ChevronDown size={13}/>Персонажи <small>{project.npcs.length}</small></span><button className="icon-button" title="Добавить NPC" onClick={()=>{const n=makeNpc();edit(p=>p.npcs.push(n));changeNpc(n.id);switchTab('character');}}><Plus size={15}/></button></div>
        <div className="npc-list">{project.npcs.filter(n=>`${n.name} ${n.role}`.toLowerCase().includes(query.toLowerCase())).map(n=><button key={n.id} className={`npc-row ${npc.id===n.id?'active':''}`} onClick={()=>changeNpc(n.id)}><Avatar npc={n} small/><span><strong>{n.name||'Без имени'}</strong><small>{n.role||'Персонаж'}</small></span>{npc.id===n.id&&<span className="active-dot"/>}</button>)}</div>
        <div className="group-title"><span><ChevronDown size={13}/>Задания <small>{project.quests.length}</small></span><button className="icon-button" title="Добавить квест" onClick={()=>{const q=makeQuest(npc.id);edit(p=>p.quests.push(q));switchTab('quests');setSelected(q.id);}}><Plus size={15}/></button></div>
        <div className="quest-list">{project.quests.map(q=><button key={q.id} onClick={()=>{switchTab('quests');setSelected(q.id);}}><ScrollText size={14}/><span>{q.title}</span></button>)}{!project.quests.length&&<p className="muted empty-small">Здесь будут задания вашей истории</p>}</div>
        <div className="project-bottom"><button className="validation-summary" onClick={()=>setShowIssues(true)}>{errors.length?<AlertTriangle size={15}/>:<CheckCircle2 size={15}/>}<span>{errors.length?`${errors.length} ошибок`:'Проект проверен'}<small>{issues.length-errors.length} предупреждений</small></span><ChevronRight size={14}/></button></div>
      </aside>
      <main className="main-panel">
        <div className="tab-bar"><div className="tab-title"><strong>{tab==='quests'?'Квесты':tab==='skills'?'Навыки':npc.name||'Без имени'}</strong><small>{tab==='quests'?`${project.quests.length} заданий`:tab==='skills'?`${project.skills.list.length} навыков`:npc.role}</small></div>{tabs.map(([id,label,Icon])=><button key={id} className={tab===id?'active':''} onClick={()=>switchTab(id)}><Icon size={15}/>{label}{id==='dialogue'&&<span>{npc.dialogue.nodes.length}</span>}</button>)}<div className="tab-tail"><button title="Отменить Ctrl+Z" disabled={!history.length} onClick={undo}><Undo2 size={15}/></button><button title="Повторить Ctrl+Shift+Z" disabled={!future.length} onClick={redo}><Redo2 size={15}/></button><button className="preview-button" onClick={()=>setPreview(true)} disabled={!npc.dialogue.startNodeId}><Play size={14}/>Проверить диалог</button></div></div>
        {tab==='skills'?<SkillsPage project={project} edit={edit}/>:tab==='character'?<CharacterPage npc={npc} canDelete={project.npcs.length>1} patchNpc={patchNpc} onDelete={()=>setConfirm({title:'Удалить персонажа?',body:'Его диалоги и поведение будут удалены. Связанные квесты потребуется переназначить.',action:()=>{edit(p=>p.npcs=p.npcs.filter(n=>n.id!==npc.id));changeNpc(project.npcs.find(n=>n.id!==npc.id).id);}})}/>:<div className="graph-area" ref={canvas}>
          <div className="canvas-tools"><button className="add-node" onClick={()=>tab==='quests'?addNode():setPalette(!palette)}><Plus size={15}/>{tab==='quests'?'Добавить задание':'Добавить блок'}</button><div className="canvas-search"><Search size={14}/><input placeholder="Поиск по графу" value={nodeSearch} onChange={e=>setNodeSearch(e.target.value)}/></div><button className="tool-button" title="Разложить блоки слева направо (Ctrl+Z отменит)" onClick={arrange} disabled={!rawNodes.length}><LayoutGrid size={14}/>Упорядочить</button>{tab==='dialogue'&&<button className="tool-button" title="Весь диалог текстом: вычитать, поправить, найти и заменить" onClick={()=>setScript(true)}><FileText size={14}/>Сценарий</button>}<div className="canvas-count">{rawNodes.filter(n=>!isEditorOnly(n)).length} блоков · {rawEdges.length} связей</div></div>
          {palette&&<div className="palette"><div className="palette-title">БЛОКИ {tab==='dialogue'?'ДИАЛОГА':'ПОВЕДЕНИЯ'}<button className="icon-button" onClick={()=>setPalette(false)}><X size={13}/></button></div>{Object.entries(tab==='dialogue'?DIALOGUE:BEHAVIOR).map(([kind,d])=>{const Icon=icons[kind];return <button key={kind} onClick={()=>addNode(kind)}><span style={{color:d.color}}><Icon size={17}/></span><span>{d.label}</span><Plus size={12}/></button>;})}</div>}
          <ReactFlow key={`${npc.id}-${tab}`} nodes={flowNodes} edges={flowEdges} nodeTypes={nodeTypes} onInit={instance=>{flow.current=instance;setTimeout(()=>initialView(instance),40);}} onConnect={connect} edgesReconnectable onReconnect={reconnectLink} onNodeClick={()=>{setSelectedEdge(null);setPalette(false);}} onEdgeClick={(_,e)=>{setSelected(null);setSelectedEdge(e.id);}} onPaneClick={()=>{setSelected(null);setSelectedEdge(null);setPalette(false);}} onNodesChange={onNodesChange} onNodeDragStop={onDragStop} onSelectionDragStop={onSelectionDragStop} minZoom={.18} maxZoom={1.7} colorMode="dark" deleteKeyCode={null} nodesConnectable nodesDraggable panOnDrag={PAN_BUTTONS} selectionOnDrag selectionKeyCode="Shift" multiSelectionKeyCode={MULTI_KEYS} proOptions={PRO_OPTIONS} zoomOnDoubleClick={false}>
            <Background color="#2d343d" gap={22} size={1}/><Controls showInteractive={false}/><MiniMap nodeColor={n=>n.type==='frame'?'#2a3442':n.type==='note'?'#d8c35a':n.data.color} maskColor="#11161ce0" pannable zoomable/>
          </ReactFlow>
          {!rawNodes.length&&<div className="empty-canvas"><GitBranch size={35}/><h2>{tab==='behavior'?'Как ведёт себя персонаж?':'Начните новую историю'}</h2><p>{tab==='behavior'?'Добавьте событие и соедините его с действием.':'Добавьте первый блок на полотно.'}</p><button onClick={()=>tab==='quests'?addNode():setPalette(true)}><Plus size={14}/>Добавить блок</button></div>}
          <div className="canvas-hint" title="Колесо — масштаб. ПКМ — двигать полотно. Shift+рамка или Ctrl+клик — выделить несколько блоков. Ctrl+C / Ctrl+V — копировать и вставить, Ctrl+D — дублировать, Ctrl+A — выделить всё. Конец линии можно перетащить на другой блок.">Колесо — масштаб <span>·</span> ПКМ — двигать <span>·</span> Shift+рамка — выделить <span>·</span> Ctrl+C / V / D <span>·</span> концы линий тянутся</div>
        </div>}
      </main>
      <aside className="inspector"><div className="inspector-heading"><span><Settings2 size={15}/>СВОЙСТВА</span>{(item||selection.length>1)&&<div><button className="icon-button" title="Дублировать (Ctrl+D)" onClick={duplicate}><Copy size={14}/></button><button className="icon-button danger" title="Удалить" onClick={removeSelected}><Trash2 size={14}/></button></div>}</div>
        {tab==='skills'?<div className="inspector-empty"><Sparkles size={30}/><h3>Навыки игрока</h3><p>Игрок вкладывает очки в навыки в окне персонажа — клавиша K в игре. Навыки работают в диалогах:</p><ul className="skills-help"><li><b>Условие «Навык не меньше»</b> — ветвление и требования к ответам: [Авторитет 4].</li><li><b>Проверка навыка</b> у ответа — шанс растёт с уровнем навыка.</li><li><b>Пассивная проверка</b> у реплики — появляется сама, если навык достаточно высок.</li><li><b>Очки</b> — награда за задание или действие «Дать очки навыков».</li></ul></div>:tab==='character'?<div className="inspector-empty"><Users size={30}/><h3>Всё начинается с героя</h3><p>Настройте персонажа, затем добавьте его диалоги, задания и поведение.</p><div className="meta-id">ПОСТОЯННЫЙ ID<code>{npc.id}</code></div></div>:selectedEdge?<div className="inspector-body"><span className="eyebrow">СВЯЗЬ</span><h2>Переход между блоками</h2><p className="muted">Чтобы перенаправить связь, перетащите её конец на другой блок.</p><button className="danger" onClick={removeSelected}><Trash2 size={14}/>Удалить связь</button></div>:selection.length>1?<div className="inspector-body"><span className="eyebrow">ВЫДЕЛЕНИЕ</span><h2>Выбрано: {selection.length}</h2><p className="muted">Перетащите любой выделенный блок, чтобы сдвинуть все вместе.</p><div className="multi-actions"><button onClick={copySelection}><Copy size={14}/>Копировать<kbd>Ctrl+C</kbd></button><button onClick={duplicate}><Copy size={14}/>Дублировать<kbd>Ctrl+D</kbd></button><button className="danger" onClick={removeSelected}><Trash2 size={14}/>Удалить<kbd>Delete</kbd></button></div><div className="tip"><span>ВСТАВКА</span>Ctrl+V вставит скопированное в открытый граф — в том числе у другого персонажа. Связи между скопированными блоками сохраняются.</div></div>:item?<div className="inspector-body">
          {tab==='quests'?<QuestInspector quest={item} project={project} patch={patchNode}/>:<><div className="type-badge" style={{color:(tab==='dialogue'?DIALOGUE:BEHAVIOR)[item.kind]?.color}}>{(tab==='dialogue'?DIALOGUE:BEHAVIOR)[item.kind]?.label}</div>{item.kind!=='note'&&<Field label={item.kind==='frame'?'Заголовок рамки':'Название блока'}><input value={item.data.title} onChange={e=>patchNode(n=>n.data.title=e.target.value)}/></Field>}
            {(['npc','player','note'].includes(item.kind)||item.kind==='action'&&item.data.params.action==='say')&&<Field label={item.kind==='player'?'Текст ответа':item.kind==='note'?'Текст заметки':'Текст реплики'} hint={['npc','player'].includes(item.kind)?'Оформление: *курсив*, **жирный**, [красный]цвет[/]. Подстановки: {player}, {npc}, {var:имя}. Действие в скобках: (Кивает).':''}><textarea rows="6" value={item.data.text} onChange={e=>patchNode(n=>n.data.text=e.target.value)}/></Field>}
            {item.kind==='npc'&&<Variants node={item} patch={patchNode}/>}
            {item.kind==='frame'&&<p className="muted">Растяните рамку за края. Блоки внутри переезжают вместе с ней.</p>}
            <NodeParams node={item} tab={tab} ctx={ctx} patch={patchNode}/>
            {tab==='dialogue'&&['npc','condition'].includes(item.kind)&&<button className={`start-button ${graph.startNodeId===item.id?'is-start':''}`} onClick={()=>edit(p=>currentGraph(p).startNodeId=item.id)}><Flag size={14}/>{graph.startNodeId===item.id?'Старт диалога':'Сделать началом диалога'}</button>}
            {!isEditorOnly(item)&&<div className="inspector-section"><h4>СВЯЗИ</h4>{graph.edges.filter(e=>e.source===item.id||e.target===item.id).map(e=><button className="connection-row" key={e.id} onClick={()=>{setSelectedEdge(e.id);setSelected(null);}}><ArrowRight size={13}/><span>{graph.nodes.find(n=>n.id===(e.source===item.id?e.target:e.source))?.data.title||'Узел не найден'}</span><ChevronRight size={12}/></button>)}{!graph.edges.some(e=>e.source===item.id||e.target===item.id)&&<p className="muted">Потяните линию от точки справа к следующему блоку.</p>}</div>}
          </>}
          <div className="meta-id">ПОСТОЯННЫЙ ID<code>{item.id}</code></div>
        </div>:<div className="inspector-empty"><Settings2 size={29}/><h3>Выберите блок</h3><p>Нажмите на блок на полотне, чтобы изменить текст, параметры и связи.</p>{tab==='dialogue'&&<div className="dialogue-settings"><h4>НАСТРОЙКИ ДИАЛОГА</h4><CheckRow label="Продолжать с места, где разговор оборвался" hint="Если игрок ушёл посреди разговора, в следующий раз NPC продолжит с той же реплики. Закончившийся разговор начинается сначала." checked={!!npc.dialogue.resume} onChange={v=>edit(p=>{p.npcs.find(x=>x.id===npc.id).dialogue.resume=v;})}/></div>}<div className="tip"><span>ПОДСКАЗКА</span>Ветвления помогают сделать персонажей живыми. Один ответ может открыть целую историю.</div></div>}
      </aside>
    </div>
    <footer className="statusbar"><span><span className="online-dot"/>Локальный режим</span><span>{dirty?'Есть несохранённые изменения':'Все изменения сохранены'}{fileName&&` · ${fileName}`}</span><button onClick={()=>setShowIssues(true)}>{errors.length?<AlertTriangle size={12}/>:<Check size={12}/>} {errors.length?`${errors.length} ошибок`:'Нет ошибок'}</button><span className="runtime-note">Формат пакета v1 · мод NPC Studio для Minecraft 1.20.1</span></footer>
    {toast&&<div className="toast"><CheckCircle2 size={17}/>{toast}<button onClick={()=>setToast('')}><X size={14}/></button></div>}
    {showIssues&&<div className="modal-backdrop"><section className="modal issues-modal"><div className="modal-header"><h2>Проверка проекта</h2><button className="icon-button" onClick={()=>setShowIssues(false)}><X size={18}/></button></div><p className="muted">{errors.length} ошибок · {issues.length-errors.length} предупреждений. Нажмите на проблему, чтобы перейти к блоку.</p><div className="issue-list">{issues.map((i,index)=><button key={index} className={`issue ${i.severity}`} onClick={()=>seekIssue(i)}><AlertTriangle size={16}/><span>{i.message}</span><ChevronRight size={14}/></button>)}{!issues.length&&<div className="all-good"><CheckCircle2 size={38}/><h3>Всё связано правильно</h3><p>Проект готов к экспорту. Пакет кладётся в папку config/npcstudio игры.</p></div>}</div></section></div>}
    {confirm&&<div className="modal-backdrop"><section className="modal confirm-modal"><h2>{confirm.title}</h2><p>{confirm.body}</p><div className="modal-actions"><button onClick={()=>setConfirm(null)}>Отмена</button><button className="danger" onClick={()=>{confirm.action();setConfirm(null);}}>Удалить</button></div></section></div>}
    {preview&&<Preview project={project} npc={npc} onClose={()=>{setPreview(false);setPreviewAt(null);}} onAt={showPreviewAt} onSelect={(owner,id)=>{if(owner!==npc.id)changeNpc(owner);if(tab!=='dialogue')switchTab('dialogue');setTimeout(()=>setSelected(id),80);}}/>}
    {script&&<ScriptView project={project} npc={npc} edit={edit} notify={notify} onClose={()=>setScript(false)} onGo={id=>{setScript(false);setSelected(id);setTimeout(()=>{const n=npc.dialogue.nodes.find(x=>x.id===id);if(n)flow.current?.setCenter(n.position.x+150,n.position.y+90,{zoom:.9,duration:300});},60);}}/>}
  </div>;
}

function ParamField({name,params,update,ctx}){
  const f=FIELDS[name],v=params[f.key];
  const input=f.type==='quest'?<Select value={v||''} onChange={x=>update(f.key,x)} options={[["","Выберите задание"],...ctx.quests.map(q=>[q.id,q.title])]}/>
    :f.type==='node'?<Select value={v||''} onChange={x=>update(f.key,x)} options={[["","Выберите реплику или ответ"],...ctx.nodeOptions]}/>
    :f.type==='skill'?<Select value={v||''} onChange={x=>update(f.key,x)} options={[["","Выберите навык"],...ctx.skills.map(k=>[k.id,`${k.name} (${k.group})`])]}/>
    :f.type==='select'?<Select value={v} onChange={x=>update(f.key,x)} options={f.options}/>
    :f.type==='number'?<input type="number" min={f.min} max={f.max} value={v??f.def} onChange={e=>update(f.key,Number(e.target.value))}/>
    :<input list={{flag:'flag-names',var:'var-names',item:'item-list',sound:'sound-list',particle:'particle-list'}[f.type]} value={v??''} onChange={e=>update(f.key,e.target.value)}/>;
  return <Field label={f.label} hint={f.hint}>{input}{f.type==='flag'&&<datalist id="flag-names">{ctx.flags.map(x=><option key={x} value={x}/>)}</datalist>}{f.type==='var'&&<datalist id="var-names">{ctx.vars.map(x=><option key={x} value={x}/>)}</datalist>}</Field>;
}
/** Condition picker with its fields, used for condition blocks, answers' «show only if» and extra conditions. */
function ConditionFields({test,params,onTest,update,ctx,labelPrefix=''}){
  const def=CONDITIONS[test];
  return <><Field label={labelPrefix||'Что проверять'}><Select value={test} onChange={onTest} options={Object.entries(CONDITIONS).map(([k,d])=>[k,d.label])}/></Field>
    {def?.fields.map(name=><ParamField key={name} name={name} params={params} update={update} ctx={ctx}/>)}</>;
}
/** «Ещё условия»: more conditions joined with И / ИЛИ. */
function Extras({node,patch,ctx}){
  const extra=node.data.extra||[],p=node.data.params;
  return <div className="extras">{extra.length>0&&<Field label="Как сочетать условия"><Select value={p.join||'and'} onChange={v=>patch(n=>n.data.params.join=v)} options={[['and','Все должны выполняться (И)'],['or','Достаточно одного (ИЛИ)']]}/></Field>}
    {extra.map((c,i)=><div className="extra" key={i}><div className="extra-head"><span>{p.join==='or'?'ИЛИ':'И'}</span><button className="icon-button danger" title="Убрать условие" onClick={()=>patch(n=>n.data.extra.splice(i,1))}><Trash2 size={13}/></button></div>
      <ConditionFields test={c.test} params={c} ctx={ctx} onTest={v=>patch(n=>n.data.extra[i]=defaultParams('condition',v))} update={(k,v)=>patch(n=>n.data.extra[i][k]=v)}/></div>)}
    <button className="add-extra" onClick={()=>patch(n=>{n.data.extra=[...(n.data.extra||[]),defaultParams('condition','flagSet')];})} disabled={extra.length>=10}><Plus size={13}/>Ещё условие</button></div>;
}
/** Other texts of an NPC line; one is picked at random each time. */
function Variants({node,patch}){
  const list=node.data.variants||[];
  return <div className="inspector-section variants"><h4>ВАРИАНТЫ ТЕКСТА</h4><p className="muted">Каждый раз NPC скажет основной текст или один из вариантов — случайно.</p>
    {list.map((v,i)=><div className="variant" key={i}><textarea rows="3" value={v} onChange={e=>patch(n=>n.data.variants[i]=e.target.value)}/><button className="icon-button danger" title="Убрать вариант" onClick={()=>patch(n=>n.data.variants.splice(i,1))}><Trash2 size={13}/></button></div>)}
    <button className="add-extra" onClick={()=>patch(n=>{n.data.variants=[...(n.data.variants||[]),''];})} disabled={list.length>=20}><Shuffle size={13}/>Добавить вариант</button></div>;
}
function NodeParams({node,tab,ctx,patch}){
  const p=node.data.params,update=(key,value)=>patch(n=>n.data.params[key]=value);
  const fields=defs=>defs.fields.map(name=><ParamField key={name} name={name} params={p} update={update} ctx={ctx}/>);
  const xyz=list=>list.every(n=>['x','y','z'].includes(n));
  if(node.kind==='event')return <Field label="Когда запускать"><Select value={p.event} onChange={v=>update('event',v)} options={Object.entries(EVENTS)}/></Field>;
  if(node.kind==='npc')return <><Field label="Кто говорит"><Select value={p.speaker||''} onChange={v=>update('speaker',v)} options={[['','Этот персонаж'],['narrator','Рассказчик (курсивом, без имени)'],...ctx.project.npcs.filter(x=>x.id!==ctx.npc.id).map(x=>[x.id,x.name||'Без имени'])]}/></Field>
    <Field label="Звук реплики" hint="Проигрывается, когда появляется эта реплика. Пусто — без звука."><input list="sound-list" value={p.sound||''} onChange={e=>update('sound',e.target.value)}/></Field>
    <div className="inspector-section"><h4>ПАССИВНАЯ ПРОВЕРКА</h4><p className="muted">Реплика появится сама, только если навык игрока достаточно высок. Иначе разговор пойдёт дальше, будто её нет. Обычно это рассказчик: «[Внимательность] Ты замечаешь…».</p>
      <div className="field-grid"><Field label="Навык"><Select value={p.passiveSkill||''} onChange={v=>patch(n=>{if(v){n.data.params.passiveSkill=v;n.data.params.passiveValue=n.data.params.passiveValue??3;}else{delete n.data.params.passiveSkill;delete n.data.params.passiveValue;}})} options={[['','нет'],...ctx.skills.map(k=>[k.id,k.name])]}/></Field>
      {p.passiveSkill&&<Field label="Не меньше"><input type="number" min="0" value={p.passiveValue??3} onChange={e=>update('passiveValue',Number(e.target.value))}/></Field>}</div></div></>;
  if(node.kind==='player'){const def=CONDITIONS[p.when];
    return <><Field label="Показывать ответ"><Select value={p.when||''} onChange={v=>patch(n=>{const keep={once:n.data.params.once,locked:n.data.params.locked,lockText:n.data.params.lockText,check:n.data.params.check,checkName:n.data.params.checkName,checkBase:n.data.params.checkBase,checkVar:n.data.params.checkVar,checkPer:n.data.params.checkPer};const d=v?defaultParams('condition',v):{};delete d.test;n.data.params=Object.fromEntries(Object.entries(v?{...keep,when:v,...d}:keep).filter(([,x])=>x!==undefined));if(!v)n.data.extra=[];})} options={[['','Всегда'],...Object.entries(CONDITIONS).map(([k,d])=>[k,'Только если: '+d.label.toLowerCase()])]}/></Field>
      {def&&<>{fields(def)}<Extras node={node} patch={patch} ctx={ctx}/><CheckRow label="Наоборот: показывать, если условие НЕ выполнено" checked={!!p.invert} onChange={v=>update('invert',v)}/>
        <CheckRow label="Показывать запертым" hint="Ответ виден серым и не выбирается, пока условие не выполнено" checked={!!p.locked} onChange={v=>patch(n=>{n.data.params.locked=v;if(v&&!n.data.params.lockText)n.data.params.lockText=`нужно: ${(names[p.when]||'').toLowerCase()} ${describeParams('condition',{...p,test:p.when},{quest:id=>ctx.quests.find(q=>q.id===id)?.title})}`.trim();})}/>
        {p.locked&&<Field label="Подпись к запертому ответу"><input value={p.lockText||''} onChange={e=>update('lockText',e.target.value)}/></Field>}</>}
      <div className="inspector-section"><h4>ПАМЯТЬ</h4><CheckRow label="Только один раз" hint="После выбора ответ пропадает навсегда. Уже выбранные ответы в игре выглядят бледнее." checked={!!p.once} onChange={v=>update('once',v)}/></div>
      <div className="inspector-section"><h4>ПРОВЕРКА НАВЫКА</h4><CheckRow label="Это проверка с шансом" hint="У ответа появятся выходы «успех» и «провал». Игрок видит шанс: [Убеждение 60%]." checked={!!p.check} onChange={v=>patch((n,g)=>{Object.assign(n.data.params,v?{check:true,checkName:n.data.params.checkName||'Убеждение',checkBase:n.data.params.checkBase??50,checkVar:n.data.params.checkVar||'',checkPer:n.data.params.checkPer??5}:{check:false});
          // The existing link becomes «успех»; switching the check off turns «успех» back into a plain link and drops «провал».
          if(g){for(const e of g.edges)if(e.source===n.id){if(v&&e.port==='next')e.port='yes';if(!v&&e.port==='yes')e.port='next';}if(!v)g.edges=g.edges.filter(e=>!(e.source===n.id&&e.port==='no'));}})}/>
        {p.check&&<><div className="field-grid"><Field label="Название"><input value={p.checkName||''} onChange={e=>update('checkName',e.target.value)}/></Field><Field label="Базовый шанс, %"><input type="number" min="1" max="99" value={p.checkBase??50} onChange={e=>update('checkBase',Number(e.target.value))}/></Field>
          <Field label="Навык"><Select value={p.checkSkill||''} onChange={v=>update('checkSkill',v)} options={[['','без навыка'],...ctx.skills.map(k=>[k.id,k.name])]}/></Field><Field label="% за уровень навыка"><input type="number" value={p.checkSkillPer??10} onChange={e=>update('checkSkillPer',Number(e.target.value))}/></Field>
          <Field label="Бонус от переменной"><input list="var-names" placeholder="необязательно" value={p.checkVar||''} onChange={e=>update('checkVar',e.target.value)}/><datalist id="var-names">{ctx.vars.map(x=><option key={x} value={x}/>)}</datalist></Field><Field label="% за единицу"><input type="number" value={p.checkPer??5} onChange={e=>update('checkPer',Number(e.target.value))}/></Field></div>
          <p className="muted">Шанс = базовый + навык × % за уровень + переменная × % за единицу, от 5 до 95 %. Если не задать название, показывается название навыка.</p></>}</div></>;}
  if(node.kind==='jump'){const target=p.npc?ctx.project.npcs.find(x=>x.id===p.npc):ctx.npc;
    return <><Field label="К какому персонажу"><Select value={p.npc||''} onChange={v=>patch(n=>{n.data.params={npc:v,node:''};})} options={[['','Этот же персонаж'],...ctx.project.npcs.filter(x=>x.id!==ctx.npc.id).map(x=>[x.id,x.name||'Без имени'])]}/></Field>
      <Field label="Куда перейти"><Select value={p.node||''} onChange={v=>update('node',v)} options={[['','Выберите реплику или условие'],...(target?.dialogue.nodes.filter(n=>['npc','condition'].includes(n.kind)).map(n=>[n.id,`${n.data.title}: ${(n.data.text||summary(n)).slice(0,40)}`])||[])]}/></Field>
      <div className="tip">Разговор продолжится в выбранном месте. У другого персонажа реплики по-прежнему говорит тот, с кем разговаривает игрок, — так удобно делать общие куски («торг», «слухи»).</div></>;}
  if(node.kind==='delay')return <Field label="Задержка в тиках" hint="20 тиков = 1 секунда"><input type="number" min="1" max="72000" value={p.ticks} onChange={e=>update('ticks',Number(e.target.value))}/></Field>;
  if(node.kind==='condition'){const def=CONDITIONS[p.test];
    return <><ConditionFields test={p.test} params={p} ctx={ctx} onTest={v=>patch(n=>{const join=n.data.params.join;n.data.params={...defaultParams('condition',v),...(join?{join}:{})};})} update={update}/>
      <Extras node={node} patch={patch} ctx={ctx}/>
      <div className="tip">Выход «да» срабатывает, если условие выполнено. «Нет» — в остальных случаях.{def?.tip&&' '+def.tip}{def&&!def.simulated&&' В предпросмотре это условие отмечается вручную.'}</div></>;}
  if(node.kind==='action'){const def=ACTIONS[p.action];
    const options=Object.entries(ACTIONS).filter(([,d])=>tab==='behavior'||!d.behaviorOnly).map(([k,d])=>[k,d.label]);
    return <><Field label="Что сделать"><Select value={p.action} onChange={v=>patch(n=>n.data.params=defaultParams('action',v))} options={options}/></Field>
      {def&&(xyz(def.fields)&&def.fields.length?<div className="field-grid three">{fields(def)}</div>:fields(def))}{def?.tip&&<div className="tip">{def.tip}</div>}</>;}
  return null;
}
function QuestInspector({quest:q,project,patch}){return <><div className="type-badge gold">Задание</div><Field label="Тип задания"><Select value={q.type||'side'} onChange={v=>patch(n=>n.type=v)} options={[["main","Основное"],["side","Дополнительное"]]}/></Field><Field label="Название"><input value={q.title} onChange={e=>patch(n=>n.title=e.target.value)}/></Field><Field label="Описание"><textarea rows="3" value={q.description} onChange={e=>patch(n=>n.description=e.target.value)}/></Field><Field label="Персонаж"><Select value={q.npcId} onChange={v=>patch(n=>n.npcId=v)} options={project.npcs.map(n=>[n.id,n.name])}/></Field><div className="inspector-section"><h4>ЦЕЛЬ ЗАДАНИЯ</h4><Field label="Тип цели"><Select value={q.objective.kind} onChange={v=>patch(n=>{n.objective.kind=v;n.objective.target={collect:'minecraft:apple',kill:'minecraft:zombie',talk:'',visit:''}[v];})} options={[["collect","Собрать предметы"],["talk","Поговорить"],["kill","Победить существ"],["visit","Дойти до места"]]}/></Field><Objective q={q} project={project} patch={patch}/></div><div className="inspector-section"><h4>НАГРАДА</h4><Field label="Предмет"><input value={q.reward.item} onChange={e=>patch(n=>n.reward.item=e.target.value)}/></Field><div className="field-grid"><Field label="Количество"><input type="number" min="0" value={q.reward.count} onChange={e=>patch(n=>n.reward.count=Number(e.target.value))}/></Field><Field label="Опыт"><input type="number" min="0" value={q.reward.xp} onChange={e=>patch(n=>n.reward.xp=Number(e.target.value))}/></Field></div><Field label="Очки навыков" hint="Игрок распределит их в окне персонажа (K)"><input type="number" min="0" max="100" value={q.reward.skillPoints??0} onChange={e=>patch(n=>n.reward.skillPoints=Number(e.target.value))}/></Field></div><Field label="Следующее задание"><Select value={q.nextQuestId||''} onChange={v=>patch(n=>n.nextQuestId=v||null)} options={[["","Завершить цепочку"],...project.quests.filter(x=>x.id!==q.id).map(x=>[x.id,x.title])]}/></Field></>;}

const MARKUP_COLORS={красный:'#e06666',red:'#e06666',золотой:'#e0b050',gold:'#e0b050',жёлтый:'#e6d25a',желтый:'#e6d25a',yellow:'#e6d25a',зелёный:'#7fd18b',зеленый:'#7fd18b',green:'#7fd18b',голубой:'#6fd6e0',aqua:'#6fd6e0',синий:'#7f9cf5',blue:'#7f9cf5',фиолетовый:'#d58ce6',purple:'#d58ce6',серый:'#9aa3ae',gray:'#9aa3ae',белый:'#ffffff',white:'#ffffff'};
/** Same markup as in the game: *курсив*, **жирный**, [цвет]…[/]. */
function Markup({text}){
  const parts=[];let run='',bold=false,italic=false;const colors=[];
  const flush=()=>{if(run){parts.push(<span key={parts.length} style={{fontWeight:bold?700:undefined,fontStyle:italic?'italic':undefined,color:colors.at(-1)}}>{run}</span>);run='';}};
  for(let i=0;i<text.length;){
    if(text[i]==='*'){flush();if(text[i+1]==='*'){bold=!bold;i+=2;}else{italic=!italic;i++;}continue;}
    if(text[i]==='['){const end=text.indexOf(']',i);if(end>i){const tag=text.slice(i+1,end).trim().toLowerCase();if(tag==='/'){flush();colors.pop();i=end+1;continue;}if(MARKUP_COLORS[tag]){flush();colors.push(MARKUP_COLORS[tag]);i=end+1;continue;}}}
    run+=text[i];i++;
  }
  flush();return <>{parts}</>;
}
/** Conditions the preview cannot know (items, weather, chance…) are ticked by hand; key = block id or "id#2" for extras. */
function manualChecks(project){
  const out=[];
  for(const x of project.npcs)for(const n of x.dialogue.nodes){
    const primary=n.kind==='condition'?n.data.params.test:n.kind==='player'?n.data.params.when:null;if(!primary)continue;
    const all=[{...n.data.params,test:primary},...(n.data.extra||[])];
    all.forEach((c,i)=>{if(!CONDITIONS[c.test]||CONDITIONS[c.test].simulated)return;
      out.push({key:i?`${n.id}#${i+1}`:n.id,label:`${x.name}: ${n.kind==='player'?`ответ «${n.data.text.slice(0,24)}» — `:''}${names[c.test]} ${describeParams('condition',c)}`});});
  }
  return out;
}
/** Side panel that plays the dialogue like the game and follows it on the canvas. Never changes the project. */
function Preview({project,npc,onClose,onAt,onSelect}){
  const [talkerId]=useState(npc.id);
  const talker=project.npcs.find(n=>n.id===talkerId)||npc;
  const graphOf=id=>project.npcs.find(n=>n.id===id)?.dialogue;
  const ownerOf=g=>project.npcs.find(n=>n.dialogue===g)?.id;
  const flags=projectFlags(project),vars=projectVars(project),manual=manualChecks(project);
  const [state,setState]=useState(()=>({health:talker.stats.health,active:[],finished:[],failed:[],ready:[],flags:[],vars:{},seen:[],answers:{},
    skills:Object.fromEntries(project.skills.list.map(k=>[k.id,k.start])),points:project.skills.startPoints}));
  const skillMax=id=>project.skills.list.find(k=>k.id===id)?.max;
  const [view,setView]=useState(null),[log,setLog]=useState([]),[checkMode,setCheckMode]=useState('random');
  const bottom=useRef(null);
  useEffect(()=>{bottom.current?.scrollIntoView({block:'end'});},[log,view]);
  const speakerOf=line=>{const sp=line.data.params.speaker;if(sp==='narrator')return {narration:true};const who=(sp&&project.npcs.find(n=>n.id===sp))||talker;return {name:who.name,color:who.appearance.accent};};
  const advance=(owner,at,s,entries)=>{
    let g=graphOf(owner),steps=0;
    while(at&&steps++<100){
      const n=g?.nodes.find(x=>x.id===at);if(!n)break;
      if(n.kind==='npc'&&passiveFails(n,s)){
        entries.push({kind:'info',text:`Пассивная проверка не пройдена: ${skillName(project,n.data.params.passiveSkill)} ${n.data.params.passiveValue}`,owner,nodeId:n.id});
        at=g.edges.find(e=>e.source===n.id&&g.nodes.find(x=>x.id===e.target)?.kind!=='player')?.target;continue;
      }
      if(n.kind==='npc'){
        const r=dialogueStep(g,n.id,s);s=r.state;const sp=speakerOf(n),passive=n.data.params.passiveSkill?`[${skillName(project,n.data.params.passiveSkill)}] `:'';
        entries.push({kind:sp.narration?'narration':'npc',name:sp.name,color:sp.color,text:passive+fillText(lineText(n),s,talker.name),owner,nodeId:n.id});
        setState(s);setLog(l=>[...l,...entries]);setView({owner,line:n,options:answerOptions(g,n,s)});onAt(owner,n.id);return;
      }
      if(!['condition','action','jump','player'].includes(n.kind))break;
      const r=dialogueStep(g,n.id,s,{graphOf,checkMode,skillMax});s=r.state;
      if(n.kind==='action')entries.push({kind:'info',text:`Действие: ${summary(n)}${r.note==='notReady'?' — цель ещё не выполнена':''}`,owner,nodeId:n.id});
      if(r.note?.startsWith('check:')){const [,res,ch]=r.note.split(':');entries.push({kind:'info',text:`[${n.data.params.checkName||(n.data.params.checkSkill&&skillName(project,n.data.params.checkSkill))||'Проверка'} ${ch}%] ${res==='success'?'Успех':'Провал'}`,owner,nodeId:n.id});}
      if(n.kind==='jump'){const o=ownerOf(r.graph);if(o)owner=o;g=r.graph;entries.push({kind:'info',text:`Переход${o&&o!==talker.id?` в диалог «${project.npcs.find(x=>x.id===o)?.name}»`:''}`,owner,nodeId:n.id});}
      at=r.next[0];
    }
    entries.push({kind:'info',text:steps>=100?'Остановлено: больше 100 переходов подряд — проверьте циклы':'Разговор завершён'});
    setState(s);setLog(l=>[...l,...entries]);setView({owner,line:null,options:[],ended:true});onAt(owner,null);
  };
  const start=()=>{setLog([]);advance(talker.id,talker.dialogue.startNodeId,state,[]);};
  const choose=o=>{if(o.locked||!view)return;advance(view.owner,o.node.id,state,[{kind:'player',text:o.node.data.text,owner:view.owner,nodeId:o.node.id}]);};
  const goOn=()=>{const g=graphOf(view.owner),e=g.edges.find(e=>e.source===view.line.id);advance(view.owner,e?.target,state,[]);};
  const setQuest=(q,v)=>setState(s=>({...s,active:[...s.active.filter(id=>id!==q.id),...(v==='active'||v==='ready'?[q.id]:[])],ready:[...s.ready.filter(id=>id!==q.id),...(v==='ready'?[q.id]:[])],finished:[...s.finished.filter(id=>id!==q.id),...(v==='finished'?[q.id]:[])],failed:[...(s.failed||[]).filter(id=>id!==q.id),...(v==='failed'?[q.id]:[])]}));
  return <aside className="preview-drawer">
    <div className="drawer-head"><div><span className="eyebrow">ПРЕДПРОСМОТР</span><h2>Разговор с {talker.name}</h2></div><button className="icon-button" onClick={onClose}><X size={18}/></button></div>
    <div className="drawer-log">
      {!log.length&&<p className="muted">Задайте тестовое состояние ниже и нажмите «Начать». Текущий блок подсвечивается на полотне; щелчок по реплике выделяет её блок.</p>}
      {log.map((e,i)=><div key={i} className={`log-entry ${e.kind}`} onClick={()=>e.nodeId&&onSelect(e.owner,e.nodeId)}>
        {e.kind==='npc'&&<><b style={{color:e.color}}>{e.name?.toUpperCase()}</b> — «<Markup text={e.text}/>»</>}
        {e.kind==='narration'&&<i><Markup text={e.text}/></i>}
        {e.kind==='player'&&<><b>ВЫ</b> — <Markup text={e.text}/></>}
        {e.kind==='info'&&<span>{e.text}</span>}
      </div>)}
      {view?.line&&<div className="drawer-answers">{view.options.length?view.options.map((o,i)=><button key={o.node.id} className={`${o.chosen?'chosen':''} ${o.locked?'locked':''}`} disabled={!!o.locked} onClick={()=>choose(o)}>
        <span>{i+1}.</span>{o.require&&<em>[{skillName(project,o.require.skill)} {o.require.value}]</em>}{o.chance!=null&&<em>[{o.node.data.params.checkName||(o.node.data.params.checkSkill&&skillName(project,o.node.data.params.checkSkill))||'Проверка'} {o.chance}%]</em>}<Markup text={o.node.data.text}/>{o.locked&&<small>({o.locked})</small>}{o.chosen&&!o.locked&&<Eye size={12}/>}</button>)
        :view.line&&graphOf(view.owner).edges.some(e=>e.source===view.line.id)?<button onClick={goOn}>Продолжить<ArrowRight size={14}/></button>:<button onClick={()=>{setView(v=>({...v,line:null,ended:true}));setLog(l=>[...l,{kind:'info',text:'Разговор завершён'}]);onAt(view.owner,null);}}>Закончить разговор</button>}</div>}
      <div ref={bottom}/>
    </div>
    <div className="drawer-actions"><button className="primary" onClick={start}><Play size={14}/>{log.length?'Начать заново':'Начать'}</button>
      <Select value={checkMode} onChange={setCheckMode} options={[['random','Проверки: случайно, как в игре'],['success','Проверки: всегда успех'],['fail','Проверки: всегда провал']]}/></div>
    <details className="drawer-state"><summary>Тестовое состояние игрока</summary>
      <Field label="Здоровье NPC"><input type="number" value={state.health} onChange={e=>setState(s=>({...s,health:Number(e.target.value)}))}/></Field>
      {project.quests.length>0&&<h4>ЗАДАНИЯ</h4>}{project.quests.map(q=><Field key={q.id} label={q.title}><Select value={(state.failed||[]).includes(q.id)?'failed':state.finished.includes(q.id)?'finished':state.ready.includes(q.id)?'ready':state.active.includes(q.id)?'active':'none'} onChange={v=>setQuest(q,v)} options={[["none","Не принято"],["active","Активно, цель не выполнена"],["ready","Активно, цель выполнена"],["finished","Сдано"],["failed","Провалено"]]}/></Field>)}
      {project.skills.list.length>0&&<><h4>НАВЫКИ</h4><div className="field-grid">{project.skills.list.map(k=><Field key={k.id} label={k.name}><input type="number" min="0" max={k.max} value={state.skills[k.id]??k.start} onChange={e=>setState(s=>({...s,skills:{...s.skills,[k.id]:Number(e.target.value)}}))}/></Field>)}</div><p className="muted">Свободных очков: {state.points}</p></>}
      {vars.length>0&&<><h4>ПЕРЕМЕННЫЕ</h4><div className="field-grid">{vars.map(v=><Field key={v} label={v}><input type="number" value={state.vars[v]??0} onChange={e=>setState(s=>({...s,vars:{...s.vars,[v]:Number(e.target.value)}}))}/></Field>)}</div></>}
      {flags.length>0&&<><h4>ОТМЕТКИ</h4>{flags.map(f=><label key={f} className="flag-toggle"><input type="checkbox" checked={state.flags.includes(f)} onChange={e=>setState(s=>({...s,flags:e.target.checked?[...s.flags,f]:s.flags.filter(x=>x!==f)}))}/>{f}</label>)}</>}
      {manual.length>0&&<><h4>ДРУГИЕ УСЛОВИЯ</h4>{manual.map(m=><label key={m.key} className="flag-toggle"><input type="checkbox" checked={!!state.answers[m.key]} onChange={e=>setState(s=>({...s,answers:{...s.answers,[m.key]:e.target.checked}}))}/>{m.label}</label>)}</>}
      <h4>ПАМЯТЬ</h4><p className="muted">Игрок видел или выбирал: {state.seen.length}. <button className="link-button" onClick={()=>setState(s=>({...s,seen:[]}))}>Забыть всё</button></p>
    </details>
  </aside>;
}
/** The dialogue as numbered text: proofread, edit lines in place, search and replace across the project. */
function ScriptView({project,npc,edit,notify,onClose,onGo}){
  const [find,setFind]=useState(''),[repl,setRepl]=useState(''),[caseSensitive,setCaseSensitive]=useState(false);
  const g=npc.dialogue,order=scriptOrder(g),num=new Map(order.map(o=>[o.node.id,o.number]));
  const count=countMatches(project,find,caseSensitive);
  const patchNode=(id,fn)=>edit(p=>{const n=p.npcs.find(x=>x.id===npc.id).dialogue.nodes.find(x=>x.id===id);if(n)fn(n);});
  const links=n=>g.edges.filter(e=>e.source===n.id).map(e=><button key={e.id} className="script-link" onClick={()=>onGo(e.target)}>{e.port==='yes'?(n.kind==='player'?'успех ':'да '):e.port==='no'?(n.kind==='player'?'провал ':'нет '):''}→ {num.get(e.target)??'?'}</button>);
  const hit=t=>find&&(caseSensitive?t.includes(find):t.toLowerCase().includes(find.toLowerCase()));
  const who=n=>{const sp=n.data.params.speaker;return sp==='narrator'?'РАССКАЗЧИК':(sp&&project.npcs.find(x=>x.id===sp)?.name||npc.name).toUpperCase();};
  const rows=t=>Math.min(8,Math.max(1,Math.ceil(t.length/70)));
  return <div className="modal-backdrop"><section className="modal script-modal">
    <div className="modal-header"><div><span className="eyebrow">СЦЕНАРИЙ</span><h2>{npc.name}: весь диалог текстом</h2></div><button className="icon-button" onClick={onClose}><X size={18}/></button></div>
    <div className="script-find"><Search size={14}/><input placeholder="Найти во всём проекте" value={find} onChange={e=>setFind(e.target.value)}/><input placeholder="Заменить на" value={repl} onChange={e=>setRepl(e.target.value)}/>
      <label className="flag-toggle"><input type="checkbox" checked={caseSensitive} onChange={e=>setCaseSensitive(e.target.checked)}/>Аа</label>
      <span className="muted">{find?`найдено: ${count}`:''}</span>
      <button disabled={!count} onClick={()=>{let n=0;edit(p=>{n=replaceAll(p,find,repl,caseSensitive);});notify(`Заменено: ${n}. Ctrl+Z отменит`);}}><Replace size={14}/>Заменить всё</button></div>
    <div className="script-body">{order.map(({node:n,number})=><div key={n.id} className={`script-row ${n.kind} ${hit([n.data.text,...(n.data.variants||[])].join(' '))?'hit':''}`}>
      <button className="script-num" title="Показать на полотне" onClick={()=>onGo(n.id)}>{number}</button>
      <div className="script-main">
        {n.kind==='npc'&&<><b>{who(n)}</b>{g.startNodeId===n.id&&<span className="script-start">СТАРТ</span>}<textarea rows={rows(n.data.text)} value={n.data.text} onChange={e=>patchNode(n.id,x=>x.data.text=e.target.value)}/>
          {(n.data.variants||[]).map((v,i)=><textarea key={i} className="variant-text" rows={rows(v)} value={v} onChange={e=>patchNode(n.id,x=>x.data.variants[i]=e.target.value)}/>)}</>}
        {n.kind==='player'&&<><b>ВЫ</b>{n.data.params.when&&<span className="script-tag">если: {names[n.data.params.when]}</span>}{n.data.params.once&&<span className="script-tag">один раз</span>}{n.data.params.check&&<span className="script-tag">{n.data.params.checkName} {n.data.params.checkBase}%</span>}<textarea rows={rows(n.data.text)} value={n.data.text} onChange={e=>patchNode(n.id,x=>x.data.text=e.target.value)}/></>}
        {['condition','action','end','jump'].includes(n.kind)&&<span className="script-logic">{n.kind==='condition'?'Условие: ':n.kind==='action'?'':n.kind==='jump'?'Переход ':''}{n.kind==='end'?'Конец разговора':n.kind==='jump'?(n.data.params.npc?`к «${project.npcs.find(x=>x.id===n.data.params.npc)?.name}»`:'')+'':summary(n)}</span>}
        <div className="script-links">{links(n)}</div>
      </div></div>)}</div>
  </section></div>;
}
function Datalists(){return <>
  <datalist id="item-list">{ITEMS.map(x=><option key={x} value={x}/>)}</datalist>
  <datalist id="sound-list">{SOUNDS.map(x=><option key={x} value={x}/>)}</datalist>
  <datalist id="particle-list">{PARTICLES.map(x=><option key={x} value={x}/>)}</datalist>
  <datalist id="skin-list">{SKINS.map(x=><option key={x} value={x}/>)}</datalist>
  <datalist id="mob-list">{MOBS.map(x=><option key={x} value={x}/>)}</datalist></>;}

function Section({title,children,hint}){return <section className="form-section"><h3>{title}</h3>{hint&&<p className="muted">{hint}</p>}{children}</section>;}
function CheckRow({label,checked,onChange,hint}){return <label className="check-row"><input type="checkbox" checked={checked} onChange={e=>onChange(e.target.checked)}/><span>{label}{hint&&<small>{hint}</small>}</span></label>;}
function Num({label,value,onChange,min,max,step,hint}){return <Field label={label} hint={hint}><input type="number" min={min} max={max} step={step} value={value} onChange={e=>onChange(Number(e.target.value))}/></Field>;}
function Text_({label,value,onChange,list,hint,placeholder}){return <Field label={label} hint={hint}><input list={list} placeholder={placeholder} value={value} onChange={e=>onChange(e.target.value)}/></Field>;}

function CharacterPage({npc,canDelete,patchNpc,onDelete}){
  const a=npc.appearance,set=fn=>patchNpc(fn),known=MODELS.some(([id])=>id===a.model);
  return <div className="character-page"><div className="character-card"><span className="eyebrow">КАРТОЧКА ПЕРСОНАЖА</span><div className="avatar-stage"><Avatar npc={npc}/><div className="avatar-shadow"/></div><h2>{npc.name}</h2><p>{npc.role}</p><small>Условный аватар · {a.model==='player'?'модель игрока':MODELS.find(([id])=>id===a.model)?.[1]||a.model}</small></div>
  <div className="character-form">
    <Section title="Основное" hint="Персонаж, вокруг которого строится история.">
      <Field label="Имя"><input value={npc.name} onChange={e=>set(n=>n.name=e.target.value)}/></Field>
      <Field label="Роль или описание"><input value={npc.role} onChange={e=>set(n=>n.role=e.target.value)}/></Field>
      <div className="field-grid"><Num label="Здоровье" min="1" max="100000" value={npc.stats.health} onChange={v=>set(n=>n.stats.health=v)} hint="В Minecraft максимум 1024"/><Num label="Скорость" min="0" max="10" step="0.05" value={npc.stats.speed} onChange={v=>set(n=>n.stats.speed=v)} hint="0.25 — шаг игрока, 0 — не ходит"/></div>
      <Field label="Цвет имени и рамки"><input className="color-input" type="color" value={a.accent} onChange={e=>set(n=>n.appearance.accent=e.target.value)}/></Field>
    </Section>
    <Section title="Внешность">
      <Field label="Модель"><Select value={known?a.model:'__custom'} onChange={v=>set(n=>n.appearance.model=v==='__custom'?'minecraft:':v)} options={[...MODELS,['__custom','Другой моб…']]}/></Field>
      {!known&&<Text_ label="ID моба" value={a.model} onChange={v=>set(n=>n.appearance.model=v)} hint="Любое живое существо, например minecraft:camel"/>}
      {a.model==='player'?<><Text_ label="Скин" list="skin-list" value={a.skin} onChange={v=>set(n=>n.appearance.skin=v)} hint="Встроенные: steve, alex, ari, efe, kai, makena, noor, sunny, zuri — или путь к текстуре из ресурс-пака"/>
        <CheckRow label="Тонкие руки" hint="Для скинов в стиле Alex" checked={a.slim} onChange={v=>set(n=>n.appearance.slim=v)}/></>
        :<p className="muted">Для мобов скин не используется.</p>}
      <p className="muted">Хитбокс — как у выбранной модели: у кошки маленький, у голема большой.</p>
      <CheckRow label="Невидимый" hint="Модель, снаряжение и тень не видны. С NPC можно говорить и торговать — например, «голос» у двери или невидимый страж" checked={!!a.invisible} onChange={v=>set(n=>n.appearance.invisible=v)}/>
      <CheckRow label="Скрыть имя" hint="Без имени и значков над головой. Игроки в творческом режиме имя всё равно видят" checked={!!a.hideName} onChange={v=>set(n=>n.appearance.hideName=v)}/>
    </Section>
    <Section title="Снаряжение" hint="Предметы в руках и броня. При смерти не выпадают.">
      <div className="field-grid">{SLOTS.map(([slot,label])=><Text_ key={slot} label={label} list="item-list" placeholder="пусто" value={npc.equipment[slot]} onChange={v=>set(n=>n.equipment[slot]=v)}/>)}</div>
    </Section>
    <Section title="Выживание">
      <CheckRow label="Неуязвим" hint="Урон не проходит, но событие «Получен урон» срабатывает. Убрать NPC: /npcstudio remove" checked={npc.life.invulnerable} onChange={v=>set(n=>n.life.invulnerable=v)}/>
      <CheckRow label="Возрождаться после смерти" hint="Появляется снова на своём месте" checked={npc.life.respawn} onChange={v=>set(n=>n.life.respawn=v)}/>
      {npc.life.respawn&&<Num label="Через, секунд" min="1" max="3600" value={npc.life.respawnDelay} onChange={v=>set(n=>n.life.respawnDelay=v)}/>}
    </Section>
    <Section title="Движение">
      <CheckRow label="Полностью неподвижен (статуя)" hint="Не ходит, не падает, не поворачивается и не сдвигается от толчков. Перенос действием разрешён." checked={npc.movement.frozen} onChange={v=>set(n=>n.movement.frozen=v)}/>
      <Field label="Твёрдость хитбокса"><Select value={npc.movement.collision} onChange={v=>set(n=>n.movement.collision=v)} options={[["pushable","Обычный — можно толкать"],["solid","Твёрдый — нельзя пройти или толкнуть"],["ghost","Проходимый — можно пройти насквозь"]]}/></Field>
      <Field label="Как ведёт себя"><Select value={npc.movement.mode} onChange={v=>set(n=>n.movement.mode=v)} options={[['stand','Стоит на месте'],['wander','Бродит рядом с домом'],['patrol','Ходит по маршруту']]}/></Field>
      {npc.movement.mode==='wander'&&<Num label="Радиус, блоков" min="1" max="64" value={npc.movement.radius} onChange={v=>set(n=>n.movement.radius=v)}/>}
      {npc.movement.mode==='patrol'&&<div className="tip">У каждого NPC свой маршрут, маршруты друг другу не мешают. Точки ставятся в игре: встаньте в нужное место и выполните /npcstudio route add {'<имя>'} (без имени — для ближайшего NPC). Посмотреть — route show {'<имя>'}, очистить — route clear {'<имя>'}.</div>}
      <p className="muted">«Дом» — место, где NPC поставили командой. Во время разговора и торговли NPC стоит.</p>
    </Section>
    <Section title="Звуки" hint="Пусто — звук по умолчанию (для фонового — тишина).">
      <div className="field-grid"><Text_ label="Фоновый звук" list="sound-list" value={npc.sounds.ambient} onChange={v=>set(n=>n.sounds.ambient=v)}/><Num label="Примерно раз в, секунд" min="1" max="600" value={npc.sounds.interval} onChange={v=>set(n=>n.sounds.interval=v)}/>
      <Text_ label="При начале разговора" list="sound-list" value={npc.sounds.talk} onChange={v=>set(n=>n.sounds.talk=v)}/><Text_ label="При ударе" list="sound-list" value={npc.sounds.hurt} onChange={v=>set(n=>n.sounds.hurt=v)}/>
      <Text_ label="При смерти" list="sound-list" value={npc.sounds.death} onChange={v=>set(n=>n.sounds.death=v)}/><Text_ label="Голос при печати текста" hint="Короткий звук на каждые несколько букв в окне разговора, например minecraft:block.note_block.harp" list="sound-list" value={npc.sounds.voice||''} onChange={v=>set(n=>n.sounds.voice=v)}/></div>
    </Section>
    <Section title="Торговля" hint="Окно торговли открывает действие «Открыть торговлю» в диалоге или поведении. Если у NPC нет диалога, торговля открывается по нажатию.">
      <Num label="Пополнять запас каждые, минут" hint="0 — не пополнять" min="0" max="1440" value={npc.trade.restockMinutes} onChange={v=>set(n=>n.trade.restockMinutes=v)}/>
      {npc.trade.offers.map((o,i)=><div className="offer" key={o.id}>
        <div className="offer-head"><strong>Товар {i+1}</strong><button className="icon-button danger" title="Удалить товар" onClick={()=>set(n=>n.trade.offers.splice(i,1))}><Trash2 size={13}/></button></div>
        <div className="offer-grid">
          <Text_ label="Цена" list="item-list" value={o.buy.item} onChange={v=>set(n=>n.trade.offers[i].buy.item=v)}/><Num label="шт." min="1" max="64" value={o.buy.count} onChange={v=>set(n=>n.trade.offers[i].buy.count=v)}/>
          <Text_ label="+ вторая цена" list="item-list" placeholder="необязательно" value={o.buy2.item} onChange={v=>set(n=>n.trade.offers[i].buy2.item=v)}/><Num label="шт." min="1" max="64" value={o.buy2.count} onChange={v=>set(n=>n.trade.offers[i].buy2.count=v)}/>
          <Text_ label="Игрок получает" list="item-list" value={o.sell.item} onChange={v=>set(n=>n.trade.offers[i].sell.item=v)}/><Num label="шт." min="1" max="64" value={o.sell.count} onChange={v=>set(n=>n.trade.offers[i].sell.count=v)}/>
        </div>
        <Num label="Запас (0 — без ограничений)" min="0" max="999" value={o.stock} onChange={v=>set(n=>n.trade.offers[i].stock=v)}/>
      </div>)}
      <button onClick={()=>set(n=>n.trade.offers.push(makeOffer()))} disabled={npc.trade.offers.length>=50}><Plus size={14}/>Добавить товар</button>
    </Section>
    <button className="danger subtle" disabled={!canDelete} onClick={onDelete}><Trash2 size={14}/>Удалить персонажа</button>
  </div></div>;
}

/** The objective's own fields: what to collect/kill, whom to talk to, or which point to reach. */
function Objective({q,project,patch}){
  const o=q.objective,a=o.area,setArea=(k,v)=>patch(n=>n.objective.area[k]=v);
  if(o.kind==='talk')return <Field label="С кем поговорить" hint="Цель выполнена, когда игрок нажмёт на этого персонажа. Затем нужно вернуться к тому, кто выдал задание (или завершить задание в диалоге этого персонажа).">
    <Select value={o.target} onChange={v=>patch(n=>n.objective.target=v)} options={[["","Выберите персонажа"],...project.npcs.map(n=>[n.id,n.name||'Без имени'])]}/></Field>;
  if(o.kind==='visit')return <><div className="field-grid three">
      <Field label="X"><input type="number" value={a.x} onChange={e=>setArea('x',Number(e.target.value))}/></Field>
      <Field label="Y"><input type="number" value={a.y} onChange={e=>setArea('y',Number(e.target.value))}/></Field>
      <Field label="Z"><input type="number" value={a.z} onChange={e=>setArea('z',Number(e.target.value))}/></Field></div>
    <Field label="Радиус, блоков"><input type="number" min="1" max="256" value={a.radius} onChange={e=>setArea('radius',Number(e.target.value))}/></Field>
    <div className="tip">Координаты берутся в игре: встаньте в нужное место и выполните /npcstudio pos — координаты можно скопировать щелчком. Ещё их видно на экране F3. Работает в обычном мире (не в Незере и Энде).</div></>;
  return <><Field label={o.kind==='collect'?'Предмет':'Тип существа'}><input list={o.kind==='collect'?'item-list':'mob-list'} value={o.target} onChange={e=>patch(n=>n.objective.target=e.target.value)}/></Field>
    <Field label="Количество"><input type="number" min="1" value={o.count} onChange={e=>patch(n=>n.objective.count=Number(e.target.value))}/></Field></>;
}

/** «Навыки» tab: the project's character skills, their groups, starting values and maximums. */
function SkillsPage({project,edit}){
  const sk=project.skills,set=fn=>edit(p=>fn(p.skills));
  const groups=[...new Set(sk.list.map(k=>k.group))];
  const missing=DEFAULT_SKILLS.filter(d=>!sk.list.some(k=>k.id===d.id));
  return <div className="character-page skills-page"><div className="character-form">
    <Section title="Навыки персонажа" hint="Игрок вкладывает очки в навыки в окне персонажа — клавиша K в игре. Очки приходят из наград за задания и действия «Дать очки навыков».">
      <Num label="Свободных очков в начале игры" min="0" max="100" value={sk.startPoints} onChange={v=>set(s=>s.startPoints=v)}/>
    </Section>
    {groups.map(g=><Section key={g} title={g||'Без группы'}>
      {sk.list.map((k,i)=>k.group!==g?null:<div className="skill-row" key={k.id}>
        <div className="skill-main"><Field label="Название"><input value={k.name} onChange={e=>set(s=>s.list[i].name=e.target.value)}/></Field>
          <Field label="Группа"><input list="skill-groups" value={k.group} onChange={e=>set(s=>s.list[i].group=e.target.value)}/></Field>
          <Field label="В начале"><input type="number" min="0" max={k.max} value={k.start} onChange={e=>set(s=>s.list[i].start=Number(e.target.value))}/></Field>
          <Field label="Максимум"><input type="number" min="1" max="100" value={k.max} onChange={e=>set(s=>s.list[i].max=Number(e.target.value))}/></Field>
          <button className="icon-button danger" title="Удалить навык" onClick={()=>set(s=>s.list.splice(i,1))}><Trash2 size={14}/></button></div>
        <Field label="Описание (видно игроку в окне персонажа)"><input value={k.description} onChange={e=>set(s=>s.list[i].description=e.target.value)}/></Field>
      </div>)}
    </Section>)}
    <datalist id="skill-groups">{groups.map(g=><option key={g} value={g}/>)}</datalist>
    <div className="skills-actions"><button onClick={()=>set(s=>s.list.push({id:uid('skill'),name:'Новый навык',group:groups[0]||'Разум',description:'',start:1,max:10}))} disabled={sk.list.length>=60}><Plus size={14}/>Добавить навык</button>
      {missing.length>0&&<button onClick={()=>set(s=>s.list.push(...missing.map(d=>({...d}))))}><RotateCcw size={14}/>Вернуть стандартные ({missing.length})</button>}</div>
  </div></div>;
}

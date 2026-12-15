import {makeNpc,makeQuest,makeNode,uid} from '../shared/project.mjs';
export function upgradePolygon(p){
 if(p.npcs.some(n=>n.name==='Путник'))return p;
 const statue=p.npcs.find(n=>n.name==='Статуя');Object.assign(statue.movement,{frozen:true,collision:'solid'});
 const ghost=makeNpc('Проходимый'),traveler=makeNpc('Путник'),vanish=makeNpc('Исчезающий');
 ghost.role='Проходимый хитбокс';Object.assign(ghost.movement,{frozen:true,collision:'ghost'});
 traveler.role='Перенос после задания';Object.assign(traveler.movement,{frozen:true,collision:'solid'});
 vanish.role='Исчезновение после задания';vanish.life.respawn=true;
 p.npcs.push(ghost,traveler,vanish);
 const q=makeQuest(traveler.id);q.title='Пропуск на перемещение';q.description='Возьми у Путника бумагу и сдай её ему. Путник переместится, Исчезающий пропадёт.';q.objective.target='minecraft:paper';q.objective.count=1;q.reward={item:'',count:0,xp:0,skillPoints:0};p.quests.push(q);
 function graph(n,mode='dialogue'){
  const g=n[mode]={startNodeId:null,nodes:[],edges:[]};
  const add=(kind,text,params={})=>{const a=makeNode(mode,kind,{x:60+g.nodes.length%5*340,y:60+Math.floor(g.nodes.length/5)*220});a.data.text=text;a.data.params=params;g.nodes.push(a);if(!g.startNodeId)g.startNodeId=a.id;return a;};
  const link=(a,b,port='next')=>g.edges.push({id:uid('edge'),source:a.id,target:b.id,port});
  const chain=(...nodes)=>{nodes.slice(1).forEach((b,i)=>link(nodes[i],b));};
  return {g,add,link,chain};
 }
 {const {add,chain}=graph(ghost);const line=add('npc','Пройди сквозь меня с разных сторон. Я видимый, неподвижный, но проходимый. Нажатие правой кнопкой всё равно открывает разговор.');chain(line,add('player','Закончить проверку.'),add('end',''));}
 {const {add,chain}=graph(vanish);const line=add('npc','После сдачи «Пропуска на перемещение» Путнику я исчезну для всех игроков. Возрождение включено специально: после исчезновения я не должен вернуться.');chain(line,add('player','Исчезни сейчас (проверка действия в диалоге).'),add('action','',{action:'disappearNpc'}));chain(line,add('player','Пока.'),add('end',''));}
 {const {add,chain}=graph(traveler);const menu=add('npc','Я проверяю перенос NPC. Возьми пропуск, затем сдай его. После сдачи я окажусь на стеклянной площадке X 12, Y 100, Z 12, а Исчезающий пропадёт. Гид может отправить тебя на площадку.');
 chain(menu,add('player','Взять пропуск.',{when:'questFinished',questId:q.id,invert:true}),add('action','',{action:'startQuest',questId:q.id}),add('action','',{action:'giveItem',item:'minecraft:paper',count:1}),add('npc','Бумага выдана. Теперь сдай пропуск.'),menu);
 chain(menu,add('player','Сдать пропуск.',{when:'questReady',questId:q.id,locked:true,lockText:'Сначала возьми задание и бумагу'}),add('action','',{action:'finishQuest',questId:q.id}),add('end',''));
 chain(menu,add('player','Переместись сейчас (без задания).'),add('action','',{action:'runCommand',command:'fill 10 99 10 14 99 14 minecraft:glass'}),add('action','',{action:'moveNpc',x:12,y:100,z:12}));
 chain(menu,add('player','Пока.'),add('end',''));
 }
 for(const [n,action,flag] of [[traveler,'moveNpc','полигон_перенесён_026'],[vanish,'disappearNpc','полигон_исчез_026']]){
  const {add,chain,link}=graph(n,'behavior');const ev=add('event','',{event:'questFinished'}),condition=add('condition','',{test:'questFinished',questId:q.id}),once=add('condition','',{test:'flagSet',flag}),mark=add('action','',{action:'setFlag',flag});chain(ev,condition);link(condition,once,'yes');link(once,mark,'no');
  if(action==='moveNpc')chain(mark,add('action','',{action:'runCommand',command:'fill 10 99 10 14 99 14 minecraft:glass'}),add('action','',{action,x:12,y:100,z:12}));
  else chain(mark,add('action','',{action}));
 }
 const guide=p.npcs.find(n=>n.name==='Гид'),g=guide.dialogue,menu=g.nodes.find(n=>n.data.title==='Меню');
 const add=(kind,text,params={})=>{const n=makeNode('dialogue',kind,{x:60,y:2200+g.nodes.length*20});n.data.text=text;n.data.params=params;g.nodes.push(n);return n;};
 const link=(a,b)=>g.edges.push({id:uid('edge'),source:a.id,target:b.id,port:'next'});
 const ready=g.nodes.find(n=>n.data.title==='Расставил'),incoming=g.edges.find(e=>e.target===ready.id);let at=g.nodes.find(n=>n.id===incoming.source);g.edges=g.edges.filter(e=>e!==incoming);
 for(const [i,n] of [ghost,traveler,vanish].entries()){const action=add('action','',{action:'runCommand',command:`execute positioned ~${10+i*3} ~ ~0 run npcstudio spawn ${n.id}`});link(at,action);at=action;}
 link(at,ready);ready.data.text='Готово: 12 персонажей по кругу и 3 новых справа от меня. Всего с Гидом — 16 NPC. Новые: Проходимый, Путник и Исчезающий.';
 const answer=add('player','На площадку проверки переноса (12 100 12).');link(menu,answer);const platform=add('action','',{action:'runCommand',command:'fill 10 99 10 14 99 14 minecraft:glass'});link(answer,platform);const tp=add('action','',{action:'teleport',x:13,y:100,z:12});link(platform,tp);link(tp,add('end',''));
 const list=g.nodes.find(n=>n.data.title==='Кто здесь кто');list.data.text+=' Проходимый — проход сквозь видимого NPC. Путник — перенос и событие задания. Исчезающий — удаление без возрождения. Статуя — твёрдая и полностью неподвижная.';
 return p;
}

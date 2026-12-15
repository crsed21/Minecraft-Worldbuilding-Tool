import {makeQuest,makeNode,uid} from '../shared/project.mjs';
export function upgradeJournal(p){
 if(p.quests.some(q=>q.title==='Письмо для летописца'))return p;
 const guide=p.npcs.find(n=>n.name==='Гид'),g=guide.dialogue,menu=g.nodes.find(n=>n.data.title==='Меню');
 const main=makeQuest(guide.id);main.title='Письмо для летописца';main.type='main';main.objective.target='minecraft:paper';main.objective.count=2;main.description='Основное задание для проверки журнала. Принеси Гиду две бумаги. Нажми J, выбери задание и включи отслеживание.\n\n'+Array.from({length:14},(_,i)=>`Запись ${i+1}. Летописец собирает свидетельства о забытом королевстве. Пыльные дороги ведут к сторожевым башням, а найденные письма помогут восстановить события. Проверь отдельную прокрутку этой панели: список слева должен оставаться на месте.`).join('\n\n');main.reward={item:'minecraft:emerald',count:2,xp:10,skillPoints:1};
 const fail=makeQuest(guide.id);fail.title='Сорванная поставка';fail.type='side';fail.objective.target='minecraft:wheat';fail.objective.count=5;fail.description='Дополнительное задание для проверки вкладки проваленных. У Гида можно отменить поставку: это намеренный провал без награды. История и описание должны сохраниться.';fail.reward={item:'',count:0,xp:0,skillPoints:0};
 p.quests.push(main,fail);
 const add=(kind,text,params={})=>{const n=makeNode('dialogue',kind,{x:100+(g.nodes.length%5)*340,y:4000+Math.floor(g.nodes.length/5)*170});n.data.text=text;n.data.params=params;g.nodes.push(n);return n;};
 const chain=(...nodes)=>nodes.slice(1).forEach((b,i)=>g.edges.push({id:uid('edge'),source:nodes[i].id,target:b.id,port:'next'}));
 const page=add('npc','Журнал открывается на J. Возьми два задания, прочитай записи, отследи письмо и проверь уведомления. Письмо можно завершить, а поставку — намеренно провалить.');page.data.title='Проверка журнала 0.2.7';
 chain(menu,add('player','Проверить журнал заданий (J).'),page);
 chain(page,add('player','Взять два задания для журнала.'),add('action','',{action:'startQuest',questId:main.id}),add('action','',{action:'startQuest',questId:fail.id}),page);
 chain(page,add('player','Дай одну бумагу (обновить цель).'),add('action','',{action:'giveItem',item:'minecraft:paper',count:1}),page);
 chain(page,add('player','Сдать письмо.',{when:'questReady',questId:main.id,locked:true,lockText:'Нужны активное задание и две бумаги'}),add('action','',{action:'finishQuest',questId:main.id}),page);
 chain(page,add('player','Провалить поставку.',{when:'questActive',questId:fail.id,locked:true,lockText:'Поставка не активна'}),add('action','',{action:'failQuest',questId:fail.id}),page);
 chain(page,add('player','Назад.'),menu);return p;
}

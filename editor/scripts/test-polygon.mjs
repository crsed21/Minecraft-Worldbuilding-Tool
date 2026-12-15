import {upgradePolygon} from './polygon-026.mjs';
import {upgradeJournal} from './polygon-027.mjs';
// Builds the test pack "Полигон": one character per group of mod features, so everything can be checked in game.
// Usage: node scripts/test-polygon.mjs   -> examples/polygon.npcproj + examples/polygon.npcpack
// What to do with each character: docs/Проверка полигона.md
import fs from 'node:fs/promises';
import {createProject,makeNpc,makeNode,makeQuest,makeOffer,uid,validateProject,encodePack,defaultSkillSet} from '../shared/project.mjs';

function graph(mode='dialogue'){
  const nodes=[],edges=[];
  const add=(kind,{title,text,params,variants,extra}={})=>{
    const n=makeNode(mode,kind);
    if(title)n.data.title=title;
    if(text!==undefined)n.data.text=text;
    if(params)n.data.params=params;
    if(variants)n.data.variants=variants;
    if(extra)n.data.extra=extra;
    nodes.push(n);return n;
  };
  const edge=(s,t,port='next')=>{edges.push({id:uid('edge'),source:s.id,target:t.id,port});return t;};
  return {nodes,edges,add,edge,
    line:(title,text,params={})=>add('npc',{title,text,params}),
    reply:(text,params={})=>add('player',{title:'Ответ',text,params}),
    cond:(test,params,title)=>add('condition',{title,params:{test,...params}}),
    act:(action,params={},title,text='')=>add('action',{title:title||action,text,params:{action,...params}}),
    /** Links nodes in order; returns the first one. */
    chain:(...ns)=>{for(let i=0;i<ns.length-1;i++)edge(ns[i],ns[i+1]);return ns[0];},
    branch:(c,yes,no)=>{edge(c,yes,'yes');edge(c,no,'no');return c;},
  };
}

/** Left-to-right layered layout so every graph opens readable in the editor. */
function layout(g,starts){
  const depth=new Map(),queue=[];
  for(const s of starts){depth.set(s.id,0);queue.push(s.id);}
  while(queue.length){const at=queue.shift();for(const e of g.edges.filter(e=>e.source===at))if(!depth.has(e.target)){depth.set(e.target,depth.get(at)+1);queue.push(e.target);}}
  const rows=new Map();
  for(const n of g.nodes){if(n.kind==='note'||n.kind==='frame')continue;const d=depth.get(n.id)??0,row=rows.get(d)||0;rows.set(d,row+1);n.position={x:40+d*340,y:40+row*200};}
}
const done=(npc,g,start,mode='dialogue',extraStarts=[])=>{npc[mode]={startNodeId:mode==='dialogue'?start.id:start.id,nodes:g.nodes,edges:g.edges};layout(npc[mode],[start,...extraStarts]);};

const p=createProject();p.name='Полигон — проверка всех функций';
// Skills: the standard ten (each has card art in the mod).
p.skills=defaultSkillSet();p.skills.startPoints=3;

const npc=(name,role,accent,setup)=>{const n=makeNpc(name);n.role=role;n.appearance.accent=accent;setup?.(n);return n;};
const guide=npc('Гид','Проводник полигона','#d6aa69',n=>{n.appearance.skin='minecraft:player/steve';
  n.sounds={ambient:'',interval:20,hurt:'',death:'',talk:'minecraft:entity.villager.ambient',voice:'minecraft:block.note_block.hat'};});
const keeper=npc('Хранитель','Память, отметки, переменные','#b395ef',n=>{Object.assign(n.appearance,{skin:'minecraft:player/alex',slim:true});n.equipment.mainHand='minecraft:book';});
const master=npc('Мастер','Навыки и проверки','#74ce98',n=>{n.appearance.skin='minecraft:player/noor';n.equipment.head='minecraft:golden_helmet';});
const client=npc('Заказчик','Задания всех типов','#e7b469',n=>{n.appearance.skin='minecraft:player/efe';n.equipment.mainHand='minecraft:map';});
const courier=npc('Посыльный','Цель задания «поговорить»','#92b7ff',n=>{n.appearance.model='minecraft:villager';n.movement={mode:'wander',radius:5};n.stats={health:20,speed:0.2};});
const trader=npc('Торговец','Торговля','#d6aa69',n=>{n.appearance.model='minecraft:wandering_trader';n.equipment.mainHand='minecraft:emerald';
  n.sounds={ambient:'minecraft:entity.wandering_trader.ambient',interval:30,hurt:'',death:'',talk:'minecraft:entity.villager.trade',voice:''};
  n.trade={restockMinutes:1,offers:[
    {...makeOffer(),buy:{item:'minecraft:emerald',count:1},sell:{item:'minecraft:bread',count:4},stock:3},
    {...makeOffer(),buy:{item:'minecraft:emerald',count:2},buy2:{item:'minecraft:paper',count:3},sell:{item:'minecraft:book',count:1},stock:5},
    {...makeOffer(),buy:{item:'minecraft:iron_ingot',count:1},sell:{item:'minecraft:emerald',count:1},stock:5},
    {...makeOffer(),buy:{item:'minecraft:emerald',count:5},sell:{item:'minecraft:diamond',count:1},stock:1}]};});
const guard=npc('Стражник','Маршрут, бой, возрождение','#ff7b6e',n=>{n.appearance.skin='minecraft:player/kai';
  n.stats={health:30,speed:0.3};n.movement={mode:'patrol',radius:8};n.life={invulnerable:false,respawn:true,respawnDelay:5};
  Object.assign(n.equipment,{mainHand:'minecraft:iron_sword',offHand:'minecraft:shield',head:'minecraft:iron_helmet',chest:'minecraft:iron_chestplate',legs:'minecraft:iron_leggings',feet:'minecraft:iron_boots'});
  n.sounds={ambient:'',interval:20,hurt:'minecraft:entity.iron_golem.hurt',death:'minecraft:entity.player.death',talk:'minecraft:block.anvil.use',voice:''};});
const tramp=npc('Бродяга','Прогулка, следование, фоновый звук','#8fbf6a',n=>{n.appearance.model='minecraft:zombie';n.equipment.head='minecraft:carved_pumpkin';
  n.movement={mode:'wander',radius:6};n.stats={health:20,speed:0.3};
  n.sounds={ambient:'minecraft:entity.zombie.ambient',interval:5,hurt:'',death:'',talk:'minecraft:entity.zombie.ambient',voice:''};});
const statue=npc('Статуя','Поведение: все события','#a5adb9',n=>{n.appearance.model='minecraft:iron_golem';n.stats={health:100,speed:0};n.movement={mode:'stand',radius:8,frozen:true,collision:'solid'};n.life={invulnerable:true,respawn:false,respawnDelay:30};});
const mage=npc('Маг','Действия с миром и предметами','#c38cff',n=>{n.appearance.model='minecraft:witch';n.equipment.mainHand='minecraft:potion';
  n.sounds={ambient:'minecraft:entity.witch.ambient',interval:25,hurt:'minecraft:entity.witch.hurt',death:'',talk:'minecraft:entity.witch.celebrate',voice:''};});
const cat=npc('Кот','Модель животного, поведение по клику','#e7b469',n=>{n.appearance.model='minecraft:cat';n.stats={health:10,speed:0.3};n.movement={mode:'wander',radius:4};
  n.sounds={ambient:'minecraft:entity.cat.ambient',interval:8,hurt:'',death:'',talk:'',voice:''};});
const skeleton=npc('Скелет','Переходы между диалогами','#e8e2d0',n=>{n.appearance.model='minecraft:skeleton';n.stats={health:20,speed:0};
  Object.assign(n.equipment,{mainHand:'minecraft:bow',head:'minecraft:golden_helmet'});});
const ghost=npc('Призрак','Невидимая модель','#9fd3e6',n=>{n.appearance.skin='minecraft:player/zuri';n.appearance.invisible=true;n.stats={health:20,speed:0};});
p.npcs=[guide,keeper,master,client,courier,trader,guard,tramp,statue,mage,cat,skeleton,ghost];

// ------------------------------------------------------------------ задания
const quest=(owner,props)=>{const q=makeQuest(owner.id);Object.assign(q,props);return q;};
const qBread=quest(client,{title:'Хлеб',description:'Принеси Заказчику 3 хлеба (купить можно у Торговца).',objective:{kind:'collect',target:'minecraft:bread',count:3,area:{x:0,y:64,z:0,radius:5}},
  reward:{item:'minecraft:emerald',count:3,xp:20,skillPoints:1},position:{x:60,y:60}});
const qWheat=quest(client,{title:'Пшеница (цепочка)',description:'Выдаётся сама после «Хлеба». Принеси 5 пшеницы.',objective:{kind:'collect',target:'minecraft:wheat',count:5,area:{x:0,y:64,z:0,radius:5}},
  reward:{item:'minecraft:iron_ingot',count:2,xp:10,skillPoints:0},position:{x:420,y:60}});
qBread.nextQuestId=qWheat.id;
const qHunt=quest(client,{title:'Охота',description:'Победи двух куриц.',objective:{kind:'kill',target:'chicken',count:2,area:{x:0,y:64,z:0,radius:5}},
  reward:{item:'',count:0,xp:30,skillPoints:0},position:{x:60,y:260}});
const qNews=quest(client,{title:'Весточка',description:'Поговори с Посыльным.',objective:{kind:'talk',target:courier.id,count:1,area:{x:0,y:64,z:0,radius:5}},
  reward:{item:'minecraft:paper',count:3,xp:5,skillPoints:2},position:{x:60,y:460}});
const qTrip=quest(client,{title:'Путешествие',description:'Дойди до центра мира: X 0, Z 0 (в радиусе 40 блоков от высоты 70). Маг может туда телепортировать.',
  objective:{kind:'visit',target:'',count:1,area:{x:0,y:70,z:0,radius:40}},reward:{item:'minecraft:compass',count:1,xp:15,skillPoints:0},position:{x:60,y:660}});
p.quests=[qBread,qWheat,qHunt,qNews,qTrip];

const ring=p.npcs.filter(n=>n!==guide).map((n,i,all)=>{const a=i/all.length*Math.PI*2,x=Math.round(Math.cos(a)*7),z=Math.round(Math.sin(a)*7);return {n,x,z};});

// ------------------------------------------------------------------ Гид: текст, оформление, рассказчик, продолжение, переходы
let guideList,guideMenu;
{
  const g=graph();
  const menu=g.line('Меню','Привет, {player}! Я **{npc}**. Каждый персонаж полигона проверяет свою часть мода. С чего начнём?',{});
  menu.data.variants=['Снова ты, {player}! Я **{npc}**. Что проверим?','{player}, добро пожаловать на полигон. Я **{npc}**, спрашивай.'];
  guideMenu=menu;
  const back=n=>g.chain(n,menu);
  // Spawning the others with commands run at the guide's position.
  const spawnAll=g.reply('Расставь всех тестовых персонажей вокруг.');
  g.edge(menu,spawnAll);
  let at=spawnAll;
  for(const {n,x,z} of ring)at=g.edge(at,g.act('runCommand',{command:`execute positioned ~${x} ~ ~${z} run npcstudio spawn ${n.id}`},`Поставить: ${n.name}`));
  g.chain(at,back(g.line('Расставил','Готово: 12 персонажей стоят по кругу в 7 блоках от меня. Удобнее всего на ровном месте (суперплоский мир).')));
  guideList=g.line('Кто здесь кто',
    '**Хранитель** — отметки, переменные, память, условия ответов. **Мастер** — навыки, окно K, проверки. **Заказчик** — задания четырёх типов. '+
    '**Посыльный** — цель «поговорить». **Торговец** — торговля. **Стражник** — маршрут, урон, возрождение. **Бродяга** — прогулка и следование. '+
    '**Статуя** — события поведения. **Маг** — команды, телепорт, предметы, погода. **Кот** — модель животного. **Скелет** — переходы между диалогами. **Призрак** — невидимая модель.');
  g.chain(menu,g.reply('Кто здесь кто?'),back(guideList));
  const style=g.line('Оформление','Обычный текст, *курсив*, **жирный**, [красный]красный[/], [золотой]золотой[/], [зелёный]зелёный[/], [голубой]голубой[/], [фиолетовый]фиолетовый[/], [серый]серый[/]. '+
    'Пока текст печатается, слышен «голос» (щелчки). Клик или пробел — сразу весь текст.');
  const narrator=g.line('Рассказчик','*Гид откашливается и делает вид, что всё идёт по плану.* Это реплика рассказчика: курсивом и без портрета.',{speaker:'narrator'});
  const other=g.line('Чужая реплика','Гид, хватит болтать, у меня обход! (Это говорит Стражник, хотя разговор идёт с Гидом.)',{speaker:guard.id});
  const bell=g.line('Звук реплики','Слышишь колокол? У этой реплики свой звук.',{sound:'minecraft:block.bell.use'});
  const long=g.line('Длинная реплика','Очень длинная реплика, чтобы проверить перенос строк и прокрутку истории. '.repeat(6)+'Колесо мыши листает историю разговора вверх.');
  g.chain(menu,g.reply('Покажи оформление текста.'),style,narrator,other,bell,long,menu);
  const r1=g.line('Продолжение 1/3','Проверим «продолжать с места». Это часть 1 из 3. Нажмите «Продолжить», а на части 2 закройте окно (Esc) или отойдите дальше 8 блоков.');
  const r2=g.line('Продолжение 2/3','Часть 2. Теперь закройте окно и заговорите со мной снова.');
  const r3=g.line('Продолжение 3/3','Часть 3. Если после повторного разговора вы сразу попали сюда — продолжение работает.');
  g.chain(menu,g.reply('Проверим «продолжить с места».'),r1,r2,r3,menu);
  const jump=g.add('jump',{title:'К Хранителю',params:{npc:keeper.id,node:''}});
  g.chain(menu,g.reply('Перенеси меня в разговор Хранителя.'),jump);
  const sure=g.line('Убрать всех?','Убрать всех NPC полигона в радиусе 30 блоков, кроме меня? Внимание: уберутся и NPC из других пакетов рядом.');
  g.chain(menu,g.reply('Убери всех тестовых персонажей.'),sure);
  g.chain(sure,g.reply('Да, убрать.'),g.act('runCommand',{command:'kill @e[type=npcstudio:npc,distance=0.5..30]'},'Убрать NPC'),back(g.line('Убрал','Убрал. Чтобы поставить снова — «Расставь всех».')));
  g.chain(sure,g.reply('Нет, оставь.'),menu);
  g.chain(menu,g.reply('(Уйти молча)'),g.add('end',{title:'Конец'}));
  const note=g.add('note',{text:'Заметка: в игре её нет. Проверка, что заметки и рамки не мешают пакету.'});note.position={x:40,y:-260};
  const frame=g.add('frame',{text:'Рамка-группа',params:{width:700,height:200}});frame.position={x:-20,y:-320};
  done(guide,g,menu);guide.dialogue.resume=true;
  guide.dialogue._jump=jump;
}

// ------------------------------------------------------------------ Хранитель: отметки, переменные, память, условия ответов
let keeperMenu;
{
  const g=graph();
  const F='полигон_отметка',V='счётчик';
  const menu=g.line('Меню','Я помню всё, что ты делаешь. Счётчик сейчас: **{var:счётчик}**. Что проверим?');keeperMenu=menu;
  const sub=(title,text)=>{const l=g.line(title,text);g.chain(l,g.reply('Назад.'),menu);return l;};

  // Flags
  const flags=sub('Отметки','Отметки — это «да/нет» у игрока, общие для всех NPC.');
  g.chain(menu,g.reply('Отметки…'),flags);
  g.chain(flags,g.reply('Поставь отметку.'),g.act('setFlag',{flag:F},'Поставить отметку'),g.line('Поставлена','Отметка «полигон_отметка» поставлена.'),flags);
  g.chain(flags,g.reply('Сними отметку.',{when:'flagSet',flag:F,locked:true,lockText:'отметки нет'}),g.act('clearFlag',{flag:F},'Снять отметку'),g.line('Снята','Отметка снята.'),flags);
  const has=g.cond('flagSet',{flag:F},'Есть отметка?');
  g.chain(flags,g.reply('Есть ли у меня отметка?'),has);
  g.branch(has,g.chain(g.line('Есть','Да, отметка есть.'),flags),g.chain(g.line('Нет','Нет, отметки нет.'),flags));
  const orBlock=g.add('condition',{title:'Отметка ИЛИ счётчик ≥ 3',params:{test:'flagSet',flag:F,join:'or'},extra:[{test:'varCompare',var:V,cmp:'>=',value:3}]});
  g.chain(flags,g.reply('Блок условия с «ИЛИ»: отметка или счётчик ≥ 3?'),orBlock);
  g.branch(orBlock,g.chain(g.line('ИЛИ да','Да: есть отметка или счётчик не меньше 3.'),flags),g.chain(g.line('ИЛИ нет','Нет: ни отметки, ни счётчика ≥ 3.'),flags));
  g.chain(flags,g.reply('(Этот ответ виден, только пока отметки НЕТ)',{when:'flagSet',flag:F,invert:true}),g.line('Инверсия','Верно: отметки нет, поэтому ответ был виден.'),flags);

  // Variables
  const vars=sub('Счётчик','Счётчик — число у игрока: {var:счётчик}. Его видно и в тексте через {var:счётчик}.');
  g.chain(menu,g.reply('Счётчик…'),vars);
  const op=(text,o,value)=>g.chain(vars,g.reply(text),g.act('setVar',{var:V,op:o,value},text),vars);
  op('Прибавь 1.','add',1);op('Отними 1.','sub',1);op('Сделай 5.','set',5);op('Обнули.','set',0);
  const gt=g.cond('varCompare',{var:V,cmp:'>',value:5},'> 5?'),ge=g.cond('varCompare',{var:V,cmp:'>=',value:3},'≥ 3?'),
    eq=g.cond('varCompare',{var:V,cmp:'==',value:0},'= 0?'),lt=g.cond('varCompare',{var:V,cmp:'<',value:0},'< 0?'),le=g.cond('varCompare',{var:V,cmp:'<=',value:2},'≤ 2?');
  g.chain(vars,g.reply('Сравни счётчик.'),gt);
  const say=(title,text)=>g.chain(g.line(title,text),vars);
  g.branch(gt,say('Больше 5','Счётчик больше 5.'),ge);
  g.branch(ge,say('3–5','Счётчик от 3 до 5.'),eq);
  g.branch(eq,say('Ноль','Счётчик равен 0.'),lt);
  g.branch(lt,say('Минус','Счётчик отрицательный.'),le);
  g.branch(le,say('1–2','Счётчик 1 или 2.'),say('Странно','Сюда попасть нельзя — значит, сравнение сломано.'));

  // Answer conditions and memory
  const answers=sub('Условия ответов','Здесь ответы появляются, прячутся и запираются. Поиграйте со счётчиком и отметкой и вернитесь.');
  g.chain(menu,g.reply('Условия у ответов…'),answers);
  const secret=g.line('Тайна','Тайна: этот ответ был «один раз» — больше его не будет. А я запомнил, что ты её услышал.');
  g.chain(answers,g.reply('Расскажи тайну (ответ на один раз).',{once:true}),secret,answers);
  const seen=g.cond('seenNode',{node:secret.id},'Видел тайну?');
  g.chain(answers,g.reply('Слышал ли я твою тайну?'),seen);
  g.branch(seen,g.chain(g.line('Помню','Да, ты её уже слышал. Память работает.'),answers),g.chain(g.line('Не слышал','Нет, тайну ты ещё не слышал.'),answers));
  g.chain(answers,g.reply('(Скрытый ответ: виден при счётчике ≥ 3)',{when:'varCompare',var:V,cmp:'>=',value:3}),g.line('Скрытый','Счётчик ≥ 3 — поэтому ты меня видишь.'),answers);
  g.chain(answers,g.reply('(Запертый ответ: нужен счётчик 5)',{when:'varCompare',var:V,cmp:'>=',value:5,locked:true,lockText:'нужен счётчик 5'}),g.line('Открыт','Счётчик 5 — замок открыт.'),answers);
  g.chain(answers,g.reply('(И: отметка И счётчик ≥ 2)',{when:'flagSet',flag:F,join:'and',locked:true,lockText:'нужны отметка и счётчик ≥ 2'}),g.line('И','Есть и отметка, и счётчик ≥ 2.'),answers);
  g.nodes.at(-2).data.extra=[{test:'varCompare',var:V,cmp:'>=',value:2}];
  g.chain(answers,g.reply('(ИЛИ: отметка ИЛИ счётчик ≠ 0)',{when:'flagSet',flag:F,join:'or',locked:true,lockText:'нужна отметка или счётчик не 0'}),g.line('ИЛИ','Есть отметка или счётчик не равен 0.'),answers);
  g.nodes.at(-2).data.extra=[{test:'varCompare',var:V,cmp:'!=',value:0}];
  g.chain(menu,g.reply('Пока.'),g.line('Пока','До встречи. Я всё запомню.'));
  done(keeper,g,menu);
}
// The guide's jump goes into the keeper's menu.
guide.dialogue._jump.data.params.node=keeperMenu.id;delete guide.dialogue._jump;

// ------------------------------------------------------------------ Мастер: навыки
{
  const g=graph();
  const menu=g.line('Меню','Я Мастер навыков. Нажми **K** — откроется окно персонажа: там уровни и свободные очки. Что проверим?');
  const back=n=>g.chain(n,menu);
  g.chain(menu,g.reply('Дай мне 3 очка навыков.'),g.act('giveSkillPoints',{count:3},'+3 очка'),back(g.line('Очки','Держи 3 очка. Вложи их в окне K — нажми на карточку навыка.')));
  g.chain(menu,g.reply('Подними Внимательность на 1.'),g.act('changeSkill',{skill:'perception',op:'add',value:1},'Внимательность +1'),menu);
  g.chain(menu,g.reply('Понизь Внимательность на 1.'),g.act('changeSkill',{skill:'perception',op:'sub',value:1},'Внимательность −1'),menu);
  g.chain(menu,g.reply('Сделай Удачу равной 7.'),g.act('changeSkill',{skill:'luck',op:'set',value:7},'Удача = 7'),back(g.line('Удача','Удача теперь 7 — проверь в окне K.')));
  g.chain(menu,g.reply('Подними Оккультизм до максимума.'),g.act('changeSkill',{skill:'occultism',op:'add',value:99},'Оккультизм +99'),back(g.line('Максимум','Оккультизм упёрся в максимум 10 — больше не бывает.')));

  const checks=g.line('Проверки','Проверки навыков: шанс в скобках зависит от уровня. Требования показывают навык и уровень.');
  g.chain(menu,g.reply('Проверки и требования…'),checks);
  const persuade=g.reply('Уговорить тебя.',{check:true,checkSkill:'persuasion',checkSkillPer:10,checkBase:20});
  g.edge(checks,persuade);g.edge(persuade,g.chain(g.line('Успех','Убедил! Проверка пройдена.'),checks),'yes');g.edge(persuade,g.chain(g.line('Провал','Не убедил. Проверка провалена.'),checks),'no');
  const lucky=g.reply('Испытать удачу (навык + счётчик Хранителя).',{check:true,checkSkill:'luck',checkSkillPer:3,checkBase:10,checkVar:'счётчик',checkPer:5});
  g.edge(checks,lucky);g.edge(lucky,g.chain(g.line('Повезло','Повезло!'),checks),'yes');g.edge(lucky,g.chain(g.line('Не повезло','Не повезло.'),checks),'no');
  g.chain(checks,g.reply('Именем закона!',{when:'skillAtLeast',skill:'authority',value:3}),g.line('Авторитет','Авторитет 3 — ответ был скрыт, пока навыка не хватало.'),checks);
  g.chain(checks,g.reply('Это же очевидно.',{when:'skillAtLeast',skill:'logic',value:5,locked:true,lockText:'нужна Логика 5'}),g.line('Логика','Логика 5 — замок снят.'),checks);
  g.chain(checks,g.reply('Назад.'),menu);

  const look=g.line('Присмотрись','Посмотри на меня внимательно. Что-нибудь замечаешь?');
  const p1=g.line('Пассивная: Внимательность','*У Мастера под ногтями свежая глина.*',{speaker:'narrator',passiveSkill:'perception',passiveValue:3});
  const p2=g.line('Пассивная: Энциклопедия','Шлем у меня старинный — такие носили ещё до Великой засухи.',{passiveSkill:'encyclopedia',passiveValue:4});
  const after=g.line('Итог','Если выше были строки с [Внимательность] или [Энциклопедия] — пассивные проверки сработали. Внимательность 3 и Энциклопедия 4 открывают обе.');
  g.chain(menu,g.reply('Пассивные проверки.'),look,p1,p2,after,menu);
  g.chain(menu,g.reply('Пока.'));
  done(master,g,menu);
}

// ------------------------------------------------------------------ Заказчик: задания
{
  const g=graph();
  const menu=g.line('Меню','У меня задания всех четырёх типов. Над головой «!» — есть что взять, «?» — можно сдать. Список заданий: /npcstudio quests.');
  const start=q=>g.act('startQuest',{questId:q.id},`Выдать «${q.title}»`);
  const finish=q=>g.act('finishQuest',{questId:q.id},`Завершить «${q.title}»`);
  /** ready → hand in; active → progress hint; finished → thanks; otherwise → offer (or {@code locked} text for chained quests). */
  const block=(q,offer,progress,locked)=>{
    const ready=g.cond('questReady',{questId:q.id},`«${q.title}» выполнено?`),active=g.cond('questActive',{questId:q.id},`«${q.title}» взято?`),
      fin=g.cond('questFinished',{questId:q.id},`«${q.title}» сдано?`);
    g.branch(ready,g.chain(g.line(`Сдача «${q.title}»`,'Отлично, всё готово! Держи награду.'),g.reply('Сдать.'),finish(q),menu),active);
    g.branch(active,g.chain(g.line(`Прогресс «${q.title}»`,progress),menu),fin);
    let other;
    if(locked)other=g.chain(g.line(`Рано «${q.title}»`,locked),menu);
    else{other=g.line(`Предложение «${q.title}»`,offer);g.chain(other,g.reply('Беру.'),start(q),menu);g.chain(other,g.reply('Не сейчас.'),menu);}
    g.branch(fin,g.chain(g.line(`Сдано «${q.title}»`,`«${q.title}» уже выполнено. Сброс: /npcstudio resetquests @s`),menu),other);
    return ready;
  };
  g.chain(menu,g.reply('Задание «Хлеб» (собрать, с цепочкой).'),block(qBread,'Принеси 3 хлеба — получишь изумруды, опыт и очко навыков. Хлеб продаёт Торговец.','Жду 3 хлеба. Как будут в инвентаре — у меня появится «?».'));
  g.chain(menu,g.reply('Задание «Пшеница» (следующее в цепочке).'),block(qWheat,'','Принеси 5 пшеницы.','Это задание выдаётся само, когда сдашь «Хлеб».'));
  g.chain(menu,g.reply('Задание «Охота» (победить).'),block(qHunt,'Победи двух куриц — награда только опытом, без предмета.','Нужно победить ещё куриц. Прогресс: /npcstudio quests.'));
  g.chain(menu,g.reply('Задание «Весточка» (поговорить).'),block(qNews,'Поговори с Посыльным — он бродит рядом. Награда: бумага и 2 очка навыков.','Сходи к Посыльному и нажми на него ПКМ.'));
  g.chain(menu,g.reply('Задание «Путешествие» (дойти до места).'),block(qTrip,'Дойди до центра мира (X 0, Z 0). Маг может тебя туда отправить.','Иди к X 0, Z 0. Когда дойдёшь, в строке над хотбаром появится «место найдено».'));
  g.chain(menu,g.reply('Попробовать сдать «Хлеб» без хлеба.'),finish(qBread),g.line('Не готово','Если задание не выполнено, завершение не срабатывает — награды не будет.'),menu);
  g.chain(menu,g.reply('Пока.'));
  done(client,g,menu);
}

// ------------------------------------------------------------------ Посыльный
{
  const g=graph();
  const c=g.cond('questActive',{questId:qNews.id},'Весточка взята?');
  g.branch(c,g.line('Весточка','А, ты от Заказчика! Передай: всё в порядке. (Цель «поговорить» засчитана — вернись к Заказчику.)'),
    g.line('Прогулка','Я просто гуляю. Я модель жителя, а хожу в радиусе 5 блоков от дома.'));
  done(courier,g,c);
}

// ------------------------------------------------------------------ Торговец: поведение решает, торговать или говорить
{
  const g=graph();
  const hi=g.line('Без денег','У тебя нет изумрудов. Держать лавку для бедных не буду, но на пробу — держи 5.');
  const give=g.act('giveItem',{item:'minecraft:emerald',count:5},'Дать 5 изумрудов');
  const now=g.line('Товары','Теперь торгуем. Алмаз — всего 1 штука: купи его и подожди минуту, запас пополнится.');
  g.chain(hi,give,now);
  g.chain(now,g.reply('Покажи товары.'),g.act('openTrade',{},'Открыть торговлю'));
  g.chain(now,g.reply('Пока.'));
  done(trader,g,hi);
  const b=graph('behavior');
  const ev=b.add('event',{params:{event:'interact'}});
  const rich=b.cond('hasItem',{item:'minecraft:emerald',count:1},'Есть изумруд?');
  b.chain(ev,rich);
  b.branch(rich,b.act('openTrade',{},'Сразу торговать'),b.act('openDialogue',{},'Поговорить'));
  done(trader,b,ev,'behavior');
}

// ------------------------------------------------------------------ Стражник: маршрут, урон, смерть
{
  const g=graph();
  const weak=g.cond('healthBelow',{value:10},'Здоровье < 10?');
  const menu=g.line('Обход','Я хожу по маршруту. Отметь точки: встань в нужное место и введи /npcstudio route add Стражник (2–4 точки). Меня можно ранить, я возрождаюсь через 5 секунд.');
  g.branch(weak,g.line('Ранен','Мне плохо... (условие «здоровье NPC ниже 10» сработало)'),menu);
  const healed=g.nodes.find(n=>n.data.title==='Ранен');
  g.chain(healed,g.reply('Подлечить тебя.'),g.act('setHealth',{value:30},'Здоровье 30'),menu);
  g.chain(menu,g.reply('Сделай себе здоровье 5.'),g.act('setHealth',{value:5},'Здоровье 5'),g.line('Слабый','Здоровье 5. Поговори со мной снова или ударь — фразы будут другие.'));
  g.chain(menu,g.reply('Пока.'));
  done(guard,g,weak);
  const b=graph('behavior');
  const hit=b.add('event',{params:{event:'damaged'}}),low=b.cond('healthBelow',{value:15},'Сильно ранен?');
  b.chain(hit,low);
  b.branch(low,b.act('say',{},'Крик','Я ранен! Отступаю!'),b.act('say',{},'Возмущение','Эй, не бей стражу!'));
  const died=b.add('event',{params:{event:'died'}}),last=b.act('say',{},'Последние слова','Я вернусь через 5 секунд...');b.chain(died,last);
  const talk=b.add('event',{params:{event:'interact'}}),open=b.act('openDialogue',{},'Открыть диалог');b.chain(talk,open);
  done(guard,b,hit,'behavior',[died,talk]);
}

// ------------------------------------------------------------------ Бродяга: следование
{
  const g=graph();
  const menu=g.line('Бродяга','Ур-р... Я добрый зомби в тыкве. Брожу в радиусе 6 блоков и ворчу каждые 5 секунд.');
  g.chain(menu,g.reply('Иди за мной.'),g.act('followPlayer',{},'Следовать'),g.line('Иду','Иду за тобой! Отойди дальше 48 блоков — отстану.'));
  g.chain(menu,g.reply('Иди домой.'),g.act('goHome',{},'Домой'),g.line('Домой','Ладно, иду домой.'));
  g.chain(menu,g.reply('Скажи что-нибудь в чат.'),g.act('say',{},'Сказать','Ур-р! (это сообщение в чате, его видят все в 16 блоках)'),menu);
  g.chain(menu,g.reply('Пока.'));
  done(tramp,g,menu);
}

// ------------------------------------------------------------------ Статуя: все события поведения
{
  const g=graph();
  const l=g.line('Статуя','Я статуя. Меня нельзя ранить, но удар я чувствую. Перед этим окном в чате были фразы о времени, погоде и твоём уровне.');
  g.chain(l,g.reply('(Постучать по камню)'),g.act('playSound',{sound:'minecraft:block.anvil.land'},'Звук камня'),g.line('Тук','*Тук-тук.*',{speaker:'narrator'}));
  done(statue,g,l);
  const b=graph('behavior');
  const init=b.add('event',{params:{event:'init'}});b.chain(init,b.act('say',{},'Пробуждение','Статуя пробудилась (событие «Появление»).'));
  const tick=b.add('event',{params:{event:'tick'}}),rare=b.cond('chance',{value:1},'1% за тик');
  b.chain(tick,rare);b.edge(rare,b.act('particles',{particle:'minecraft:end_rod',count:3},'Искорки'),'yes');
  const touch=b.add('event',{params:{event:'interact'}});
  const first=b.act('say',{},'Касание','Ты коснулся статуи. Через 2 секунды (задержка 40 тиков) я скажу больше.');
  const wait=b.add('delay',{params:{ticks:40}});
  const day=b.cond('timeIs',{value:'day'},'День?'),rain=b.cond('raining',{},'Дождь?'),lvl=b.cond('levelAtLeast',{value:5},'Уровень ≥ 5?');
  b.chain(touch,first,wait,day);
  const dayYes=b.act('say',{},'День','Сейчас день.'),dayNo=b.act('say',{},'Ночь','Сейчас ночь.');
  b.branch(day,dayYes,dayNo);b.edge(dayYes,rain);b.edge(dayNo,rain);
  const rainYes=b.act('say',{},'Дождь','Идёт дождь.'),rainNo=b.act('say',{},'Сухо','Дождя нет.');
  b.branch(rain,rainYes,rainNo);b.edge(rainYes,lvl);b.edge(rainNo,lvl);
  const open=b.act('openDialogue',{},'Открыть диалог');
  const lvlYes=b.act('say',{},'Опытный','Твой уровень не меньше 5.'),lvlNo=b.act('say',{},'Новичок','Твой уровень меньше 5.');
  b.branch(lvl,lvlYes,lvlNo);b.edge(lvlYes,open);b.edge(lvlNo,open);
  const hit=b.add('event',{params:{event:'damaged'}});b.chain(hit,b.act('say',{},'Камень','Камень не болит (неуязвим, но событие «урон» сработало).'));
  done(statue,b,init,'behavior',[tick,touch,hit]);
}

// ------------------------------------------------------------------ Маг: мир, предметы, случай
{
  const g=graph();
  const menu=g.line('Маг','Хи-хи! {player}, я управляю миром командами. Что показать?');
  const sub=(title,text)=>{const l=g.line(title,text);g.chain(l,g.reply('Назад.'),menu);return l;};
  const tricks=sub('Фокусы','Фокусы: звук, частицы, команды, телепорт.');
  g.chain(menu,g.reply('Фокусы…'),tricks);
  g.chain(tricks,g.reply('Покажи искры и звук.'),g.act('playSound',{sound:'minecraft:entity.evoker.cast_spell'},'Звук заклинания'),
    g.act('particles',{particle:'minecraft:witch',count:40},'Частицы'),g.line('Фокус','Та-дам!'),tricks);
  g.chain(tricks,g.reply('Подними меня в воздух.'),g.act('runCommand',{command:'effect give {player} minecraft:levitation 2 1'},'Левитация'),g.line('Взлёт','Лети! (это команда effect от имени Мага)'),tricks);
  g.chain(tricks,g.reply('Отправь меня в центр мира (0 100 0).'),g.act('runCommand',{command:'effect give {player} minecraft:slow_falling 30 0'},'Медленное падение'),
    g.act('teleport',{x:0,y:100,z:0},'Телепорт'));
  const items=sub('Предметы','Предметы: выдать, проверить, забрать.');
  g.chain(menu,g.reply('Предметы…'),items);
  g.chain(items,g.reply('Дай алмаз.'),g.act('giveItem',{item:'minecraft:diamond',count:1},'Дать алмаз'),items);
  g.chain(items,g.reply('Забери алмаз.',{when:'hasItem',item:'minecraft:diamond',count:1,locked:true,lockText:'нет алмаза'}),g.act('takeItem',{item:'minecraft:diamond',count:1},'Забрать алмаз'),g.line('Забрала','Спасибо за алмаз!'),items);
  const two=g.cond('hasItem',{item:'minecraft:diamond',count:2},'2 алмаза?');
  g.chain(items,g.reply('У меня есть 2 алмаза?'),two);
  g.branch(two,g.chain(g.line('Да 2','Да, не меньше двух.'),items),g.chain(g.line('Нет 2','Нет, меньше двух.'),items));
  const world=sub('Мир','Время и погода.');
  g.chain(menu,g.reply('Время и погода…'),world);
  for(const [text,cmd] of [['Сделай день.','time set day'],['Сделай ночь.','time set night'],['Вызови дождь.','weather rain'],['Разгони тучи.','weather clear']])
    g.chain(world,g.reply(text),g.act('runCommand',{command:cmd},text),world);
  const luck=sub('Случай','Случай и опыт.');
  g.chain(menu,g.reply('Случай и уровень…'),luck);
  const coin=g.cond('chance',{value:50},'Монетка 50%');
  g.chain(luck,g.reply('Подбрось монетку.'),coin);
  g.branch(coin,g.chain(g.line('Орёл','Орёл!'),luck),g.chain(g.line('Решка','Решка!'),luck));
  const lvl=g.cond('levelAtLeast',{value:5},'Уровень ≥ 5?');
  g.chain(luck,g.reply('Мой уровень не меньше 5?'),lvl);
  g.branch(lvl,g.chain(g.line('Да','Да, ты опытный.'),luck),g.chain(g.line('Нет','Нет. Дать опыта?'),luck));
  g.chain(luck,g.reply('Дай 10 уровней.'),g.act('runCommand',{command:'xp add {player} 10 levels'},'Опыт'),luck);
  g.chain(menu,g.reply('Пока.'));
  done(mage,g,menu);
}

// ------------------------------------------------------------------ Кот
{
  const g=graph();const l=g.line('Кот','Мяу?');done(cat,g,l);
  const b=graph('behavior');
  const ev=b.add('event',{params:{event:'interact'}}),mood=b.cond('chance',{value:70},'В настроении?');
  b.chain(ev,mood);
  b.branch(mood,b.chain(b.act('say',{},'Мурлыкать','Мр-р-р…'),b.act('particles',{particle:'minecraft:heart',count:5},'Сердечки')),b.act('say',{},'Шипеть','Ш-ш-ш!'));
  done(cat,b,ev,'behavior');
}

// ------------------------------------------------------------------ Скелет: переходы
{
  const g=graph();
  const menu=g.line('Скелет','Клац-клац. Я проверяю блок «Переход».');
  const loop=g.line('Внутри','Это реплика внутри моего же диалога, куда ведёт переход. Возвращаюсь в начало.');
  g.chain(loop,menu);
  g.chain(menu,g.reply('Переход внутри моего диалога.'),g.add('jump',{title:'Сюда же',params:{npc:'',node:loop.id}}));
  g.chain(menu,g.reply('Переход в диалог Гида («Кто здесь кто»).'),g.add('jump',{title:'К Гиду',params:{npc:guide.id,node:guideList.id}}));
  g.chain(menu,g.reply('Пока.'));
  done(skeleton,g,menu,'dialogue',[loop]);
}

// ------------------------------------------------------------------ Призрак: невидимая модель
{
  const g=graph();
  const l=g.line('Призрак','Ты меня не видишь, но я здесь. Модель, снаряжение и тень скрыты, а говорить со мной можно. Хитбокс виден на F3+B.');
  const hide=g.line('Имя','Галочка «Скрыть имя» убирает и имя над головой — тогда меня найдут только игроки в творческом режиме.');
  g.chain(l,g.reply('А имя можно скрыть?'),hide);
  g.chain(l,g.reply('Жуть. Пока.'));
  done(ghost,g,l);
}

upgradePolygon(p);
upgradeJournal(p);
const issues=validateProject(p);
for(const i of issues)console.log(`${i.severity}: ${i.message}`);
if(issues.some(i=>i.severity==='error'))process.exit(1);
await fs.writeFile(new URL('../examples/polygon.npcproj',import.meta.url),JSON.stringify(p,null,2));
await fs.writeFile(new URL('../examples/polygon.npcpack',import.meta.url),await encodePack(p));
console.log(`OK: ${p.npcs.length} NPC, ${p.quests.length} заданий; ${p.npcs.map(n=>`${n.name} ${n.dialogue.nodes.length}+${n.behavior.nodes.length}`).join(', ')}`);

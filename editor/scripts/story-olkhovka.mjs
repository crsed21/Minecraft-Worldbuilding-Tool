// Builds the example story "Тень над Ольховкой": two NPCs whose dialogues depend on quest state
// and on what the player told the other NPC (player flags).
// Usage: node scripts/story-olkhovka.mjs   -> examples/olkhovka.npcproj + examples/olkhovka.npcpack
import fs from 'node:fs/promises';
import {createProject,makeNpc,makeNode,makeQuest,makeOffer,uid,validateProject,encodePack} from '../shared/project.mjs';

const F={
  knows:'узнал_тайну',          // Vera told the player about the cursed amulet
  promised:'обещал_вере',       // player promised Vera to keep the secret
  told:'рассказал_мирону',      // player told Miron the truth
  broke:'нарушил_обещание',     // ...after promising Vera not to
  scolded:'вера_отчитала',      // Vera already reproached the player for that
  rude:'нагрубил_вере',         // player was rude to Vera
};

function graphBuilder(){
  const nodes=[],edges=[];
  const add=(kind,props)=>{const n=makeNode('dialogue',kind);Object.assign(n.data,props.data||{});if(props.title)n.data.title=props.title;if(props.text!==undefined)n.data.text=props.text;if(props.params)n.data.params=props.params;nodes.push(n);return n;};
  return {nodes,edges,add,
    line:(title,text)=>add('npc',{title,text}),
    reply:text=>add('player',{title:'Ответ',text}),
    flag:(f,title)=>add('condition',{title:title||`Отметка «${f}»?`,params:{test:'flagSet',flag:f}}),
    quest:(test,q,title)=>add('condition',{title,params:{test,questId:q.id}}),
    set:f=>add('action',{title:'Запомнить выбор',params:{action:'setFlag',flag:f}}),
    clear:f=>add('action',{title:'Забыть выбор',params:{action:'clearFlag',flag:f}}),
    start:(q,title)=>add('action',{title:title||'Выдать задание',params:{action:'startQuest',questId:q.id}}),
    finish:(q,title)=>add('action',{title:title||'Завершить задание',params:{action:'finishQuest',questId:q.id}}),
    link:(s,t,port='next')=>{edges.push({id:uid('edge'),source:s.id,target:t.id,port});return t;},
    /** Links nodes in order; returns the FIRST node so a chain can be a branch target. */
    chain:(...ns)=>{for(let i=0;i<ns.length-1;i++)edges.push({id:uid('edge'),source:ns[i].id,target:ns[i+1].id,port:'next'});return ns[0];},
    branch:(c,yes,no)=>{edges.push({id:uid('edge'),source:c.id,target:yes.id,port:'yes'},{id:uid('edge'),source:c.id,target:no.id,port:'no'});},
  };
}

/** Left-to-right layered layout so the graph opens readable in the editor. */
function layout(g,start){
  const depth=new Map([[start.id,0]]),queue=[start.id];
  while(queue.length){const at=queue.shift();for(const e of g.edges.filter(e=>e.source===at))if(!depth.has(e.target)){depth.set(e.target,depth.get(at)+1);queue.push(e.target);}}
  const rows=new Map();
  for(const n of g.nodes){const d=depth.get(n.id)??0,row=rows.get(d)||0;rows.set(d,row+1);n.position={x:40+d*330,y:40+row*190};}
}

const p=createProject();p.name='Тень над Ольховкой';
const miron=makeNpc('Мирон');miron.role='Староста Ольховки';Object.assign(miron.appearance,{skin:'minecraft:player/steve',accent:'#d6aa69'});miron.movement={mode:'wander',radius:6};miron.equipment.chest='minecraft:leather_chestplate';miron.sounds.talk='minecraft:entity.villager.ambient';miron.stats={health:30,speed:0.25};
const vera=makeNpc('Вера');vera.role='Травница у леса';Object.assign(vera.appearance,{skin:'minecraft:player/alex',accent:'#74ce98',slim:true});vera.equipment.mainHand='minecraft:poppy';vera.sounds.talk='minecraft:item.book.page_turn';
vera.trade.offers=[{...makeOffer(),buy:{item:'minecraft:emerald',count:1},sell:{item:'minecraft:sweet_berries',count:8},stock:16},
  {...makeOffer(),buy:{item:'minecraft:emerald',count:2},sell:{item:'minecraft:golden_carrot',count:3},stock:8},
  {...makeOffer(),buy:{item:'minecraft:emerald',count:4},buy2:{item:'minecraft:glass_bottle',count:1},sell:{item:'minecraft:honey_bottle',count:1},stock:4},
  {...makeOffer(),buy:{item:'minecraft:poppy',count:6},sell:{item:'minecraft:emerald',count:1},stock:10}];vera.stats={health:24,speed:0.25};
const boris=makeNpc('Борис');boris.role='Стражник';Object.assign(boris.appearance,{skin:'minecraft:player/kai',accent:'#92b7ff'});
boris.stats={health:40,speed:0.25};boris.movement={mode:'patrol',radius:8};
Object.assign(boris.equipment,{mainHand:'minecraft:iron_sword',offHand:'minecraft:shield',head:'minecraft:iron_helmet',chest:'minecraft:iron_chestplate',legs:'minecraft:iron_leggings',feet:'minecraft:iron_boots'});
boris.life={invulnerable:false,respawn:true,respawnDelay:10};boris.sounds={ambient:'',interval:20,hurt:'minecraft:entity.iron_golem.hurt',death:'',talk:'minecraft:block.anvil.use'};
const pushok=makeNpc('Пушок');pushok.role='Деревенский кот';Object.assign(pushok.appearance,{model:'minecraft:cat',accent:'#e7b469'});
pushok.stats={health:10,speed:0.3};pushok.movement={mode:'wander',radius:5};pushok.sounds={ambient:'minecraft:entity.cat.ambient',interval:15,hurt:'',death:'',talk:''};
p.npcs=[miron,vera,boris,pushok];

const qNight=makeQuest(miron.id);Object.assign(qNight,{title:'Ночные гости',description:'Мертвецы по ночам выходят из леса. Мирон просит победить троих.',
  objective:{kind:'kill',target:'minecraft:zombie',count:3},reward:{item:'minecraft:emerald',count:2,xp:30,skillPoints:1},position:{x:60,y:120}});
const qCleanse=makeQuest(vera.id);Object.assign(qCleanse,{title:'Очищение',description:'Вере нужны осколки аметиста для обряда против проклятия.',
  objective:{kind:'collect',target:'minecraft:amethyst_shard',count:4},reward:{item:'minecraft:emerald',count:5,xp:60,skillPoints:2},position:{x:420,y:120}});
p.quests=[qNight,qCleanse];

// ------------------------------------------------------------------ Мирон
{
  const g=graphBuilder();
  const isReady=g.quest('questReady',qNight,'Мертвецы побеждены?');
  const isActive=g.quest('questActive',qNight,'Задание взято?');
  const isDone=g.quest('questFinished',qNight,'Задание сдано?');
  g.branch(isReady,
    g.chain(g.line('Сдача задания','Ты справился! Трое мертвецов больше не встанут. Держи награду.'),g.reply('Это было непросто.'),g.finish(qNight),
      g.line('Тревога','Но боюсь, они вернутся. Что-то тянет их к деревне... Травница Вера у леса понимает в таких делах.')),
    isActive);
  g.branch(isActive,g.line('Как успехи?','Мертвецы всё ещё бродят у мельницы. Победи хотя бы троих.'),isDone);

  // Before the first quest: greeting with a small loop back from "who lives here".
  const hello=g.line('Приветствие','Путник! Хорошо, что ты здесь. По ночам из леса приходят мертвецы, люди боятся выходить из домов.');
  const offer=g.line('Просьба','Победи троих мертвецов у мельницы — и получишь награду.');
  g.chain(hello,g.reply('Чем я могу помочь?'),offer);
  g.chain(offer,g.reply('Берусь.'),g.start(qNight),g.line('Напутствие','Удачи. И будь осторожен после заката.'));
  g.chain(offer,g.reply('Не сейчас.'),g.line('Прощание','Возвращайся, если передумаешь.'));
  g.chain(hello,g.reply('Кто ещё живёт в деревне?'),g.line('О Вере','Травница Вера, у самого леса. Странная она... но травы знает.'),hello);
  g.link(hello,g.reply('Мне пора.'));

  // After the first quest the talk depends on what the player learned from Vera and told Miron.
  const told=g.flag(F.told,'Рассказал правду?');
  g.branch(isDone,told,hello);
  const cleansed=g.quest('questFinished',qCleanse,'Амулет очищен?');
  const knows=g.flag(F.knows,'Был у Веры?');
  g.branch(told,cleansed,knows);
  g.branch(cleansed,g.line('Покой','Ян снова смеётся, а мертвецы ушли. Ольховка у тебя в долгу.'),
    g.line('Ожидание','Вера взялась за амулет? Помоги ей, прошу.'));
  const suspect=g.line('Подозрение','Ты был у Веры? Вижу по глазам — ты что-то узнал.');
  g.branch(knows,suspect,g.line('Намёк','Спасибо за помощь. Но мертвецы всё равно приходят... Сходи к травнице Вере у леса.'));
  const reveal=g.line('Правда','Амулет Яна?.. Я думал, это безделушка из старого склепа. Отнеси его Вере. Говорят, для обряда ей нужны осколки аметиста.');
  const promised=g.flag(F.promised,'Обещал Вере молчать?');
  g.chain(suspect,g.reply('Беда в амулете, который Ян принёс из склепа.'),g.set(F.told),promised);
  g.branch(promised,g.chain(g.set(F.broke),reveal),reveal);
  g.chain(reveal,g.reply('Отнесу.'),g.start(qCleanse,'Выдать «Очищение»'));
  g.chain(suspect,g.reply('Нет, ничего.'),g.line('Сомнение','Что ж... Если что-то узнаешь — приходи.'));

  miron.dialogue={startNodeId:isReady.id,nodes:g.nodes,edges:g.edges};layout(miron.dialogue,isReady);
}

// ------------------------------------------------------------------ Вера
{
  const g=graphBuilder();
  const rude=g.flag(F.rude,'Игрок грубил?');
  const broke=g.flag(F.broke,'Нарушил обещание?');
  const ready=g.quest('questReady',qCleanse,'Аметисты собраны?');
  const offended=g.line('Обида','Я не разговариваю с грубиянами.');
  g.branch(rude,offended,broke);
  g.chain(offended,g.reply('Прости, я был неправ.'),g.clear(F.rude),g.line('Прощение','Ладно. Забудем. Что тебе нужно?'),broke);
  g.link(offended,g.reply('Ну и ладно.'));

  const scolded=g.flag(F.scolded,'Уже отчитала?');
  g.branch(broke,scolded,ready);
  g.branch(scolded,ready,g.chain(g.line('Упрёк','Ты обещал молчать, а сам всё рассказал Мирону... Я разочарована. Но, может, так и было нужно.'),g.set(F.scolded),ready));

  const active=g.quest('questActive',qCleanse,'Задание взято?');
  g.branch(ready,g.chain(g.line('Обряд','Аметисты! Теперь я смогу снять проклятие.'),g.reply('Держи.'),g.finish(qCleanse),
    g.line('Проклятие снято','Готово. Амулет чист, мертвецы больше не придут в Ольховку.')),active);
  const cleansed=g.quest('questFinished',qCleanse,'Амулет очищен?');
  g.branch(active,g.line('Нужны аметисты','Для обряда мне нужны 4 осколка аметиста. Ищи их в аметистовых жеодах под землёй.'),cleansed);
  const knows=g.flag(F.knows,'Рассказала тайну?');
  g.branch(cleansed,g.line('Благодарность','Ольховка спит спокойно. Спасибо тебе, друг.'),knows);

  const promised=g.flag(F.promised,'Игрок обещал молчать?');
  const hello=g.line('Знакомство','Здравствуй, путник. Нечасто ко мне заходят.');
  hello.data.variants=['А, гость. Проходи, только травы не трогай.','Здравствуй. Тише, отвар закипает.'];
  g.branch(knows,promised,hello);
  const nightDone=g.quest('questFinished',qNight,'Мертвецы побеждены?');
  g.branch(promised,nightDone,g.line('Ждёт','Ты собирался рассказать Мирону. Сделай это — без него амулет не достать.'));
  const kept=g.line('Слово сдержано','Ты сдержал слово и прогнал мертвецов. Тогда сделаем иначе: я сплету оберег для всей деревни. Принеси 4 осколка аметиста.');
  g.branch(nightDone,kept,g.line('Сначала мертвецы','Мирон ещё не знает? Хорошо. Сначала разберись с мертвецами, потом поговорим.'));
  g.chain(kept,g.reply('Принесу.'),g.start(qCleanse,'Выдать «Очищение»'));

  const secret=g.line('Тайна','Мертвецы — лишь следствие. Сын Мирона, Ян, принёс из старого склепа [фиолетовый]проклятый амулет[/].');
  const hush=g.line('Шёпот','*Вера понижает голос и оглядывается на дверь.*');hush.data.params.speaker='narrator';
  g.chain(hello,g.reply('Мирон говорит, по ночам приходят мертвецы.'),hush,secret);
  const ask=g.line('Просьба','Только не говори Мирону, что это я сказала: он и так зовёт меня ведьмой.');
  const sense=g.line('Чутьё','*Она боится не мертвецов, а Мирона.*');Object.assign(sense.data.params,{speaker:'narrator',passiveSkill:'empathy',passiveValue:3});
  g.chain(secret,g.set(F.knows),sense,ask);
  g.chain(ask,g.reply('Обещаю молчать.'),g.set(F.promised),g.add('action',{title:'Доверие +1',params:{action:'setVar',var:'доверие_веры',op:'add',value:1}}),g.line('Благодарность за доверие','Спасибо. Сдержишь слово — я найду другой способ помочь.'));
  g.chain(ask,g.reply('Он должен знать правду.'),g.line('Вздох','Делай как знаешь... Только амулет без меня не очистить.'));
  g.chain(hello,g.reply('Просто проходил мимо.'),g.line('Травы','Заходи, если понадобятся травы.'));
  const shop=g.reply('Покажи свои травы.');g.link(hello,shop);g.link(shop,g.add('action',{title:'Открыть лавку',params:{action:'openTrade'}}));
  g.chain(hello,g.reply('Некогда мне слушать бабкины сказки.'),g.set(F.rude),g.line('Оскорблена','Тогда и мне некогда с тобой говорить.'));

  vera.dialogue={startNodeId:rude.id,nodes:g.nodes,edges:g.edges};layout(vera.dialogue,rude);
}

// ------------------------------------------------------------------ Борис
{
  const g=graphBuilder();
  const cond=(test,params,title)=>g.add('condition',{title,params:{test,...params}});
  const act=(action,params,title)=>g.add('action',{title,params:{action,...params}});
  const iron=cond('hasItem',{item:'minecraft:iron_ingot',count:3},'Есть 3 слитка железа?');
  const night=cond('timeIs',{value:'night'},'Ночь?');
  g.branch(iron,g.line('Кузнец','Это железо? Отдай мне три слитка — выкую тебе меч, раз уж ты помогаешь деревне.'),night);
  const forge=g.nodes.find(n=>n.data.title==='Кузнец');
  g.chain(forge,g.reply('Держи, куй.'),act('takeItem',{item:'minecraft:iron_ingot',count:3},'Забрать железо'),
    act('playSound',{sound:'minecraft:block.anvil.use'},'Звон наковальни'),act('particles',{particle:'minecraft:crit',count:20},'Искры'),
    act('giveItem',{item:'minecraft:iron_sword',count:1},'Выдать меч'),g.line('Готово','Держи. Острый, как язык Веры.'));
  g.link(forge,g.reply('Оставлю себе.'));
  const rain=cond('raining',{},'Идёт дождь?');
  g.branch(night,g.line('Ночной дозор','Ночью у леса опасно, {player}. Держись ближе к факелам.'),rain);
  g.branch(rain,g.line('Под дождём','Опять льёт. Мертвецам-то что, а у меня доспех ржавеет.'),
    g.line('Спокойный день','Спокойный сегодня день. Побольше бы таких.'));
  const calm=g.nodes.find(n=>n.data.title==='Спокойный день');
  const reply=(text,params)=>{const r=g.reply(text);Object.assign(r.data.params,params||{});g.link(calm,r);return r;};
  g.link(reply('Как служба?',{once:true}),g.line('Служба','Скучно. Но лучше скучно, чем страшно.'));
  const ask=reply('Одолжи мне щит на ночь.',{check:true,checkSkill:'persuasion',checkSkillPer:10,checkBase:30,checkVar:'доверие_веры',checkPer:20});
  const lend=g.line('Одолжил','Ладно, Вера за тебя ручается. Держи, только верни!');
  g.edges.push({id:uid('edge'),source:ask.id,target:lend.id,port:'yes'});
  g.chain(lend,act('giveItem',{item:'minecraft:shield',count:1},'Выдать щит'));
  g.edges.push({id:uid('edge'),source:ask.id,target:g.line('Отказ','Ещё чего! Щит стражника — не игрушка.').id,port:'no'});
  g.link(reply('Именем старосты — пропусти меня на склад.',{when:'skillAtLeast',skill:'authority',value:3,locked:true,lockText:'нужен Авторитет 3'}),g.line('Склад','Слушаюсь. Только ничего не трогай без Мирона.'));
  g.link(reply('У меня есть железо для меча.',{when:'hasItem',item:'minecraft:iron_ingot',count:3,locked:true,lockText:'нужно 3 железных слитка'}),forge);
  boris.dialogue={startNodeId:iron.id,nodes:g.nodes,edges:g.edges};layout(boris.dialogue,iron);
}
// ------------------------------------------------------------------ Пушок: не разговаривает, а мурлычет
{
  const line=makeNode('dialogue','npc',{x:60,y:120});line.data.title='Кот';line.data.text='Мяу?';
  pushok.dialogue={startNodeId:line.id,nodes:[line],edges:[]};
  const ev=makeNode('behavior','event',{x:60,y:120});ev.data.params={event:'interact'};
  const lucky=makeNode('behavior','condition',{x:400,y:120});lucky.data.title='В настроении?';lucky.data.params={test:'chance',value:70};
  const purr=makeNode('behavior','action',{x:740,y:20});purr.data.title='Мурлыкать';purr.data.text='Мр-р-р…';purr.data.params={action:'say'};
  const hearts=makeNode('behavior','action',{x:1080,y:20});hearts.data.title='Сердечки';hearts.data.params={action:'particles',particle:'minecraft:heart',count:5};
  const hiss=makeNode('behavior','action',{x:740,y:240});hiss.data.title='Шипеть';hiss.data.text='Ш-ш-ш!';hiss.data.params={action:'say'};
  const e=(a,b,port='next')=>({id:uid('edge'),source:a.id,target:b.id,port});
  pushok.behavior={startNodeId:ev.id,nodes:[ev,lucky,purr,hearts,hiss],edges:[e(ev,lucky),e(lucky,purr,'yes'),e(lucky,hiss,'no'),e(purr,hearts)]};
}

// ------------------------------------------------------------------ поведение
function behavior(npc,phrase){
  const ev=makeNode('behavior','event',{x:60,y:160});ev.data.params={event:'damaged'};
  const low=makeNode('behavior','condition',{x:400,y:160});low.data.params={test:'healthBelow',value:10};low.data.title='Сильно ранен?';
  const cry=makeNode('behavior','action',{x:740,y:40});cry.data.text=phrase;cry.data.title='Позвать на помощь';
  const ouch=makeNode('behavior','action',{x:740,y:280});ouch.data.text='Ай! За что?!';ouch.data.title='Возмутиться';
  const talk=makeNode('behavior','event',{x:60,y:420});talk.data.params={event:'interact'};
  const open=makeNode('behavior','action',{x:400,y:420});open.data.params={action:'openDialogue'};open.data.text='';
  const e=(s,t,port='next')=>({id:uid('edge'),source:s.id,target:t.id,port});
  npc.behavior={startNodeId:ev.id,nodes:[ev,low,cry,ouch,talk,open],edges:[e(ev,low),e(low,cry,'yes'),e(low,ouch,'no'),e(talk,open)]};
}
behavior(miron,'Стража! Помогите!');
behavior(vera,'Духи леса, защитите меня!');
behavior(boris,'Ко мне, стража!');

const issues=validateProject(p);
for(const i of issues)console.log(`${i.severity}: ${i.message}`);
if(issues.some(i=>i.severity==='error'))process.exit(1);
await fs.writeFile(new URL('../examples/olkhovka.npcproj',import.meta.url),JSON.stringify(p,null,2));
await fs.writeFile(new URL('../examples/olkhovka.npcpack',import.meta.url),await encodePack(p));
console.log(`OK: ${p.npcs.map(n=>`${n.name} — ${n.dialogue.nodes.length} блоков`).join(', ')}`);

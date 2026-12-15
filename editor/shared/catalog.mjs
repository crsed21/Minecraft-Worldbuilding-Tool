// Single description of every condition, action, event and parameter field.
// The validator, the properties panel, node summaries and the preview all read from here,
// and the Minecraft mod implements exactly these ids.

const ID_RE=/^[a-z0-9_.-]+:[a-z0-9_./-]+$/;

/** Parameter fields. `key` is the name inside node.data.params. */
export const FIELDS={
  quest:{key:'questId',type:'quest',label:'Задание'},
  flag:{key:'flag',type:'flag',label:'Отметка',hint:'Любое слово, например «обещал_вере». Отметка хранится у игрока и видна всем NPC проекта.'},
  item:{key:'item',type:'item',label:'Предмет',def:'minecraft:emerald'},
  count:{key:'count',type:'number',label:'Сколько штук',min:1,max:6400,int:true,def:1},
  health:{key:'value',type:'number',label:'Здоровье меньше',min:0,max:100000,def:10},
  newHealth:{key:'value',type:'number',label:'Новое здоровье',min:1,max:100000,def:20},
  level:{key:'value',type:'number',label:'Уровень',min:0,max:100000,int:true,def:5},
  percent:{key:'value',type:'number',label:'Вероятность, %',min:1,max:99,int:true,def:50},
  daytime:{key:'value',type:'select',label:'Когда',options:[['day','Днём'],['night','Ночью']],def:'day'},
  x:{key:'x',type:'number',label:'X',min:-30000000,max:30000000,def:0},
  y:{key:'y',type:'number',label:'Y',min:-64,max:320,def:64},
  z:{key:'z',type:'number',label:'Z',min:-30000000,max:30000000,def:0},
  sound:{key:'sound',type:'sound',label:'Звук',def:'minecraft:entity.experience_orb.pickup'},
  particle:{key:'particle',type:'particle',label:'Частицы',def:'minecraft:happy_villager'},
  particleCount:{key:'count',type:'number',label:'Количество',min:1,max:200,int:true,def:12},
  variable:{key:'var',type:'var',label:'Переменная',hint:'Число у игрока, общее для всех NPC, например «доверие_веры». Сначала равно 0.'},
  op:{key:'op',type:'select',label:'Как изменить',options:[['add','прибавить'],['sub','отнять'],['set','сделать равной']],def:'add'},
  amount:{key:'value',type:'number',label:'Число',min:-1000000,max:1000000,int:true,def:1},
  cmp:{key:'cmp',type:'select',label:'Сравнение',options:[['>=','не меньше'],['>','больше'],['==','равна'],['<=','не больше'],['<','меньше'],['!=','не равна']],def:'>='},
  cmpValue:{key:'value',type:'number',label:'Число',min:-1000000,max:1000000,int:true,def:1},
  node:{key:'node',type:'node',label:'Реплика или ответ',hint:'Игрок видел эту реплику NPC или выбирал этот ответ — в любом разговоре.'},
  skill:{key:'skill',type:'skill',label:'Навык'},
  skillLevel:{key:'value',type:'number',label:'Не меньше',min:0,max:100,int:true,def:3},
  skillPoints:{key:'count',type:'number',label:'Сколько очков',min:1,max:100,int:true,def:1},
  command:{key:'command',type:'command',label:'Команда',def:'',hint:'Без косой черты. {player} — имя игрока. Выполняется сервером с правами оператора в точке NPC.'},
};

export const EVENTS={interact:'Игрок взаимодействует',init:'Появление NPC',tick:'Обновление',damaged:'Получен урон',died:'Смерть NPC',questFinished:'Игрок завершил задание'};

/** Conditions. `simulated: true` — the preview evaluates it; otherwise the tester ticks it by hand. */
export const CONDITIONS={
  questActive:{label:'Задание активно',fields:['quest'],simulated:true},
  questReady:{label:'Цель задания выполнена',fields:['quest'],simulated:true,
    tip:'Задание активно и игрок уже собрал предметы, победил существ или поговорил с нужным NPC. Используйте перед «Завершить задание».'},
  questFailed:{label:'Задание провалено',fields:['quest'],simulated:true},
  questFinished:{label:'Задание выполнено',fields:['quest'],simulated:true},
  flagSet:{label:'Есть отметка',fields:['flag'],simulated:true},
  varCompare:{label:'Переменная',fields:['variable','cmp','cmpValue'],simulated:true},
  seenNode:{label:'Игрок уже видел / выбирал',fields:['node'],simulated:true},
  skillAtLeast:{label:'Навык не меньше',fields:['skill','skillLevel'],simulated:true},
  hasItem:{label:'У игрока есть предмет',fields:['item','count']},
  timeIs:{label:'Время суток',fields:['daytime']},
  raining:{label:'Идёт дождь',fields:[]},
  levelAtLeast:{label:'Уровень игрока не меньше',fields:['level']},
  chance:{label:'Случайно',fields:['percent']},
  healthBelow:{label:'Здоровье NPC ниже',fields:['health'],simulated:true},
};

export const ACTIONS={
  say:{label:'Произнести реплику',fields:[],text:true},
  openDialogue:{label:'Открыть диалог',fields:[],behaviorOnly:true},
  openTrade:{label:'Открыть торговлю',fields:[],tip:'Разговор закончится, откроется окно торговли этого NPC.'},
  startQuest:{label:'Выдать задание',fields:['quest']},
  failQuest:{label:'Провалить задание',fields:['quest'],tip:'Переносит активное задание в проваленные. Награда не выдаётся.'},
  finishQuest:{label:'Завершить задание',fields:['quest']},
  setFlag:{label:'Поставить отметку',fields:['flag']},
  clearFlag:{label:'Снять отметку',fields:['flag']},
  setVar:{label:'Изменить переменную',fields:['variable','op','amount']},
  giveSkillPoints:{label:'Дать очки навыков',fields:['skillPoints'],tip:'Игрок распределит их сам в окне персонажа (клавиша K).'},
  changeSkill:{label:'Изменить навык',fields:['skill','op','amount'],tip:'Например, прочитанная книга даёт «Энциклопедия +1». Навык не выйдет за свой максимум и не станет меньше 0.'},
  giveItem:{label:'Выдать предмет',fields:['item','count']},
  takeItem:{label:'Забрать предмет',fields:['item','count'],tip:'Забирает сколько есть, но не больше указанного. Проверьте заранее условием «У игрока есть предмет».'},
  teleport:{label:'Телепортировать игрока',fields:['x','y','z']},
  playSound:{label:'Проиграть звук',fields:['sound']},
  particles:{label:'Показать частицы',fields:['particle','particleCount']},
  runCommand:{label:'Выполнить команду',fields:['command']},
  followPlayer:{label:'Следовать за игроком',fields:[],tip:'NPC идёт за игроком, пока не получит «Вернуться домой» или игрок не уйдёт дальше 48 блоков.'},
  disappearNpc:{label:'Убрать этого NPC',fields:[],tip:'Удаляет этого NPC для всех игроков без смерти и возрождения. Разговор заканчивается.'},
  moveNpc:{label:'Переместить этого NPC',fields:['x','y','z'],tip:'В текущем измерении. Меняет дом, очищает маршрут и следование. Разговор заканчивается.'},
  goHome:{label:'Вернуться домой',fields:[]},
  setHealth:{label:'Изменить здоровье NPC',fields:['newHealth']},
};

export const MODELS=[
  ['player','Игрок (скин)'],['minecraft:villager','Житель'],['minecraft:wandering_trader','Странствующий торговец'],
  ['minecraft:witch','Ведьма'],['minecraft:pillager','Разбойник'],['minecraft:vindicator','Поборник'],['minecraft:evoker','Заклинатель'],
  ['minecraft:zombie','Зомби'],['minecraft:husk','Кадавр'],['minecraft:drowned','Утопленник'],['minecraft:zombie_villager','Зомби-житель'],
  ['minecraft:skeleton','Скелет'],['minecraft:stray','Зимогор'],['minecraft:wither_skeleton','Скелет-иссушитель'],
  ['minecraft:piglin','Пиглин'],['minecraft:piglin_brute','Пиглин-громила'],['minecraft:zombified_piglin','Зомбифицированный пиглин'],
  ['minecraft:iron_golem','Железный голем'],['minecraft:snow_golem','Снежный голем'],['minecraft:allay','Тихоня'],
  ['minecraft:enderman','Эндермен'],['minecraft:blaze','Ифрит'],['minecraft:creeper','Крипер'],
  ['minecraft:fox','Лиса'],['minecraft:wolf','Волк'],['minecraft:cat','Кошка'],['minecraft:cow','Корова'],['minecraft:pig','Свинья'],['minecraft:chicken','Курица'],
];

export const SKINS=['minecraft:player/steve','minecraft:player/alex','minecraft:player/ari','minecraft:player/efe','minecraft:player/kai','minecraft:player/makena','minecraft:player/noor','minecraft:player/sunny','minecraft:player/zuri'];

export const ITEMS=['minecraft:emerald','minecraft:diamond','minecraft:gold_ingot','minecraft:iron_ingot','minecraft:apple','minecraft:golden_apple','minecraft:bread','minecraft:cooked_beef','minecraft:wheat','minecraft:carrot','minecraft:potato','minecraft:sweet_berries','minecraft:amethyst_shard','minecraft:book','minecraft:paper','minecraft:map','minecraft:compass','minecraft:clock','minecraft:arrow','minecraft:torch','minecraft:lantern','minecraft:potion','minecraft:experience_bottle','minecraft:ender_pearl','minecraft:string','minecraft:leather','minecraft:feather','minecraft:poppy','minecraft:dandelion','minecraft:oak_log','minecraft:cobblestone',
  'minecraft:wooden_sword','minecraft:stone_sword','minecraft:iron_sword','minecraft:golden_sword','minecraft:diamond_sword','minecraft:netherite_sword','minecraft:iron_axe','minecraft:iron_pickaxe','minecraft:iron_shovel','minecraft:iron_hoe','minecraft:bow','minecraft:crossbow','minecraft:trident','minecraft:shield','minecraft:fishing_rod','minecraft:stick',
  'minecraft:leather_helmet','minecraft:leather_chestplate','minecraft:leather_leggings','minecraft:leather_boots','minecraft:chainmail_helmet','minecraft:chainmail_chestplate','minecraft:chainmail_leggings','minecraft:chainmail_boots',
  'minecraft:iron_helmet','minecraft:iron_chestplate','minecraft:iron_leggings','minecraft:iron_boots','minecraft:golden_helmet','minecraft:golden_chestplate','minecraft:golden_leggings','minecraft:golden_boots',
  'minecraft:diamond_helmet','minecraft:diamond_chestplate','minecraft:diamond_leggings','minecraft:diamond_boots','minecraft:netherite_helmet','minecraft:netherite_chestplate','minecraft:netherite_leggings','minecraft:netherite_boots',
  'minecraft:turtle_helmet','minecraft:carved_pumpkin','minecraft:player_head','minecraft:zombie_head','minecraft:skeleton_skull'];

export const SOUNDS=['minecraft:entity.villager.ambient','minecraft:entity.villager.yes','minecraft:entity.villager.no','minecraft:entity.villager.trade','minecraft:entity.villager.hurt','minecraft:entity.villager.death','minecraft:entity.wandering_trader.ambient','minecraft:entity.witch.ambient','minecraft:entity.witch.celebrate','minecraft:entity.witch.hurt','minecraft:entity.pillager.ambient','minecraft:entity.vindicator.ambient','minecraft:entity.evoker.ambient','minecraft:entity.piglin.ambient','minecraft:entity.zombie.ambient','minecraft:entity.skeleton.ambient','minecraft:entity.iron_golem.hurt','minecraft:entity.cat.ambient','minecraft:entity.wolf.ambient','minecraft:entity.fox.ambient','minecraft:entity.chicken.ambient','minecraft:entity.cow.ambient','minecraft:entity.player.hurt','minecraft:entity.player.death','minecraft:entity.player.levelup','minecraft:entity.experience_orb.pickup','minecraft:block.note_block.harp','minecraft:block.note_block.bell','minecraft:block.bell.use','minecraft:block.anvil.use','minecraft:block.chest.open','minecraft:item.book.page_turn','minecraft:ui.toast.challenge_complete'];

export const PARTICLES=['minecraft:happy_villager','minecraft:angry_villager','minecraft:heart','minecraft:note','minecraft:enchant','minecraft:witch','minecraft:flame','minecraft:smoke','minecraft:cloud','minecraft:portal','minecraft:end_rod','minecraft:totem_of_undying','minecraft:glow','minecraft:crit','minecraft:soul_fire_flame'];

export const MOBS=['minecraft:zombie','minecraft:husk','minecraft:drowned','minecraft:skeleton','minecraft:stray','minecraft:spider','minecraft:cave_spider','minecraft:creeper','minecraft:enderman','minecraft:witch','minecraft:slime','minecraft:phantom','minecraft:pillager','minecraft:vindicator','minecraft:blaze','minecraft:ghast','minecraft:magma_cube','minecraft:wither_skeleton','minecraft:piglin','minecraft:hoglin','minecraft:guardian','minecraft:silverfish','minecraft:wolf','minecraft:fox','minecraft:cow','minecraft:pig','minecraft:sheep','minecraft:chicken','minecraft:rabbit'];

export const SLOTS=[['mainHand','Правая рука'],['offHand','Левая рука'],['head','Голова'],['chest','Тело'],['legs','Ноги'],['feet','Ступни']];

/** Checks one field value; returns an error message or null. */
export function fieldError(field,value,ctx){
  const f=FIELDS[field];
  switch(f.type){
    case 'quest':return ctx.questIds.has(value)?null:`${ctx.where} не выбрано существующее задание`;
    case 'flag':return typeof value==='string'&&value.trim()&&value.length<=60?null:'Укажите название отметки (до 60 символов)';
    case 'var':return isVarName(value)?null:'Укажите название переменной (до 40 символов)';
    case 'skill':return ctx.skillIds?.has(value)?null:`${ctx.where}: выберите навык`;
    case 'node':return ctx.nodeIds?.has(value)?null:`${ctx.where}: выберите реплику или ответ`;
    case 'item':return isId(value)?null:'Укажите предмет в виде minecraft:название';
    case 'sound':return isId(value)?null:'Укажите звук в виде minecraft:entity.villager.ambient';
    case 'particle':return isId(value)?null:'Укажите частицы в виде minecraft:heart';
    case 'command':return typeof value==='string'&&value.trim()&&value.length<=500?null:'Введите команду (до 500 символов)';
    case 'select':return f.options.some(([v])=>v===value)?null:`${f.label}: выберите значение`;
    case 'number':{
      const ok=typeof value==='number'&&Number.isFinite(value)&&value>=f.min&&value<=f.max&&(!f.int||Number.isInteger(value));
      return ok?null:`${f.label}: ${f.int?'целое ':''}число от ${f.min} до ${f.max}`;
    }
  }
  return null;
}
export const isVarName=v=>typeof v==='string'&&v.trim().length>0&&v.length<=40;
export const isId=v=>typeof v==='string'&&ID_RE.test(v);
export const optionalId=v=>v===''||isId(v);

/** Default params when the user switches a node to another condition/action. */
export function defaultParams(kind,id){
  const def=(kind==='condition'?CONDITIONS:ACTIONS)[id],params=kind==='condition'?{test:id}:{action:id};
  for(const name of def?.fields||[]){const f=FIELDS[name];params[f.key]=f.def??'';}
  return params;
}

/** Short human text of the parameters for node cards and the preview log. {@code lookup}: {quest(id), node(id)} titles. */
export function describeParams(kind,params,lookup={}){
  const questTitle=lookup.quest||(()=>''),nodeTitle=lookup.node||(()=>'');
  const def=(kind==='condition'?CONDITIONS:ACTIONS)[kind==='condition'?params.test:params.action];
  if(!def)return '';
  return def.fields.map(name=>{const f=FIELDS[name],v=params[f.key];
    if(f.type==='quest')return questTitle(v)?`«${questTitle(v)}»`:'';
    if(f.type==='select')return f.options.find(([o])=>o===v)?.[1]||'';
    if(f.type==='flag'||f.type==='var')return v?`«${v}»`:'';
    if(f.type==='node')return nodeTitle(v)?`«${nodeTitle(v)}»`:'';
    if(f.type==='skill')return (lookup.skill?.(v))||v||'';
    if(name==='count'||name==='particleCount')return `×${v}`;
    if(name==='percent')return `${v}%`;
    return String(v??'').replace(/^minecraft:/,'');
  }).filter(Boolean).join(' ');
}

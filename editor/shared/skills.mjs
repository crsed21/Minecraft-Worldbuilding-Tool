// Character skills: the project's list (editable in Studio) and the default set.

/** Default set: the ten skills with card art in the mod (textures/gui/skills/<id>.png). Ids stay stable. */
export const DEFAULT_SKILLS=[
  ['logic','Логика','Разум','Анализ фактов и поиск противоречий.'],
  ['encyclopedia','Энциклопедия','Разум','Знания об истории, мире и событиях.'],
  ['perception','Внимательность','Чутьё','Обнаружение скрытых деталей и улик.'],
  ['persuasion','Убеждение','Общение','Влияние на решения собеседников.'],
  ['authority','Авторитет','Общение','Давление, угрозы и запугивание.'],
  ['deception','Обман','Общение','Ложь, блеф и манипуляции.'],
  ['empathy','Эмпатия','Чутьё','Понимание чувств и мотивов людей.'],
  ['intuition','Интуиция','Чутьё','Предчувствия и неочевидные догадки.'],
  ['occultism','Оккультизм','Разум','Знания о магии, культах и сверхъестественном.'],
  ['luck','Удача','Удача','Неожиданные возможности и благоприятные исходы проверок.'],
].map(([id,name,group,description])=>({id,name,group,description,start:1,max:10}));

export const defaultSkillSet=()=>({startPoints:3,list:DEFAULT_SKILLS.map(s=>({...s}))});

/** A player's level of a skill: what they put in, or the starting value. */
export function skillLevel(project,state,id){
  const def=project?.skills?.list.find(s=>s.id===id);
  return Number(state?.skills?.[id]??def?.start??0);
}

export const skillName=(project,id)=>project?.skills?.list.find(s=>s.id===id)?.name||id;

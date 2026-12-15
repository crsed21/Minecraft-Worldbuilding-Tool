// Where "Send to game" writes packs.
import path from 'node:path';

export const safeName=name=>(name||'project').replace(/[<>:"/\\|?*\x00-\x1f]/g,'_').trim().slice(0,80)||'project';
/** The pack folder inside a game folder. Accepts the game folder itself, its mods/config folders, or config\npcstudio. */
export function packFolder(chosen){
  const base=path.basename(chosen).toLowerCase();
  if(base==='npcstudio')return chosen;
  if(base==='config')return path.join(chosen,'npcstudio');
  if(base==='mods')return path.join(path.dirname(chosen),'config','npcstudio');
  return path.join(chosen,'config','npcstudio');
}

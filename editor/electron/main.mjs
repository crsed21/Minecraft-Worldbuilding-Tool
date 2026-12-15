import { app, BrowserWindow, ipcMain, dialog, Menu } from 'electron';
import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { parseProject, encodePack, decodePack } from '../shared/project.mjs';
import { safeName, packFolder } from '../shared/game-folder.mjs';

const here=path.dirname(fileURLToPath(import.meta.url));
let win,currentPath=null,latest=null,dirty=false,closing=false,autosaveTimer;
const draftPath=()=>path.join(app.getPath('userData'),'recovery.json');
const settingsPath=()=>path.join(app.getPath('userData'),'settings.json');
async function readSettings(){try{return JSON.parse(await fs.readFile(settingsPath(),'utf8'));}catch{return {};}}
async function writeSettings(s){await atomicWrite(settingsPath(),JSON.stringify(s,null,2));}

async function atomicWrite(target,data){const temporary=`${target}.tmp-${process.pid}`;try{await fs.writeFile(temporary,data);await fs.rename(temporary,target);}finally{await fs.unlink(temporary).catch(()=>{});}}
function adopt(project,isDirty){latest=parseProject(project);dirty=!!isDirty;}
async function save(project,as=false){
  let target=as?null:currentPath;
  if(!target){const result=await dialog.showSaveDialog(win,{title:'Сохранить проект',defaultPath:`${project.name.replace(/[<>:"/\\|?*]/g,'_')}.npcproj`,filters:[{name:'Проект NPC Studio',extensions:['npcproj']}]});if(result.canceled)return null;target=result.filePath;}
  await atomicWrite(target,JSON.stringify(project,null,2));currentPath=target;latest=project;dirty=false;await atomicWrite(draftPath(),JSON.stringify({project,dirty:false}));return {name:path.basename(target),path:target};
}
async function canLeave(){
  if(!dirty)return true;
  const {response}=await dialog.showMessageBox(win,{type:'question',buttons:['Сохранить','Не сохранять','Отмена'],defaultId:0,cancelId:2,title:'Несохранённый проект',message:'Сохранить изменения перед выходом из проекта?'});
  if(response===2)return false;if(response===0)return !!(await save(latest));return true;
}
function handler(name,fn){ipcMain.handle(name,async(event,...args)=>{
  if(event.sender!==win.webContents||event.senderFrame!==win.webContents.mainFrame)throw Error('Недопустимый источник запроса');
  try{return {ok:true,value:await fn(...args)};}catch(e){return {ok:false,error:e.message};}
});}
app.whenReady().then(()=>{
  win=new BrowserWindow({width:1500,height:940,minWidth:1080,minHeight:700,backgroundColor:'#101419',title:'NPC Studio',webPreferences:{preload:path.join(here,'preload.cjs'),contextIsolation:true,nodeIntegration:false,sandbox:true}});
  Menu.setApplicationMenu(Menu.buildFromTemplate([{label:'Правка',submenu:[{role:'cut'},{role:'copy'},{role:'paste'},{role:'selectAll'}]},{label:'Вид',submenu:[{role:'resetZoom'},{role:'zoomIn'},{role:'zoomOut'},{role:'togglefullscreen'}]}]));
  win.webContents.setWindowOpenHandler(()=>({action:'deny'}));win.webContents.on('will-navigate',event=>event.preventDefault());
  win.webContents.session.setPermissionRequestHandler((_wc,_permission,callback)=>callback(false));
  handler('project:initial',async()=>{
    try{const recovered=JSON.parse(await fs.readFile(draftPath(),'utf8'));if(recovered.dirty){const project=parseProject(recovered.project);const {response}=await dialog.showMessageBox(win,{type:'question',buttons:['Восстановить','Начать заново'],defaultId:0,message:'Найден несохранённый проект. Восстановить его?'});if(response===0){latest=project;dirty=true;return project;}}}catch{}return null;
  });
  handler('project:sync',async(project,isDirty)=>{adopt(project,isDirty);clearTimeout(autosaveTimer);autosaveTimer=setTimeout(()=>{atomicWrite(draftPath(),JSON.stringify({project:latest,dirty})).catch(()=>win.webContents.send('project:warning','Не удалось записать резервную копию. Сохраните проект вручную.'));},600);return null;});
  handler('project:save',async(project,as)=>save(parseProject(project),as));
  handler('project:open',async(project,isDirty)=>{
    adopt(project,isDirty);if(!await canLeave())return null;
    const result=await dialog.showOpenDialog(win,{properties:['openFile'],filters:[{name:'NPC Studio',extensions:['npcproj','npcpack','json']}]});if(result.canceled)return null;
    const target=result.filePaths[0];if((await fs.stat(target)).size>8*1024*1024)throw Error('Размер файла превышает 8 МБ');const bytes=await fs.readFile(target);
    const p=target.toLowerCase().endsWith('.npcpack')?await decodePack(bytes):parseProject(bytes.toString('utf8'));
    currentPath=target.toLowerCase().endsWith('.npcproj')?target:null;latest=p;dirty=false;return {project:p,name:path.basename(target)};
  });
  handler('project:new',async(project,isDirty)=>{adopt(project,isDirty);if(!await canLeave())return false;currentPath=null;return true;});
  handler('game:folder',async()=>(await readSettings()).gameFolder||null);
  handler('game:choose',async()=>{
    const settings=await readSettings();
    const result=await dialog.showOpenDialog(win,{title:'Папка игры Minecraft с модом NPC Studio',defaultPath:settings.gameFolder||app.getPath('appData'),
      buttonLabel:'Выбрать эту папку',properties:['openDirectory'],message:'Выберите папку игры (в ней лежат mods и config). Для тестового Minecraft — папку mod\\run.'});
    if(result.canceled)return null;
    settings.gameFolder=packFolder(result.filePaths[0]);await writeSettings(settings);return settings.gameFolder;
  });
  handler('game:send',async(project)=>{
    const p=parseProject(project),settings=await readSettings(),folder=settings.gameFolder;
    if(!folder)throw Error('Сначала выберите папку игры');
    const bytes=await encodePack(p);
    await fs.mkdir(folder,{recursive:true});
    const file=safeName(p.name)+'.npcpack',target=path.join(folder,file);
    // A renamed project replaces the file it was sent as before, so the game does not load two copies.
    settings.sent=settings.sent||{};const previous=settings.sent[p.id];
    await atomicWrite(target,bytes);
    if(previous&&previous!==file)await fs.unlink(path.join(folder,previous)).catch(()=>{});
    settings.sent[p.id]=file;await writeSettings(settings);
    return {path:target,folder};
  });
  handler('project:export',async(project)=>{
    const p=parseProject(project),bytes=await encodePack(p);const result=await dialog.showSaveDialog(win,{title:'Экспорт пакета NPC',defaultPath:`${p.name.replace(/[<>:"/\\|?*]/g,'_')}.npcpack`,filters:[{name:'Пакет NPC',extensions:['npcpack']}]});if(result.canceled)return null;await atomicWrite(result.filePath,bytes);return path.basename(result.filePath);
  });
  win.on('close',event=>{if(closing)return;event.preventDefault();(async()=>{try{if(!await canLeave())return;clearTimeout(autosaveTimer);await fs.unlink(draftPath()).catch(()=>{});closing=true;win.close();}catch(e){dialog.showErrorBox('Не удалось сохранить проект',e.message);}})();});
  win.loadFile(path.join(here,'../dist/index.html'));
});
app.on('window-all-closed',()=>app.quit());

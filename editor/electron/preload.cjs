const {contextBridge,ipcRenderer}=require('electron');
const call=async(name,...args)=>{const result=await ipcRenderer.invoke(name,...args);if(!result.ok)throw new Error(result.error);return result.value;};
contextBridge.exposeInMainWorld('studio',{
  initial:()=>call('project:initial'),gameFolder:()=>call('game:folder'),chooseGameFolder:()=>call('game:choose'),sendToGame:p=>call('game:send',p),sync:(p,d)=>call('project:sync',p,d),save:(p,as=false)=>call('project:save',p,as),open:(p,d)=>call('project:open',p,d),newProject:(p,d)=>call('project:new',p,d),exportPack:p=>call('project:export',p),
  onWarning:callback=>{const listener=(_,message)=>callback(message);ipcRenderer.on('project:warning',listener);return()=>ipcRenderer.removeListener('project:warning',listener);}
});

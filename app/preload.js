const {contextBridge,ipcRenderer}=require('electron');
contextBridge.exposeInMainWorld('venom',{
  call:(n,a)=>['init','versions','save','login','restore','logout','folder','install','play','dropProfile','mods','search','import','addMod','toggleMod','removeMod','addFile'].includes(n)&&ipcRenderer.invoke(n,a),
  on:(c,f)=>['progress','exit'].includes(c)&&ipcRenderer.on(c,(e,v)=>f(v))
});

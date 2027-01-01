const {app,BrowserWindow,ipcMain,shell,safeStorage,dialog}=require('electron');
const fs=require('fs'),path=require('path'),os=require('os');
const core=require('./core'),{login}=require('./auth'),mods=require('./mods');
let win,session,busy=false,running=false;
const data=f=>path.join(app.getPath('userData'),f);
const settings=()=>{const d={clientId:'',ram:Math.min(4096,Math.floor(os.totalmem()/2097152)),java:'java',version:'',profile:'1.21.11-fabric',profiles:[{id:'1.21.11-fabric',name:'1.21.11 Fabric',version:'1.21.11',fabric:true}]};try{return {...d,...JSON.parse(fs.readFileSync(data('settings.json')))}}catch{return d}};
const send=(c,v)=>{if(win&&!win.isDestroyed())win.webContents.send(c,v)};
async function signIn(refresh){
  const {clientId}=settings();if(!clientId)throw Error('Najpierw wpisz Client ID aplikacji Azure w ustawieniach.');
  session=await login(clientId,refresh,u=>shell.openExternal(u));
  if(safeStorage.isEncryptionAvailable())fs.writeFileSync(data('account.bin'),safeStorage.encryptString(session.refresh));
  return {name:session.name,skin:session.skin}
}
const handle=(n,f)=>ipcMain.handle(n,async(e,a)=>{try{return {ok:await f(a)}}catch(x){return {error:x.message}}});
handle('init',async()=>({settings:settings(),maxRam:Math.floor(os.totalmem()/1048576)}));
handle('versions',()=>core.versions());
handle('save',s=>{const n={...settings(),...s};n.ram=Math.max(1024,Math.min(+n.ram||2048,Math.floor(os.totalmem()/1048576)));fs.writeFileSync(data('settings.json'),JSON.stringify(n))});
handle('login',()=>signIn());
handle('restore',async()=>fs.existsSync(data('account.bin'))?signIn(safeStorage.decryptString(fs.readFileSync(data('account.bin')))):null);
handle('logout',()=>{session=null;fs.rmSync(data('account.bin'),{force:true})});
handle('folder',()=>shell.openPath(app.getPath('userData')));
function profile(){const s=settings(),p=s.profiles.find(x=>x.id===s.profile);if(!p||!/^\w[\w.-]*$/.test(p.id))throw Error('Wybierz profil.');return {...p,dir:path.join(data('minecraft'),'instances',p.id)}}
async function lock(f){if(busy||running)throw Error('Poczekaj na koniec operacji lub zamknij grę.');busy=true;try{return await f()}finally{busy=false}}
const modDir=()=>{const p=profile();if(!p.fabric)throw Error('Mody wymagają profilu z Fabric.');return [path.join(p.dir,'mods'),p.version]};
const job=play=>lock(async()=>{
  const p=profile(),root=data('minecraft');let last=0;
  const progress=(d,t)=>{if(Date.now()-last>100||d===t){last=Date.now();send('progress',[d,t])}};
  if(!play){await core.install(root,p.version,progress,p.fabric,p.dir);return}
  if(!session)throw Error('Zaloguj się kontem Microsoft.');
  await core.launch(root,p.version,{...settings(),...session,fabric:p.fabric,dir:p.dir},progress,c=>{running=false;send('exit',c)});
  running=true});
handle('install',()=>job(false));
handle('play',()=>job(true));
handle('dropProfile',()=>lock(async()=>{const p=profile();if(fs.existsSync(p.dir))await shell.trashItem(p.dir);
  const profiles=settings().profiles.filter(x=>x.id!==p.id);fs.writeFileSync(data('settings.json'),JSON.stringify({...settings(),profiles,profile:profiles[0]?.id||''}))}));
handle('mods',()=>mods.list(modDir()[0]));
handle('search',a=>mods.search(modDir()[1],a.query,a.offset));
handle('import',what=>lock(async()=>{const p=profile(),base=path.join(app.getPath('appData'),'ModrinthApp','profiles');
  const r=await dialog.showOpenDialog(win,{title:'Wybierz folder profilu',defaultPath:fs.existsSync(base)?base:app.getPath('appData'),properties:['openDirectory']});
  return r.canceled?'Anulowano.':mods.importFrom(r.filePaths[0],p.dir,p.version,p.fabric,what)}));
handle('addMod',id=>lock(()=>mods.add(...modDir(),id)));
handle('toggleMod',n=>lock(()=>mods.toggle(modDir()[0],n)));
handle('removeMod',n=>lock(()=>mods.remove(modDir()[0],n)));
handle('addFile',()=>lock(async()=>{const [dir]=modDir(),r=await dialog.showOpenDialog(win,{filters:[{name:'Mody',extensions:['jar']}],properties:['openFile','multiSelections']});
  fs.mkdirSync(dir,{recursive:true});for(const f of r.filePaths)fs.copyFileSync(f,path.join(dir,path.basename(f)))}));
app.whenReady().then(()=>{
  win=new BrowserWindow({width:1100,height:700,minWidth:860,minHeight:580,backgroundColor:'#08090C',autoHideMenuBar:true,webPreferences:{preload:path.join(__dirname,'preload.js')}});
  win.webContents.setWindowOpenHandler(()=>({action:'deny'}));
  win.webContents.on('will-navigate',e=>e.preventDefault());
  win.loadFile('index.html')
});
app.on('window-all-closed',()=>app.quit());

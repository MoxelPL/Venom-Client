const fs=require('fs'),path=require('path'),crypto=require('crypto');
const {spawn,execFile}=require('child_process');
const MANIFEST='https://piston-meta.mojang.com/mc/game/version_manifest_v2.json';
async function get(url){const r=await fetch(url,{headers:{'User-Agent':'MoxelPL/VenomClient/0.2.0'},signal:AbortSignal.timeout(120000)});if(!r.ok)throw Error(`Błąd pobierania ${r.status}: ${url}`);return r}
function safe(root,rel){const p=path.resolve(root,rel);if(!p.startsWith(path.resolve(root)+path.sep))throw Error('Niedozwolona ścieżka');return p}
const sha1=b=>crypto.createHash('sha1').update(b).digest('hex');
async function file(url,dest,hash){
  try{const b=await fs.promises.readFile(dest);if(sha1(b)===hash)return}catch{}
  let err;
  for(let i=0;i<3;i++)try{
    const b=Buffer.from(await(await get(url)).arrayBuffer());
    if(sha1(b)!==hash)throw Error('Zła suma kontrolna: '+path.basename(dest));
    await fs.promises.mkdir(path.dirname(dest),{recursive:true});
    await fs.promises.writeFile(dest,b);return
  }catch(e){err=e}
  throw err
}
async function versions(){
  const m=await(await get(MANIFEST)).json();
  return m.versions.filter(v=>v.releaseTime>='2022-06-07')
}
const allowed=rules=>!rules||rules.reduce((ok,r)=>{
  if(r.features||(r.os&&((r.os.name&&r.os.name!=='windows')||(r.os.arch&&r.os.arch!==process.arch))))return ok;
  return r.action==='allow'},false);
async function fabricJobs(root,id){
  const l=(await(await get('https://meta.fabricmc.net/v2/versions/loader/'+encodeURIComponent(id))).json()).find(x=>x.loader.stable);
  if(!l)throw Error('Fabric nie obsługuje tej wersji.');
  const p=await(await get(`https://meta.fabricmc.net/v2/versions/loader/${encodeURIComponent(id)}/${l.loader.version}/profile/json`)).json();
  const libs=[];
  for(const x of p.libraries){const [g,a,v,c]=x.name.split(':');
    const rel=`${g.replaceAll('.','/')}/${a}/${v}/${a}-${v}${c?'-'+c:''}.jar`,url=x.url.replace(/\/?$/,'/')+rel;
    libs.push([url,safe(root,'libraries/'+rel),x.sha1||(await(await get(url+'.sha1')).text()).trim()])}
  return {p,libs}
}
async function install(root,id,progress,fabric,dir){
  const v=(await versions()).find(x=>x.id===id);if(!v)throw Error('Nieznana wersja');
  const vf=safe(root,`versions/${id}/${id}.json`);
  await file(v.url,vf,v.sha1);
  const j=JSON.parse(await fs.promises.readFile(vf,'utf8'));
  const jar=safe(root,`versions/${id}/${id}.jar`);
  const jobs=[[j.downloads.client.url,jar,j.downloads.client.sha1]],cp=[];
  for(const l of j.libraries){const a=l.downloads&&l.downloads.artifact;if(!a||!allowed(l.rules))continue;
    const d=safe(root,'libraries/'+a.path);cp.push(d);jobs.push([a.url,d,a.sha1])}
  const ai=j.assetIndex,af=safe(root,`assets/indexes/${ai.id}.json`);
  await file(ai.url,af,ai.sha1);
  for(const o of Object.values(JSON.parse(await fs.promises.readFile(af,'utf8')).objects)){
    const rel=o.hash.slice(0,2)+'/'+o.hash;
    jobs.push(['https://resources.download.minecraft.net/'+rel,safe(root,'assets/objects/'+rel),o.hash])}
  if(fabric){const f=await fabricJobs(root,id);jobs.push(...f.libs);
    const mods=path.join(dir,'mods'),old=path.join(mods,'venom-managed.json');
    if(fs.existsSync(old)){for(const n of JSON.parse(fs.readFileSync(old,'utf8')))fs.rmSync(safe(mods,n),{force:true});fs.rmSync(old)}
    for(const m of ['fabric-api','sodium'])await require('./mods').add(mods,id,m,false);
    if(id==='1.21.11')await venomMod(dir);cp.unshift(...f.libs.map(x=>x[1]));
    j.mainClass=f.p.mainClass;j.arguments={jvm:[...j.arguments.jvm,...(f.p.arguments.jvm||[])],game:[...j.arguments.game,...(f.p.arguments.game||[])]}}
  let done=0,next=0;
  await Promise.all(Array.from({length:12},async()=>{while(next<jobs.length){await file(...jobs[next++]);progress(++done,jobs.length)}}));
  return {j,cp:[...cp,jar]}
}
function javaMajor(java){return new Promise((res,rej)=>execFile(java,['-version'],(e,o,err)=>{
  const m=/version "(\d+)/.exec(err||'');m?res(+m[1]):rej(Error('Nie znaleziono Javy. Zainstaluj Temurin lub wskaż java.exe w ustawieniach.'))}))}
async function findJava(preferred,need){
  const list=preferred&&preferred!=='java'?[preferred]:[];
  const {LOCALAPPDATA,ProgramFiles,JAVA_HOME}=process.env;
  if(JAVA_HOME)list.push(path.join(JAVA_HOME,'bin','javaw.exe'));
  for(const base of [LOCALAPPDATA&&path.join(LOCALAPPDATA,'Programs','Eclipse Adoptium'),...['Eclipse Adoptium','Java','Microsoft'].map(d=>ProgramFiles&&path.join(ProgramFiles,d))]){
    try{for(const d of fs.readdirSync(base))list.push(path.join(base,d,'bin','javaw.exe'))}catch{}}
  list.push('javaw');
  for(const java of list)try{if(await javaMajor(java)>=need)return java}catch{}
  throw Error(`Nie znaleziono Javy ${need} lub nowszej. Zainstaluj ją z adoptium.net.`)
}
async function venomMod(dir){
  const mods=path.join(dir,'mods'),jar=path.join(mods,'venomclient.jar'),base='https://github.com/MoxelPL/Venom-Client/releases/download/mod/';
  if(fs.existsSync(jar+'.disabled'))return;
  try{const hash=(await(await get(base+'venomclient.sha1')).text()).trim();await file(base+'venomclient.jar',jar,hash)}
  catch(e){if(!fs.existsSync(jar))throw Error('Nie udało się pobrać moda Venom: '+e.message)}
}
async function launch(root,id,opt,progress,onExit){
  const {j,cp}=await install(root,id,progress,opt.fabric,opt.dir);
  const java=await findJava(opt.java,j.javaVersion?.majorVersion||17);
  const game=opt.dir;await fs.promises.mkdir(game,{recursive:true});
  const vars={auth_player_name:opt.name,version_name:id,game_directory:game,assets_root:path.join(root,'assets'),assets_index_name:j.assetIndex.id,auth_uuid:opt.uuid,auth_access_token:opt.token,clientid:'',auth_xuid:'',user_type:'msa',version_type:j.type,natives_directory:path.join(root,'natives',id),launcher_name:'VenomClient',launcher_version:'0.4.0',classpath:cp.join(path.delimiter),classpath_separator:path.delimiter,library_directory:path.join(root,'libraries')};
  await fs.promises.mkdir(vars.natives_directory,{recursive:true});
  const fill=list=>list.flatMap(a=>typeof a==='string'?[a]:allowed(a.rules)?[].concat(a.value):[]).map(s=>s.replace(/\$\{(\w+)\}/g,(m,k)=>vars[k]??m));
  const args=[`-Xmx${opt.ram}M`,...fill(j.arguments.jvm),j.mainClass,...fill(j.arguments.game)];
  const log=fs.openSync(path.join(game,'venom-launch.log'),'w');
  const p=spawn(java,args,{cwd:game,stdio:['ignore',log,log]});
  await new Promise((res,rej)=>{p.once('spawn',res);p.once('error',rej)});
  p.once('exit',c=>{fs.closeSync(log);onExit(c)})
}
module.exports={get,file,safe,versions,install,launch};

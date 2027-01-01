const fs=require('fs'),path=require('path'),crypto=require('crypto');
const {get,file,safe}=require('./core');
const API='https://api.modrinth.com/v2/';
const json=async u=>(await get(API+u)).json();
const read=async dir=>{try{return JSON.parse(await fs.promises.readFile(path.join(dir,'venom-mods.json'),'utf8'))}catch{return {}}};
const write=(dir,r)=>fs.promises.writeFile(path.join(dir,'venom-mods.json'),JSON.stringify(r));
const present=(dir,n)=>n&&[n,n+'.disabled'].find(x=>fs.existsSync(safe(dir,x)));
async function add(dir,game,project,update=true,seen=new Set()){
  const p=await json('project/'+encodeURIComponent(project));
  if(seen.has(p.id))return;seen.add(p.id);
  await fs.promises.mkdir(dir,{recursive:true});
  const reg=await read(dir),have=present(dir,reg[p.id]?.file);
  if(have&&!update)return;
  const q=new URLSearchParams({loaders:'["fabric"]',game_versions:JSON.stringify([game])});
  const all=await json(`project/${p.id}/version?${q}`),v=all.find(x=>x.version_type==='release')||all[0];
  if(!v)throw Error(`${p.title} nie ma wersji dla ${game} (Fabric).`);
  const bad=v.dependencies.find(d=>d.dependency_type==='incompatible'&&present(dir,reg[d.project_id]?.file));
  if(bad)throw Error(`${p.title} koliduje z modem ${reg[bad.project_id].title}.`);
  for(const d of v.dependencies)if(d.dependency_type==='required'&&d.project_id)await add(dir,game,d.project_id,false,seen);
  const f=v.files.find(x=>x.primary)||v.files[0],off=have?.endsWith('.disabled');
  await file(f.url,safe(dir,f.filename+(off?'.disabled':'')),f.hashes.sha1);
  const now=await read(dir),old=present(dir,now[p.id]?.file);
  if(old&&now[p.id].file!==f.filename)await fs.promises.rm(safe(dir,old));
  now[p.id]={title:p.title,version:v.version_number,file:f.filename};await write(dir,now)
}
async function list(dir){
  const reg=Object.values(await read(dir));let names=[];try{names=await fs.promises.readdir(dir)}catch{}
  return names.filter(n=>/\.jar(\.disabled)?$/.test(n)).map(n=>{const base=n.replace(/\.disabled$/,''),m=reg.find(x=>x.file===base);
    return {file:n,title:m?.title||base,version:m?.version||'dodany ręcznie',enabled:n===base}})
}
function check(dir,n){if(path.basename(n)!==n||!/\.jar(\.disabled)?$/.test(n))throw Error('Nieprawidłowy plik');return safe(dir,n)}
const toggle=(dir,n)=>fs.promises.rename(check(dir,n),check(dir,n.endsWith('.disabled')?n.slice(0,-9):n+'.disabled'));
const remove=(dir,n)=>fs.promises.rm(check(dir,n));
async function search(game,query,offset=0){
  const q=new URLSearchParams({query,limit:20,offset,facets:JSON.stringify([['project_type:mod'],['categories:fabric'],['versions:'+game],['client_side!=unsupported']])});
  return (await json('search?'+q)).hits.map(h=>({id:h.project_id,title:h.title,author:h.author,text:h.description,icon:h.icon_url}))
}
async function importFrom(src,dst,game,fabric,what){
  let copied=0;const skipped=[];
  for(const folder of ['saves','resourcepacks','shaderpacks']){
    const from=path.join(src,folder);if(!what.includes(folder)||!fs.existsSync(from))continue;
    await fs.promises.mkdir(path.join(dst,folder),{recursive:true});
    for(const n of await fs.promises.readdir(from)){const to=path.join(dst,folder,n);
      if(fs.existsSync(to)){skipped.push(n+' (już jest)');continue}
      await fs.promises.cp(path.join(from,n),to,{recursive:true});copied++}}
  const opt=path.join(src,'options.txt'),mine=path.join(dst,'options.txt');
  if(what.includes('options')&&fs.existsSync(opt)){await fs.promises.mkdir(dst,{recursive:true});
    if(fs.existsSync(mine))await fs.promises.copyFile(mine,mine+'.bak');await fs.promises.copyFile(opt,mine);copied++}
  const from=path.join(src,'mods');
  if(what.includes('mods')&&fabric&&fs.existsSync(from)){
    const byHash={};
    for(const n of await fs.promises.readdir(from))if(n.endsWith('.jar'))byHash[crypto.createHash('sha1').update(await fs.promises.readFile(path.join(from,n))).digest('hex')]=n;
    const r=await fetch(API+'version_files',{method:'POST',headers:{'Content-Type':'application/json','User-Agent':'MoxelPL/VenomClient/0.5.0'},body:JSON.stringify({hashes:Object.keys(byHash),algorithm:'sha1'})});
    if(!r.ok)throw Error('Modrinth: błąd '+r.status);
    const found=await r.json(),mods=path.join(dst,'mods'),deps=[];await fs.promises.mkdir(mods,{recursive:true});
    for(const [hash,n] of Object.entries(byHash)){
      const v=found[hash],reg=await read(mods);
      if(!v){skipped.push(n+' (nieznany dla Modrinth)');continue}
      if(!v.game_versions.includes(game)||!v.loaders.includes('fabric')){skipped.push(n+' (zła wersja)');continue}
      if(present(mods,reg[v.project_id]?.file)||fs.existsSync(path.join(mods,n))){skipped.push(n+' (już jest)');continue}
      await fs.promises.copyFile(path.join(from,n),path.join(mods,n));copied++;
      reg[v.project_id]={title:n.replace(/\.jar$/,''),version:v.version_number,file:n};await write(mods,reg);
      deps.push(...v.dependencies.filter(x=>x.dependency_type==='required'&&x.project_id))}
    for(const x of deps)try{await add(mods,game,x.project_id,false)}catch(e){skipped.push(e.message)}
  }
  return `Skopiowano: ${copied}.`+(skipped.length?' Pominięto: '+skipped.join(', '):'')
}
module.exports={importFrom,add,list,toggle,remove,search};

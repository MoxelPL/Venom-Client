const $=i=>document.getElementById(i);let all=[],cfg={};
const say=t=>$('status').textContent=t;
async function call(n,a){const r=await venom.call(n,a);if(r.error){say(r.error);$('mstat').textContent=r.error;throw Error(r.error)}return r.ok}
function tab(t){document.querySelectorAll('section').forEach(s=>s.classList.toggle('on',s.id===t));document.querySelectorAll('nav button').forEach(b=>b.classList.toggle('on',b.dataset.t===t))}
document.querySelectorAll('nav button').forEach(b=>b.onclick=()=>tab(b.dataset.t));
$('splash').onclick=()=>$('splash').remove();
function list(){$('ver').replaceChildren(...all.filter(v=>v.type===$('type').value&&v.id.includes($('q').value.trim())).map(v=>new Option(v.id,v.id)))}
$('q').oninput=$('type').onchange=list;
const cur=()=>cfg.profiles.find(p=>p.id===cfg.profile);
function profiles(){$('prof').replaceChildren(...cfg.profiles.map(p=>new Option(`${p.name} (${p.version}${p.fabric?', Fabric':''})`,p.id)));$('prof').value=cfg.profile;$('found').replaceChildren();$('drop').textContent='Usuń profil'}
const keep=async()=>{await call('save',{profiles:cfg.profiles,profile:cfg.profile});profiles()};
$('prof').onchange=()=>{cfg.profile=$('prof').value;keep()};
$('make').onclick=async()=>{const version=$('ver').value,name=$('pname').value.trim()||version;if(!version)return say('Wybierz wersję.');
  const id='p'+Date.now().toString(36);cfg.profiles.push({id,name,version,fabric:$('fabric').checked});cfg.profile=id;await keep();say('Utworzono profil. Kliknij Zainstaluj.')};
$('drop').onclick=async()=>{if(!cur())return;if($('drop').textContent==='Usuń profil')return $('drop').textContent='Kliknij ponownie: folder trafi do Kosza';
  await call('dropProfile');cfg=(await call('init')).settings;profiles();say('Usunięto profil.')};
const el=(tag,text)=>Object.assign(document.createElement(tag),{textContent:text||''});
function card(title,text,icon,buttons){const c=el('div'),d=el('div');c.className='card';if(icon){const i=el('img');i.src=icon;i.alt='';c.append(i)}
  d.append(el('b',title),el('p',text));c.append(d,...buttons.map(([t,f])=>{const b=el('button',t);b.onclick=async()=>{b.disabled=true;$('mstat').textContent='Pracuję…';try{await f();$('mstat').textContent='Gotowe.';await installed()}finally{b.disabled=false}};return b}));return c}
async function installed(){const l=await call('mods');$('have').replaceChildren(...l.map(m=>card(m.title,m.version+(m.enabled?'':' (wyłączony)'),null,[[m.enabled?'Wyłącz':'Włącz',()=>call('toggleMod',m.file)],['Usuń',()=>call('removeMod',m.file)]])))}
let offset=0;
async function search(more){offset=more===true?offset+20:0;$('mstat').textContent='Szukam…';const l=await call('search',{query:$('mq').value,offset});$('mstat').textContent=l.length||offset?'':'Brak wyników.';
  const cards=l.map(m=>card(m.title,`${m.author}: ${m.text}`,m.icon,[['Zainstaluj',()=>call('addMod',m.id)]]));
  if(offset)$('found').append(...cards);else $('found').replaceChildren(...cards);$('more').hidden=l.length<20}
$('mq').onkeydown=e=>{if(e.key==='Enter')search()};
$('lupa').onclick=()=>search();$('more').onclick=()=>search(true);
$('imp').onclick=async()=>{$('imp').disabled=true;$('mstat').textContent='Importuję, to może potrwać…';
  try{const text=await call('import',[...document.querySelectorAll('.imp:checked')].map(x=>x.value));await installed();$('mstat').textContent=text;$('mstat').scrollIntoView()}finally{$('imp').disabled=false}};
$('addFile').onclick=async()=>{await call('addFile');await installed()};
document.querySelector('[data-t=mods]').addEventListener('click',async()=>{$('mstat').textContent='';$('have').replaceChildren();await installed();await search()});
function account(a){$('who').textContent=a?a.name:'Nie zalogowano';$('login').textContent=a?'Wyloguj':'Zaloguj przez Microsoft';$('head').replaceChildren();if(a?.skin){const i=new Image();i.src=a.skin;$('head').append(i)}$('login').dataset.in=a?'1':''}
$('login').onclick=async()=>{if($('login').dataset.in){await call('logout');account()}else{say('Dokończ logowanie w przeglądarce.');account(await call('login'));say('Zalogowano.')}};
async function run(n){const p=cur();if(!p)return say('Utwórz profil.');$('play').disabled=$('inst').disabled=true;say('Sprawdzanie plików…');
  try{await call(n);say(n==='play'?'Gra uruchomiona.':'Zainstalowano '+p.name+'.')}finally{$('play').disabled=$('inst').disabled=false}}
$('play').onclick=()=>run('play');$('inst').onclick=()=>run('install');
venom.on('progress',([d,t])=>{$('bar').value=d/t;say(`Pliki: ${d} z ${t}`)});
venom.on('exit',c=>say(c===0?'Gra zamknięta.':`Gra zakończyła się błędem (kod ${c}). Zajrzyj do venom-launch.log w folderze danych.`));
$('save').onclick=async()=>{await call('save',{ram:+$('ram').value,java:$('java').value.trim()||'java',clientId:$('clientId').value.trim()});tab('home');say('Zapisano ustawienia.')};
$('folder').onclick=()=>call('folder');
(async()=>{const i=await call('init');cfg=i.settings;$('ram').value=cfg.ram;$('ram').max=i.maxRam;$('java').value=cfg.java;$('clientId').value=cfg.clientId;
  profiles();all=await call('versions');list();profiles();say('Gotowe.');
  call('restore').then(a=>a&&account(a))})();

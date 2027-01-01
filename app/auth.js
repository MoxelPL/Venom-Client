const http=require('http'),crypto=require('crypto');
const TOKEN='https://login.microsoftonline.com/consumers/oauth2/v2.0/token';
async function call(url,body,token){
  const form=body instanceof URLSearchParams;
  const r=await fetch(url,{method:body?'POST':'GET',body:body&&(form?body:JSON.stringify(body)),
    headers:{Accept:'application/json',...(body&&!form&&{'Content-Type':'application/json'}),...(token&&{Authorization:'Bearer '+token})}});
  const d=await r.json().catch(()=>({}));
  if(!r.ok){const host=new URL(url).host;
    if(d.XErr)throw Error(`Konto Xbox odrzucone (kod ${d.XErr}). Sprawdź, czy masz profil Xbox i czy konto dziecka jest w rodzinie.`);
    if(r.status===403&&host==='api.minecraftservices.com')throw Error(`Minecraft odrzucił logowanie (403, ${new URL(url).pathname}): ${d.errorMessage||d.error||'serwer nie podał powodu'}`);
    throw Error(`Logowanie: błąd ${r.status} (${host})`)}
  return d
}
function browser(clientId,open){
  const verifier=crypto.randomBytes(32).toString('base64url'),state=crypto.randomBytes(16).toString('hex');
  return new Promise((resolve,reject)=>{
    let redirect;
    const server=http.createServer((req,res)=>{
      const q=new URL(req.url,redirect).searchParams;
      if(q.get('state')!==state){res.writeHead(404);return res.end()}
      res.end('Venom Client: wroc do aplikacji.');clearTimeout(timer);server.close();
      q.get('code')?resolve({grant_type:'authorization_code',code:q.get('code'),redirect_uri:redirect,code_verifier:verifier}):reject(Error('Logowanie anulowane'))});
    const timer=setTimeout(()=>{server.close();reject(Error('Upłynął czas logowania'))},300000);
    server.on('error',reject);
    server.listen(0,'localhost',()=>{
      redirect='http://localhost:'+server.address().port;
      open('https://login.microsoftonline.com/consumers/oauth2/v2.0/authorize?'+new URLSearchParams({client_id:clientId,response_type:'code',redirect_uri:redirect,scope:'XboxLive.signin offline_access',state,prompt:'select_account',code_challenge:crypto.createHash('sha256').update(verifier).digest('base64url'),code_challenge_method:'S256'}))})
  })
}
async function login(clientId,refresh,open){
  const grant=refresh?{grant_type:'refresh_token',refresh_token:refresh}:await browser(clientId,open);
  const ms=await call(TOKEN,new URLSearchParams({client_id:clientId,...grant}));
  const xbl=await call('https://user.auth.xboxlive.com/user/authenticate',{Properties:{AuthMethod:'RPS',SiteName:'user.auth.xboxlive.com',RpsTicket:'d='+ms.access_token},RelyingParty:'http://auth.xboxlive.com',TokenType:'JWT'});
  const xsts=await call('https://xsts.auth.xboxlive.com/xsts/authorize',{Properties:{SandboxId:'RETAIL',UserTokens:[xbl.Token]},RelyingParty:'rp://api.minecraftservices.com/',TokenType:'JWT'});
  const mc=await call('https://api.minecraftservices.com/authentication/login_with_xbox',{identityToken:`XBL3.0 x=${xsts.DisplayClaims.xui[0].uhs};${xsts.Token}`});
  const own=await call('https://api.minecraftservices.com/entitlements/mcstore',null,mc.access_token);
  const p=await call('https://api.minecraftservices.com/minecraft/profile',null,mc.access_token).catch(()=>null);
  if(!p)throw Error(own.items?.length?'Utwórz profil Minecraft w oficjalnym launcherze.':'To konto nie ma Minecraft: Java Edition.');
  return {refresh:ms.refresh_token,token:mc.access_token,name:p.name,uuid:p.id,skin:p.skins?.[0]?.url?.replace('http:','https:')}
}
module.exports={login};

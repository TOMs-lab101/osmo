/* Phase 1 AI integration: real providers/models/keys/tool state.
   Injected after approval.js. No mock providers, no fake connected,
   keys never returned to JS (masked label only, no last-4). */
(function(){
 if(!window.OsmoBridge||window.__osmoAiInit)return; window.__osmoAiInit=true;
 var verified=[], timeline=[], lastProvHash='';
 S.providers=[]; S.keys=[]; S.customEndpoints=[]; S.localModel.connected=false;

 window.pkLive=function(pk){return verified.indexOf(pk.id)>=0};
 function resultToast(r, okMsg){
   if(typeof r==='string'&&r.indexOf('ok:')===0){toast(okMsg);return true}
   toast(typeof r==='string'?r.replace(/^error:/,''):'Failed');return false;
 }
 function syncProviders(ev){
   verified=ev.verifiedCatalog||verified;
   var provs=ev.providers||[];
   var h=JSON.stringify(provs);
   if(h===lastProvHash)return; lastProvHash=h;
   S.providers=provs.map(function(p){
     var connected=p.status.indexOf('Connected')===0;
     return {id:p.id,name:p.name,status:'impl',state:connected?'Connected':p.status,
       url:p.baseUrl,models:(p.models||[]).map(function(m){
         return {id:m.id,name:m.id,cap:(m.supportsTools===true?'Tools':m.supportsTools===false?'No tools':'Tools unknown')+' · '+p.name,
           ctx:m.contextTokens?Math.round(m.contextTokens/1000)+'K':'—'}})};
   });
   if(!S.providers.length){
     S.providers=[{id:'none',name:'No provider configured',status:'plan',state:'Add a key in Models & Providers',models:[]}];
   }
   S.keys=provs.filter(function(p){return p.hasKey}).map(function(p){
     return {id:p.id,provider:p.name,label:p.name+' key',masked:'•••••••• saved in Keystore',
       status:p.status,last:p.active?'Active provider':''};
   });
   S.customEndpoints=provs.map(function(p){
     return {id:p.id,pid:p.id,name:p.name,url:p.baseUrl,
       mode:p.protocol==='ANTHROPIC_NATIVE'?'Anthropic':p.protocol==='GEMINI_NATIVE'?'Gemini':'Chat Completions',
       model:p.defaultModel||((p.models[0]||{}).id||''),ctx:'',ctxRaw:''};
   });
   var local=provs.filter(function(p){return /localhost|127\.0\.0\.1|192\.168\.|10\./.test(p.baseUrl)})[0];
   if(local){S.localModel.connected=true;S.localModel.url=local.baseUrl;
     S.localModel.model=local.defaultModel||((local.models[0]||{}).id||'');S.localModel.providerId=local.id;}
   else S.localModel.connected=false;
   if(window.__osmoRender)__osmoRender(); else render();
 }

 /* Model pick: real provider id + model id, confirmed by state push */
 window.pickModel=function(id,provider,status){
   try{OsmoBridge.selectModel(provider||'',id||'')}catch(e){toast('Bridge error: '+e);return}
   modelMenuOpen=false;closeSheet();toast('Default model: '+id);
 };
 /* 46-row catalog key */
 window.addProviderKey=function(pkId,b,c,d,el){
   var pk=pkById(pkId);if(!pk)return;
   var row=el&&el.closest?el.closest('.pkrow'):null;
   var input=row?row.querySelector('.pkin'):null;
   var v=input?input.value.trim():'';
   if(!v){toast('Paste your '+pk.name+' key first');if(input)input.focus();return}
   if(verified.indexOf(pkId)<0){
     toast(pk.name+': no verified endpoint in this build — use Local / custom endpoint with its real URL');return;
   }
   var r; try{r=OsmoBridge.addCatalogKey(pkId,v)}catch(e){r='error:'+e}
   if(input)input.value='';
   if(resultToast(r,pk.name+' key saved — testing connection…')){pkOpen['top-'+pkId]=true;}
 };
 /* Provider sheet key (alias ids from mockup) */
 var ALIAS2CAT={nvidia:'nvidia-nim',openai:'openai-api',google:'gemini',anthropic:'anthropic',
   xai:'xai',deepseek:'deepseek',openrouter:'openrouter',groq:'groq',mistral:'mistral'};
 window.saveKey=function(id){
   var inp=document.getElementById('apikey');
   var v=inp?inp.value.trim():'';
   if(!v){toast('Paste a key first');return}
   var cat=ALIAS2CAT[id]||id;
   var r; try{r=OsmoBridge.addCatalogKey(cat,v)}catch(e){r='error:'+e}
   if(inp)inp.value='';
   if(resultToast(r,'Key saved — testing connection…'))closeSheet();
 };
 window.removeKey=function(id){
   var r; try{r=OsmoBridge.removeKey(id)}catch(e){r='error:'+e}
   resultToast(r,'Key removed from Keystore');
 };
 /* Custom endpoint: real save + probe */
 window.saveEndpoint=function(id){
   var v=epFormValues();
   if(!v.name){toast('Give the endpoint a name');return}
   if(!/^https?:\/\/.+/.test(v.url)){toast('Enter an endpoint URL, like https://api.example.com/v1');return}
   var r; try{r=OsmoBridge.saveEndpoint(id||'',v.name,v.url,v.mode,v.model,v.key)}catch(e){r='error:'+e}
   if(resultToast(r,v.name+' saved — testing connection…')){pkAdvOpen=true;closeSheet();renderKeepScroll();}
 };
 window.testEndpoint=function(){
   var v=epFormValues(),out=document.getElementById('epTestOut');
   if(!/^https?:\/\/.+/.test(v.url)){out.textContent='Enter an endpoint URL first.';return}
   if(!v.name)v.name='Custom endpoint';
   var r; try{r=OsmoBridge.saveEndpoint('',v.name,v.url,v.mode,v.model,v.key)}catch(e){r='error:'+e}
   if(typeof r==='string'&&r.indexOf('ok:')===0){
     out.textContent='Saved and probing the real endpoint… result appears in the provider list status.';
     toast('Testing real endpoint…');
   }else out.textContent=String(r).replace(/^error:/,'');
 };
 /* Local endpoint: real save + probe, no mock test */
 window.testLocal=function(){
   var url=document.getElementById('lmUrl').value.trim();
   var model=document.getElementById('lmModel').value.trim();
   var keyEl=document.getElementById('lmKey');
   var key=keyEl?keyEl.value.trim():'';
   if(!/^https?:\/\/.+/.test(url)){toast('Enter an endpoint URL, like http://127.0.0.1:8000/v1');return}
   if(!model){toast('Enter the model name');return}
   var name=S.localModel.runtime+' local';
   var r; try{r=OsmoBridge.saveEndpoint(S.localModel.providerId||'',name,url,'Chat Completions',model,key)}catch(e){r='error:'+e}
   if(keyEl)keyEl.value='';
   if(resultToast(r,model+' saved — probing '+url+'…')){closeSheet();renderKeepScroll();}
 };
 window.useLocalModel=function(){
   if(!S.localModel.providerId){toast('No local endpoint saved yet');return}
   try{OsmoBridge.selectModel(S.localModel.providerId,S.localModel.model)}catch(e){}
   toast('Default model: '+S.localModel.model+' (local)');
 };
 window.disconnectLocal=function(){
   if(S.localModel.providerId){
     var r; try{r=OsmoBridge.removeKey(S.localModel.providerId)}catch(e){r='error:'+e}
     resultToast(r,'Local key removed; endpoint config kept in Advanced');
   }
 };

 /* Tool execution card in chat from real timeline */
 var origChat=window.vChat;
 if(origChat)window.vChat=function(){
   var h=origChat();
   if(!timeline.length||h.indexOf('class="msgs"')<0)return h;
   var rows=timeline.slice(-6).map(function(t){
     return '<span class="sub" style="display:block;padding:3px 0">'+esc(t)+'</span>'}).join('');
   var card='<div class="card" style="margin:8px 0"><div class="row"><span class="ic a" style="width:40px;height:40px;border-radius:13px;display:grid;place-items:center;background:rgba(var(--fg),.12)">'+ic('zap')+'</span>'+
     '<div class="grow"><b>Tool execution</b><div class="small mut">Real backend steps</div>'+rows+'</div></div></div>';
   var i=h.lastIndexOf('</div>');return h.slice(0,i)+card+h.slice(i);
 };

 var origEvent=window.__osmoEvent;
 window.__osmoEvent=function(json){
   try{var ev=typeof json==='string'?JSON.parse(json):json;
     if(ev&&ev.type==='state'){timeline=ev.timeline||timeline;}
   }catch(e){}
   if(origEvent)origEvent(json);
   try{var ev2=typeof json==='string'?JSON.parse(json):json;
     if(ev2&&ev2.type==='state')syncProviders(ev2);}catch(e){}
 };
 try{var st=JSON.parse(OsmoBridge.getState());window.__osmoEvent(st)}catch(e){}
})();

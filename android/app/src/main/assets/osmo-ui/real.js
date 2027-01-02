/* Real-data pass: no fake recents/account/goals/feed/camera/live/voice.
   Injected after ai.js. Backend: Room history+goals(preferences),
   getUserMedia camera, MediaProjection screen share, native STT/TTS. */
(function(){
 if(!window.OsmoBridge||window.__osmoRealInit)return; window.__osmoRealInit=true;
 /* ---- remove fake data ---- */
 S.convs=[];S.goals=[];S.feed=[];S.interests=[];
 S.account={name:'Not signed in',email:'',signedIn:false,sync:false,personalize:false,gmail:false,calendar:false,drive:false};
 var screenShare=false,lastGoalsHash='',lastRecHash='';

 /* ---- sidebar: OSMO own, black/grey, no blue Chat pill ---- */
 var style=document.createElement('style');
 style.textContent='.dchatpill{background:rgba(var(--fg),.14)!important;color:var(--ink)!important;box-shadow:none!important;border:1px solid rgba(var(--fg),.18)}'+
  '.davatar{background:rgba(var(--fg),.14)!important;color:var(--ink)!important}'+
  '#osmoCamVideo{position:absolute;inset:0;width:100%;height:100%;object-fit:cover;background:#000}'+
  '.camctrls{position:absolute;left:0;right:0;bottom:96px;display:flex;gap:10px;justify-content:center;z-index:5;flex-wrap:wrap;padding:0 16px}'+
  '.camctrls button{background:rgba(20,20,22,.82);color:#fff;border:1px solid rgba(255,255,255,.25);border-radius:999px;padding:11px 16px;font-weight:700}'+
  '#liveReal{position:absolute;left:12px;right:12px;bottom:96px;z-index:30;background:rgba(12,12,14,.92);border:1px solid rgba(255,255,255,.16);border-radius:24px;padding:16px;color:#fff;backdrop-filter:blur(18px)}'+
  '#liveReal .lt{max-height:180px;overflow:auto;line-height:1.55}'+
  '#liveReal .lu{color:#9a9aa2}#liveReal .la{color:#fff}';
 document.head.appendChild(style);

 window.renderDrawer=function(){
  var items=[['chat','Chat','chat'],['goals','Goals','target'],['approvals','Approvals','shield'],
   ['camera','Camera','cam'],['models','Models & Providers','cpu'],['history','History','history'],
   ['plugins','Plugins','plug'],['settings','Settings','gear']];
  var rec=S.convs.length?S.convs.map(function(c){
    return '<button type="button" class="dconv" data-drawer="go:chat"><span class="t">'+esc(c.t)+'</span></button>'}).join('')
   :'<div class="small mut" style="padding:6px 10px">No conversations yet — your real chats will appear here.</div>';
  drawerEl.innerHTML='<div class="dscroll">'+
   '<div class="dhead"><h2>OSMO</h2><span class="small mut">phone agent</span></div>'+
   '<nav class="dnav" aria-label="OSMO sections">'+
   items.map(function(x){return '<button type="button" class="ditem'+(S.screen===x[0]?' on':'')+'" data-drawer="go:'+x[0]+'">'+ic(x[2])+x[1]+'</button>'}).join('')+
   '</nav><div class="dlabel">Recent chats</div><div id="dRecents">'+rec+'</div>'+
   '<div style="padding:16px 10px 6px" class="tiny mut">'+esc(S.provider)+' · '+esc(S.model)+
   '<br>Screen sharing '+(screenShare?'on':'off')+'</div></div>'+
   '<div class="dbottom"><button type="button" class="dchatpill" data-drawer="go:chat" aria-label="Open chat">'+ic('compose')+'Chat</button>'+
   '<button type="button" class="davatarwrap" data-drawer="go:settings" aria-label="Not signed in — settings">'+
   '<span class="davatar">'+ic('user',22)+'</span></button></div>'+
   '<div class="tiny mut" style="padding:0 16px 14px">Not signed in · account sign-in is planned</div>';
 };
 window.openConv=function(){go('chat')};
 window.newChat=function(){go('chat');toast('One real conversation thread in this build — history is kept')};
 window.signIn=function(){toast('Account sign-in is planned — no account is connected')};
 window.signOut=function(){toast('Not signed in')};

 /* ---- goals: real Room-backed CRUD via bridge ---- */
 function persistGoals(){
   var r;try{r=OsmoBridge.saveGoalsJson(JSON.stringify(S.goals))}catch(e){r='error:'+e}
   if(!(typeof r==='string'&&r.indexOf('ok:')===0))toast(String(r).replace(/^error:/,''));
 }
 var origSaveGoal=window.saveGoal;
 window.saveGoal=function(){
   var title=document.getElementById('goalTitle').value.trim();
   if(!title){toast('Give the goal a name first');return}
   var why=document.getElementById('goalWhy').value.trim()||'A goal you set for yourself.';
   var mile=document.getElementById('goalMile').value.trim()||'Define the first milestone';
   var when=document.getElementById('goalWhen').value.trim()||'Ongoing';
   S.goals.unshift({id:'g'+Date.now(),icon:'target',title:title,why:why,deadline:when,checkins:[],
     milestones:[[mile,false]],next:'Start with: '+mile});
   persistGoals();closeSheet();render();toast('Goal saved on this device');
 };
 window.toggleMilestone=function(gid,i){
   var g=S.goals.filter(function(x){return x.id===gid})[0];if(!g)return;
   g.milestones[i][1]=!g.milestones[i][1];persistGoals();render();
 };
 window.saveCheckIn=function(gid){
   var g=S.goals.filter(function(x){return x.id===gid})[0];if(!g)return;
   var v=document.getElementById('checkinNote').value.trim();
   g.checkins.unshift(new Date().toLocaleDateString()+(v?' · '+v:' · Checked in'));
   persistGoals();closeSheet();render();toast('Check-in saved');
 };
 window.deleteGoal=function(gid){
   S.goals=S.goals.filter(function(x){return x.id!==gid});persistGoals();render();toast('Goal deleted');
 };

 /* ---- feed: honest empty, no fake news ---- */
 window.vFeed=function(){
  return appbar('Feed','Recommendations',{})+
   '<div class="card" style="margin-top:14px"><b>No feed source connected yet</b>'+
   '<p class="small mut" style="line-height:1.6">OSMO does not invent news. When a real feed source is connected, items picked from your goals will appear here. Your goals themselves are real and saved on this device.</p>'+
   '<button class="btn primary" data-act="go" data-arg="goals">Open your goals</button></div>';
 };

 /* ---- attach: images/files actually reach backend ---- */
 var origReply=window.reply;
 window.reply=function(t,atts){
   atts=atts||[];
   var img=atts.filter(function(a){return a.kind==='image'&&a.url})[0];
   var file=atts.filter(function(a){return a.kind!=='image'&&a.file})[0];
   if(img){
     fetch(img.url).then(function(r){return r.blob()}).then(function(b){
       var rd=new FileReader();
       rd.onload=function(){
         var dataUrl=String(rd.result||'');var b64=dataUrl.split(',')[1]||'';
         S.streaming=true;S.aiState='thinking';render();
         try{OsmoBridge.sendWithImage(t||'',b64,b.type||'image/jpeg')}
         catch(e){toast('Bridge error: '+e)}
       };
       rd.readAsDataURL(b);
     }).catch(function(){toast('Could not read that image')});
     return;
   }
   if(file){
     file.file.text().then(function(txt){
       origReply((t?t+'\n\n':'')+'Attached file '+file.name+':\n'+txt.slice(0,6000),[]);
     }).catch(function(){toast('Could not read that file')});
     return;
   }
   if(atts.length){toast('Attachment preview only — pick an image or text file to send it to OSMO');}
   origReply(t,atts);
 };
 var origAdd=window.addAttachFiles;
 window.addAttachFiles=function(files,kind){
   var added=0;
   Array.prototype.forEach.call(files,function(f){
     var isImg=kind==='image'||(f.type&&f.type.indexOf('image/')===0);
     S.attachments.push({id:'att'+Date.now()+'-'+added,kind:isImg?'image':'file',
       name:f.name,size:f.size,file:f,url:isImg?URL.createObjectURL(f):null});
     added++;
   });
   if(added){render();toast(added+' attachment added — send when ready')}
 };

 /* ---- camera: real getUserMedia inside Camera tab ---- */
 var camStream=null,camOn=false,facing='environment',torch=false;
 function stopCam(){if(camStream){camStream.getTracks().forEach(function(t){t.stop()});camStream=null}camOn=false}
 function startCam(){
   if(!navigator.mediaDevices||!navigator.mediaDevices.getUserMedia){
     toast('Camera is not available in this WebView');return}
   navigator.mediaDevices.getUserMedia({video:{facingMode:facing},audio:false})
    .then(function(st){camStream=st;camOn=true;attachVideo();render()})
    .catch(function(e){toast('Camera blocked: '+(e&&e.name?e.name:e)+' — allow camera permission and tap Camera on')});
 }
 function attachVideo(){
   var v=document.getElementById('osmoCamVideo');
   if(v&&camStream&&v.srcObject!==camStream){v.srcObject=camStream;v.play&&v.play().catch(function(){})}
 }
 setInterval(function(){if(S.screen==='camera')attachVideo()},600);
 window.vCamera=function(){
  return '<div class="cameraview" aria-label="Camera">'+
   (camOn?'<video id="osmoCamVideo" autoplay playsinline muted></video>'
        :'<div style="position:absolute;inset:0;display:grid;place-items:center;background:#000;color:#fff;text-align:center;padding:24px"><div><h3>Camera is off</h3><p class="small" style="color:#aaa">Tap Camera on for a real preview. Nothing is captured until you tap Ask about this.</p></div></div>')+
   '<div class="camtop"><button type="button" class="cambtn" data-act="closeCamera" aria-label="Close camera">'+ic('x')+'</button>'+
   '<span class="campill">'+(camOn?'Camera on · '+(facing==='user'?'Front':'Rear'):'Camera off')+
   (screenShare?' · Screen sharing':'')+'</span></div>'+
   '<div class="camctrls">'+
   '<button data-real-cam="toggle">'+(camOn?'Camera off':'Camera on')+'</button>'+
   '<button data-real-cam="flip">Flip</button>'+
   '<button data-real-cam="flash">Flash '+(torch?'on':'off')+'</button>'+
   '<button data-real-cam="ask">Ask about this</button>'+
   '<button data-real-cam="share">'+(screenShare?'Stop screen share':'Share screen')+'</button>'+
   '<button data-real-cam="live">Talk live</button></div></div>';
 };
 window.openCamera=function(){go('camera');if(!camOn)startCam()};
 window.closeCamera=function(){stopCam();if(window.__liveReal)stopLiveReal();go('chat')};
 window.flipCamera=function(){facing=facing==='user'?'environment':'user';stopCam();startCam()};
 window.toggleCamFlash=function(){
   var track=camStream&&camStream.getVideoTracks()[0];
   if(!track){toast('Turn the camera on first');return}
   torch=!torch;
   track.applyConstraints({advanced:[{torch:torch}]})
     .then(function(){render()})
     .catch(function(){torch=false;toast('Flash is not supported on this camera')});
 };
 document.addEventListener('click',function(e){
   var b=e.target.closest?e.target.closest('[data-real-cam]'):null;if(!b)return;
   var a=b.getAttribute('data-real-cam');
   if(a==='toggle'){camOn?(stopCam(),render()):startCam()}
   else if(a==='flip')flipCamera();
   else if(a==='flash')toggleCamFlash();
   else if(a==='share'){try{screenShare?OsmoBridge.stopScreenShare():OsmoBridge.startScreenShare()}catch(err){toast(''+err)}}
   else if(a==='live')startLiveCall('camera');
   else if(a==='ask'){
     var v=document.getElementById('osmoCamVideo');
     if(!v||!camOn){toast('Turn the camera on first');return}
     var c=document.createElement('canvas');c.width=v.videoWidth||640;c.height=v.videoHeight||480;
     c.getContext('2d').drawImage(v,0,0,c.width,c.height);
     var b64=c.toDataURL('image/jpeg',0.82).split(',')[1]||'';
     go('chat');S.streaming=true;S.aiState='thinking';render();
     try{OsmoBridge.sendWithImage('What do you see in this camera photo? Describe it and help with anything visible.',b64,'image/jpeg')}
     catch(err){toast('Bridge error: '+err)}
   }
 });

 /* ---- voice note + live: native STT/TTS, real transcript ---- */
 var voiceMode=null,liveTurnsReal=[],liveAiBase=0;
 window.startVoiceNote=function(){
   if(S.rec||S.streaming)return;closeSheet();
   voiceMode='note';S.rec=true;recSec=0;render();
   clearInterval(recTimer);
   recTimer=setInterval(function(){recSec++;var t=document.getElementById('recTimer');if(t)t.textContent=liveFmt(recSec)},1000);
   try{OsmoBridge.startListening('note')}catch(e){toast(''+e)}
 };
 window.cancelVoiceNote=function(){try{OsmoBridge.stopListening()}catch(e){}stopRecClock();voiceMode=null;render()};
 window.sendVoiceNote=function(){
   /* STT final result sends automatically; this stops listening to finish */
   try{OsmoBridge.stopListening()}catch(e){}
   toast('Finishing voice note…');
 };
 function liveSheet(){
   var old=document.getElementById('liveReal');if(old)old.remove();
   var d=document.createElement('div');d.id='liveReal';
   d.innerHTML='<div class="row"><b class="grow">Live with OSMO</b><span class="small" id="liveState">Listening…</span></div>'+
    '<div class="lt" id="liveTurnsReal">'+liveTurnsReal.map(function(t){
      return '<p class="'+(t.role==='user'?'lu':'la')+'">'+esc(t.text)+'</p>'}).join('')+'</div>'+
    '<div class="row" style="margin-top:12px;gap:10px">'+
    '<button class="btn grow" id="liveMicBtn">Speak</button>'+
    '<button class="btn grow" id="liveHangBtn" style="background:#E12D48;color:#fff">End</button></div>';
   document.getElementById('phone').appendChild(d);
   document.getElementById('liveHangBtn').onclick=function(){stopLiveReal()};
   document.getElementById('liveMicBtn').onclick=function(){
     try{OsmoBridge.stopSpeaking();OsmoBridge.startListening('live')}catch(e){toast(''+e)}};
 }
 window.__liveReal=false;
 function stopLiveReal(){
   window.__liveReal=false;voiceMode=null;
   try{OsmoBridge.stopListening();OsmoBridge.stopSpeaking()}catch(e){}
   var d=document.getElementById('liveReal');if(d)d.remove();
 }
 window.stopLive=stopLiveReal;
 window.startLiveCall=function(mode){
   closeDrawer();if(mode==='camera'&&S.screen!=='camera')go('camera');
   if(mode!=='camera'&&S.screen!=='chat')go('chat');
   window.__liveReal=true;voiceMode='live';liveTurnsReal=[];
   liveAiBase=S.msgs.filter(function(m){return m.role==='ai'}).length;
   liveSheet();
   try{OsmoBridge.startListening('live')}catch(e){toast(''+e)}
 };

 /* ---- state sync: goals/recents/screenShare/voice ---- */
 var origEvent=window.__osmoEvent;
 window.__osmoEvent=function(json){
   try{
     var ev=typeof json==='string'?JSON.parse(json):json;
     if(ev&&ev.type==='voice'){
       if(ev.kind==='partial'){
         if(ev.mode==='live'){var lt=document.getElementById('liveTurnsReal');
           if(lt)lt.innerHTML=liveTurnsReal.map(function(t){return '<p class="'+(t.role==='user'?'lu':'la')+'">'+esc(t.text)+'</p>'}).join('')+'<p class="lu">'+esc(ev.text)+'…</p>'}
       }else if(ev.kind==='final'&&ev.text){
         if(ev.mode==='note'){stopRecClock();voiceMode=null;
           S.msgs.push({role:'user',voice:true,voiceNote:true,dur:Math.max(1,recSec),text:ev.text});
           origReply(ev.text,[]);render();}
         else if(ev.mode==='live'){
           liveTurnsReal.push({role:'user',text:ev.text});liveSheet();
           liveAiBase=S.msgs.filter(function(m){return m.role==='ai'}).length;
           origReply(ev.text,[]);
         }
       }else if(ev.kind==='error'){
         if(ev.mode==='note'){stopRecClock();voiceMode=null;render()}
         toast(ev.text||'Voice input failed');
         var ls=document.getElementById('liveState');if(ls)ls.textContent='Tap Speak';
       }
       return;
     }
     if(ev&&ev.type==='state'){
       screenShare=!!ev.screenShare;
       var gh=JSON.stringify(ev.goals||[]);
       if(gh!==lastGoalsHash){lastGoalsHash=gh;S.goals=ev.goals||[]}
       var rh=JSON.stringify(ev.recents||[]);
       if(rh!==lastRecHash){lastRecHash=rh;
         S.convs=(ev.recents||[]).map(function(r){return{id:r.id,t:r.t,when:'',n:1}})}
       /* live AI reply -> transcript + TTS */
       if(window.__liveReal&&ev.messages){
         var ais=ev.messages.filter(function(m){return m.role!=='user'});
         if(ais.length>liveAiBase&&!ev.streaming){
           var txt=ais[ais.length-1].text;liveAiBase=ais.length;
           liveTurnsReal.push({role:'ai',text:txt});liveSheet();
           var ls2=document.getElementById('liveState');if(ls2)ls2.textContent='Speaking… tap Speak to reply';
           try{OsmoBridge.speak(txt)}catch(e){}
         }
       }
     }
   }catch(e){}
   if(origEvent)origEvent(json);
   if(S.screen==='camera')attachVideo();
 };
 S.tasks=[];S.memories=[];
 try{var st=JSON.parse(OsmoBridge.getState());window.__osmoEvent(st)}catch(e){}
 renderDrawer();
})();

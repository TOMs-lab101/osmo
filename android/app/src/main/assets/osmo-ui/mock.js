/* Remaining-mock pass: permissions/apps/tasks/plugins/skills/memory/
   settings/history are real backend state or honest Planned.
   Injected after real.js. No fake toggles or data. */
(function(){
 if(!window.OsmoBridge||window.__osmoMockInit)return; window.__osmoMockInit=true;
 var perms={},appsReal=[],tasksReal=[],convsReal=[],activeConv='main',convMeta={};
 var lastSetHash='',lastMemHash='';
 S.tasks=[];S.memories=[];S.apps=[];
 S.policies={send:true,delete:true,pay:true,routine:false};
 function bridge(fn){try{return OsmoBridge[fn].apply(OsmoBridge,[].slice.call(arguments,1))}catch(e){toast('Bridge error: '+e);return null}}
 function persistSettings(){var r=bridge('saveSettingsJson',JSON.stringify(S.settings));
   if(r&&String(r).indexOf('ok:')!==0)toast(String(r).replace(/^error:/,''));}
 function persistMemories(){var r=bridge('saveMemoriesJson',JSON.stringify(S.memories));
   if(r&&String(r).indexOf('ok:')!==0)toast(String(r).replace(/^error:/,''));}
 function persistMeta(){bridge('saveConvMetaJson',JSON.stringify(convMeta))}

 /* ---- plugins / skills: real built-ins, planned cannot connect ---- */
 S.plugins=[
  {id:'p1',name:'Phone Control',icon:'phone',desc:'Observe, tap, type and verify on this device via AccessibilityService.',state:'available',status:'part',tools:['observe_screen','tap','type_text','launch_app','verify_state'],perms:['Accessibility service']},
  {id:'p2',name:'Web Search',icon:'globe',desc:'Search the web and cite sources in answers.',state:'available',status:'plan',tools:['web_search','fetch_page'],perms:['Network access']},
  {id:'p3',name:'Calendar',icon:'cal',desc:'Read events, create reminders, check availability.',state:'available',status:'plan',tools:['list_events','create_event'],perms:['Read calendar','Write calendar']},
  {id:'p4',name:'Files & Documents',icon:'file',desc:'Read and summarise documents you attach or pick.',state:'available',status:'plan',tools:['read_document','summarise'],perms:['File picker access only']},
  {id:'p5',name:'Smart Home',icon:'wifi',desc:'Control Wi-Fi / Bluetooth devices on your network.',state:'available',status:'plan',tools:['list_devices','set_device_state'],perms:['Local network','Bluetooth']}];
 S.skills=[
  {id:'s1',name:'Phone Operator',icon:'zap',desc:'Structured intent → plan → act → verify loop for app tasks.',on:true,status:'part',ver:'built-in'},
  {id:'s2',name:'Message Drafting',icon:'msg',desc:'Drafts messages; never sends without approval.',on:true,status:'impl',ver:'built-in'},
  {id:'s3',name:'Demo Presenter',icon:'play',desc:'Guided showcase flow with safe fallback steps.',on:false,status:'plan',ver:'planned'},
  {id:'s4',name:'Study Helper',icon:'brain',desc:'PCM explanations, step-by-step problem solving.',on:false,status:'plan',ver:'planned'},
  {id:'s5',name:'Resin Business Helper',icon:'spark',desc:'Captions, pricing checks and DM reply drafts.',on:false,status:'plan',ver:'planned'}];
 window.togglePlugin=function(id){
   if(id==='p1'){go('apps');return}
   toast('Planned integration — nothing was connected');};
 window.toggleSkill=function(id){
   var s=S.skills.filter(function(x){return x.id===id})[0];if(!s)return;
   toast(s.status==='plan'?'Planned skill — not installed yet':'Built-in skill — always on in this build');};

 /* ---- policies: enforced in backend, not user-disableable ---- */
 window.togglePolicy=function(k){
   if(k==='routine')toast('Routine actions run without approval by design — configurable autonomy is planned');
   else toast('Always enforced by OSMO policy — this cannot be turned off');render();};

 /* ---- permissions: real status, buttons open real system screens ---- */
 function permRow(label,sub,on,kind){
   return '<div class="li"><span class="grow"><b class="small">'+label+'</b><span class="sub">'+sub+'</span></span>'+
    '<span class="b '+(on?'impl':'part')+'">'+(on?'Allowed':'Off')+'</span>'+
    '<button class="btn sm" data-real-perm="'+kind+'">'+(on?'Manage':'Allow')+'</button></div>';}
 window.toggleA11y=function(){bridge('openPermission','accessibility');
   toast('Opening Accessibility settings — enable OSMO Phone Control there')};
 window.toggleA11yField=function(k){
   var map={overlay:'overlay',notifAccess:'notifAccess',mic:'mic',camera:'camera',location:'location'};
   bridge('openPermission',map[k]||k);};
 document.addEventListener('click',function(e){
   var b=e.target.closest?e.target.closest('[data-real-perm]'):null;if(!b)return;
   bridge('openPermission',b.getAttribute('data-real-perm'));});
 window.vApps=function(){
  var list=appsReal.filter(function(a){return a.name.toLowerCase().indexOf(appQ.toLowerCase())>-1});
  var a11y=perms.accessibilityConnected?'Connected':(perms.accessibilityEnabled?'Enabled, not connected':'Off');
  return appbar('Apps & Devices','Real device state')+
  '<div class="card"><div class="row"><span class="ic" style="width:44px;height:44px;border-radius:15px;display:grid;place-items:center;background:var(--glass2)">'+ic('phone')+'</span>'+
  '<div class="grow"><b>This phone</b><div class="small mut" style="margin-top:2px">Accessibility: '+a11y+'</div></div>'+
  '<span class="b '+(perms.accessibilityConnected?'impl':'part')+'">'+a11y+'</span></div>'+
  (!perms.accessibilityConnected?'<p class="small mut" style="line-height:1.6;margin:12px 0 0">Phone control needs the accessibility service connected. Some OEM skins disconnect it silently — OSMO shows the real state instead of pretending.</p>':'')+
  '</div><div class="sec">Permissions (real)</div><div class="list">'+
  permRow('Accessibility service','Observe and act on screen for phone tasks',!!perms.accessibilityConnected,'accessibility')+
  permRow('Microphone','Voice notes and live talk',!!perms.mic,'mic')+
  permRow('Camera','Camera tab preview and photo questions',!!perms.camera,'camera')+
  permRow('Notifications','Task results and approval alerts',!!perms.notifications,'notifications')+
  permRow('Draw over other apps','Floating assistant over other apps',!!perms.overlay,'overlay')+
  permRow('Notification access','React to incoming messages you approve',!!perms.notifAccess,'notifAccess')+
  permRow('Location','Nearby places (not used yet)',!!perms.location,'location')+
  '<div class="li"><span class="grow"><b class="small">Screen sharing</b><span class="sub">MediaProjection, only while you start it</span></span>'+
  '<span class="b '+(perms.screenShare?'impl':'grey')+'">'+(perms.screenShare?'On':'Off')+'</span>'+
  '<button class="btn sm" data-real-perm="screenShare">'+(perms.screenShare?'Stop':'Start')+'</button></div></div>'+
  '<div class="sec">Installed apps ('+appsReal.length+')</div>'+
  '<div class="search" style="margin-bottom:12px">'+ic('search')+'<input placeholder="Search apps" value="'+esc(appQ)+'" data-search="app"></div>'+
  (list.length?'<div class="list">'+list.slice(0,120).map(function(a){
    return '<div class="li"><span class="ic">'+ic('apps')+'</span><span class="grow"><b class="small">'+esc(a.name)+'</b>'+
    '<span class="sub" style="font-family:monospace;font-size:10.5px">'+esc(a.pkg)+'</span></span>'+
    '<button class="btn sm" data-real-app="'+esc(a.pkg)+'">Open</button></div>'}).join('')+'</div>'
   :'<div class="card empty"><b>No apps found</b><p>Installed launchable apps will appear here.</p></div>')+
  '<div class="sec">Connected hardware</div><div class="card"><div class="row"><div class="grow"><b>Wi-Fi / Bluetooth devices</b>'+
  '<div class="small mut" style="line-height:1.55;margin-top:3px">Planned — discovery is not built yet.</div></div>'+badge('plan')+'</div></div>';};
 document.addEventListener('click',function(e){
   var b=e.target.closest?e.target.closest('[data-real-app]'):null;if(!b)return;
   var r=bridge('launchApp',b.getAttribute('data-real-app'));
   if(r&&String(r).indexOf('ok:')!==0)toast(String(r).replace(/^error:/,''));});

 /* ---- tasks: real task_runs + live timeline ---- */
 function taskState(t){return t.status==='RUNNING'?'running':t.status==='AWAITING_APPROVAL'?'approval':
   t.status==='COMPLETED'?'done':t.status==='CANCELLED'?'cancelled':'failed'}
 window.vTasks=function(){
  var run=tasksReal.filter(function(t){return taskState(t)==='running'||taskState(t)==='approval'});
  var past=tasksReal.filter(function(t){return taskState(t)!=='running'&&taskState(t)!=='approval'});
  function row(t){var st=taskState(t);
   return '<button class="li" data-act="openTask" data-arg="'+t.id+'"><span class="ic '+(st==='failed'?'r':st==='done'?'':'a')+'">'+
    ic(st==='done'?'check':st==='failed'?'warn':'task')+'</span><span class="grow"><b>'+esc(t.title)+'</b>'+
    '<span class="sub">'+esc(t.when)+(t.detail?' · '+esc(t.detail):'')+'</span></span>'+
    '<span class="b '+(st==='done'?'impl':'part')+'">'+esc(t.status)+'</span></button>'}
  return appbar('Tasks','Real phone-task history',
   {right:'<button class="iconbtn" data-act="go" data-arg="chat" aria-label="New task">'+ic('plus')+'</button>'})+
  '<div class="statgrid"><div class="stat"><b>'+run.length+'</b><span>Active</span></div>'+
  '<div class="stat"><b>'+tasksReal.filter(function(t){return t.status==='COMPLETED'}).length+'</b><span>Completed</span></div>'+
  '<div class="stat"><b>'+S.approvals.length+'</b><span>Approvals</span></div></div>'+
  '<div class="sec">Active</div>'+(run.length?'<div class="list">'+run.map(row).join('')+'</div>'
   :'<div class="card empty" style="padding:26px">'+ic('task')+'<b>No active tasks</b><p>Give OSMO a task in Chat and it will appear here.</p></div>')+
  '<div class="sec">History</div>'+(past.length?'<div class="list">'+past.map(row).join('')+'</div>'
   :'<div class="card empty"><b>No task history yet</b><p>Completed and failed phone tasks are recorded here.</p></div>');};
 window.openTask=function(id){curTask=id;go('taskDetail',{push:true})};
 window.vTaskDetail=function(){
  var t=tasksReal.filter(function(x){return String(x.id)===String(curTask)})[0];
  if(!t)return vTasks();
  return appbar('Task',t.when,{back:true})+
  '<h3 style="font-size:21px;line-height:1.3;margin:2px 0 8px">'+esc(t.title)+'</h3>'+
  '<div class="card"><b class="small">Status: '+esc(t.status)+'</b>'+
  '<p class="small mut" style="line-height:1.6;margin:8px 0 0">'+esc(t.detail||'No detail recorded.')+'</p></div>'+
  (taskState(t)==='running'?'<button class="btn danger" style="width:100%;margin-top:16px" data-act="cancelTask">Stop current task</button>':'')+
  '<button class="btn" style="width:100%;margin-top:12px" data-act="go" data-arg="chat">Ask OSMO in Chat</button>';};
 window.cancelTask=function(){bridge('stopGeneration');toast('Stop sent — current turn cancelled')};
 window.retryTask=function(){go('chat');toast('Ask again in Chat — OSMO re-observes before acting')};
 window.togglePlay=function(){toast('Live steps appear in Chat while a task runs')};

 /* ---- memory: real persisted CRUD, injected into prompt when on ---- */
 window.toggleMem=function(k){S.memToggles[k]=!S.memToggles[k];
   S.settings['mem_'+k]=S.memToggles[k];persistSettings();render();
   toast('Memory control saved on this device')};
 window.toggleMemItem=function(id){var m=S.memories.filter(function(x){return x.id===id})[0];
   if(m){m.on=!m.on;persistMemories();render()}};
 window.delMem=function(id){S.memories=S.memories.filter(function(x){return x.id!==id});
   persistMemories();render();toast('Memory deleted')};
 window.saveMem=function(){var v=document.getElementById('newmem').value.trim();
   if(!v){toast('Write the preference first');return}
   S.memories.unshift({id:'m'+Date.now(),t:v,src:'Saved by you',on:true});
   persistMemories();closeSheet();render();toast('Preference saved on this device')};
 window.eraseMemories=function(){S.memories=[];persistMemories();render();toast('All memories erased')};

 /* ---- settings: persisted; planned toggles cannot fake-on ---- */
 var plannedTgl={wake:'Wake word is planned — not listening in background',
   analytics:'Analytics is not built — nothing is collected',
   crash:'Crash reporting is not built — nothing is sent'};
 window.setVal=function(k,v){S.settings[k]=v;if(k==='appearance')applyTheme();
   persistSettings();render();};
 window.setTgl=function(k){
   if(plannedTgl[k]&&!S.settings[k]){toast(plannedTgl[k]);render();return}
   S.settings[k]=!S.settings[k];persistSettings();render();};
 window.acctTgl=function(k,label){toast(label+' needs account sign-in, which is planned')};
 window.editProfile=function(){toast('Account sign-in is planned — no profile to edit')};
 window.saveProfile=function(){toast('Account sign-in is planned')};
 window.exportData=function(){
   var data={exportedFrom:'OSMO',settings:S.settings,model:S.model,provider:S.provider,
     conversations:convsReal.map(function(c){return c.t}),
     goals:S.goals.map(function(g){return g.title}),
     memories:S.memories.map(function(m){return m.t})};
   var blob=new Blob([JSON.stringify(data,null,2)],{type:'application/json'});
   var a=document.createElement('a');a.href=URL.createObjectURL(blob);a.download='osmo-export.json';
   document.body.appendChild(a);a.click();a.remove();
   setTimeout(function(){URL.revokeObjectURL(a.href)},2000);toast('Export downloaded')};
 window.confirmErase=function(){
   openSheet('<div class="grab"></div><h3>Erase everything?</h3><p class="sub">All conversations, goals and memories on this device are deleted. Provider keys stay in Keystore.</p>'+
   '<div class="list"><button type="button" class="li" data-act="eraseAll"><span class="grow"><b class="signout">Erase everything</b></span></button>'+
   '<button type="button" class="li" data-act="closeSheet"><span class="grow"><b>Cancel</b></span></button></div>')};
 window.eraseAll=function(){var r=bridge('eraseAllData');
   S.memories=[];S.goals=[];closeSheet();render();renderDrawer();
   toast(r&&String(r).indexOf('ok:')===0?'Erased on this device':String(r||'Erase failed'))};

 /* ---- history: real multi-conversation ---- */
 function convTitle(c){return (convMeta[c.id]&&convMeta[c.id].title)||c.t||'Conversation'}
 window.vHistory=function(){
  var list=convsReal.filter(function(c){return convTitle(c).toLowerCase().indexOf(histQ.toLowerCase())>-1})
   .slice().sort(function(a,b){return ((convMeta[b.id]||{}).pin?1:0)-((convMeta[a.id]||{}).pin?1:0)});
  return appbar('Conversations','Stored on-device',
   {right:'<button class="iconbtn" data-act="newChat" aria-label="New conversation">'+ic('plus')+'</button>'})+
  '<div class="search">'+ic('search')+'<input placeholder="Search conversations" value="'+esc(histQ)+'" data-search="hist"></div>'+
  (list.length?'<div class="sec">'+list.length+' conversations</div><div class="list">'+list.map(function(c){
    return '<div class="li"><button class="grow" style="text-align:left;padding:0;min-height:36px" data-act="openConv" data-arg="'+esc(c.id)+'"><b>'+
     esc(convTitle(c))+(c.id===activeConv?' · current':'')+'</b><span class="sub">'+esc(c.when)+' · '+c.n+' messages</span></button>'+
    '<button class="iconbtn" style="width:36px;height:36px" data-act="convMenu" data-arg="'+esc(c.id)+'" aria-label="Conversation options">'+ic('menu')+'</button></div>'}).join('')+'</div>'
   :'<div class="empty">'+ic('search')+'<b>No conversations yet</b><p>Your real chats will appear here.</p></div>');};
 window.newChat=function(){bridge('newConversation');go('chat');toast('New conversation started')};
 window.openConv=function(id){bridge('openConversation',String(id));go('chat')};
 window.convMenu=function(id){var c=convsReal.filter(function(x){return x.id===id})[0];if(!c)return;
  openSheet('<div class="grab"></div><h3>'+esc(convTitle(c))+'</h3><p class="sub">'+esc(c.when)+' · '+c.n+' messages</p><div class="list">'+
  '<button class="li" data-act="openConv" data-arg="'+esc(id)+'"><span class="grow"><b>Open</b></span></button>'+
  '<button class="li" data-act="togglePin" data-arg="'+esc(id)+'"><span class="grow"><b>'+((convMeta[id]||{}).pin?'Unpin':'Pin to top')+'</b></span></button>'+
  '<button class="li" data-act="renameHist" data-arg="'+esc(id)+'"><span class="grow"><b>Rename</b></span></button>'+
  '<button class="li" data-act="delHist" data-arg="'+esc(id)+'"><span class="grow"><b>Delete</b><span class="sub">Removes the stored thread from this device</span></span></button></div>')};
 window.togglePin=function(id){convMeta[id]=convMeta[id]||{};convMeta[id].pin=!convMeta[id].pin;
   persistMeta();closeSheet();render();toast(convMeta[id].pin?'Pinned':'Unpinned')};
 window.renameHist=function(id){var c=convsReal.filter(function(x){return x.id===id})[0];
  openSheet('<div class="grab"></div><h3>Rename</h3><div class="field"><label>Title</label><input id="rh" value="'+esc(c?convTitle(c):'')+'"></div>'+
  '<div class="row"><button class="btn ghost grow" data-act="closeSheet">Cancel</button><button class="btn primary grow" data-act="saveHist" data-arg="'+esc(id)+'">Save</button></div>')};
 window.saveHist=function(id){convMeta[id]=convMeta[id]||{};
   convMeta[id].title=document.getElementById('rh').value.trim()||convMeta[id].title;
   persistMeta();closeSheet();render();toast('Renamed')};
 window.delHist=function(id){bridge('deleteConversation',String(id));
   delete convMeta[id];persistMeta();closeSheet();render();toast('Conversation deleted')};

 /* ---- feed actions stay honest ---- */
 window.refreshFeed=function(){toast('No feed source connected yet')};
 window.toggleInterest=function(){toast('Feed is planned — no source connected')};

 /* ACTIONS captured original mock functions; point them at real ones,
    including real.js overrides that were previously unreachable. */
 ['togglePlugin','toggleSkill','togglePolicy','toggleA11y','toggleA11yField',
  'openTask','togglePlay','cancelTask','retryTask','toggleMem','toggleMemItem',
  'delMem','saveMem','eraseMemories','setVal','setTgl','acctTgl','editProfile',
  'saveProfile','exportData','confirmErase','eraseAll','newChat','openConv',
  'convMenu','togglePin','renameHist','saveHist','delHist','refreshFeed',
  'toggleInterest','saveGoal','toggleMilestone','saveCheckIn','deleteGoal',
  'signIn','signOut'].forEach(function(k){if(window[k])ACTIONS[k]=window[k]});

 /* ---- state sync ---- */
 var origEvent=window.__osmoEvent;
 window.__osmoEvent=function(json){
   try{
     var ev=typeof json==='string'?JSON.parse(json):json;
     if(ev&&ev.type==='state'){
       if(ev.permissions){perms=ev.permissions;
         S.a11y={service:!!perms.accessibilityEnabled,connected:!!perms.accessibilityConnected,
           overlay:!!perms.overlay,notifAccess:!!perms.notifAccess,mic:!!perms.mic,
           camera:!!perms.camera,location:!!perms.location};
         S.plugins[0].state=perms.accessibilityConnected?'connected':'available';
         S.plugins[0].status=perms.accessibilityConnected?'impl':'part';}
       if(ev.apps)appsReal=ev.apps;
       if(ev.tasks)tasksReal=ev.tasks;
       if(ev.conversations){convsReal=ev.conversations;activeConv=ev.activeConversation||'main';
         S.convs=convsReal.map(function(c){return{id:c.id,t:convTitle(c),when:c.when,n:c.n}})}
       if(ev.convMeta)convMeta=ev.convMeta;
       var sh=JSON.stringify(ev.settings||null);
       if(ev.settings&&sh!==lastSetHash){lastSetHash=sh;
         Object.keys(ev.settings).forEach(function(k){S.settings[k]=ev.settings[k]});
         S.memToggles={use:S.settings.mem_use!==false,learn:!!S.settings.mem_learn,
           task:S.settings.mem_task!==false};
         applyTheme();}
       var mh=JSON.stringify(ev.memories||null);
       if(ev.memories&&mh!==lastMemHash){lastMemHash=mh;S.memories=ev.memories}
     }
   }catch(e){}
   if(origEvent)origEvent(json);
 };
 try{var st=JSON.parse(OsmoBridge.getState());window.__osmoEvent(st)}catch(e){}
 render();
})();

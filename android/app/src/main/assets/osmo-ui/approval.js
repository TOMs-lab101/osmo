/* Real approval integration: injected by WebOsmoActivity after load.
   No mock cards: S.approvals cleared, card only from Kotlin state. */
(function(){
 if(!window.OsmoBridge||window.__osmoApprovalInit)return; window.__osmoApprovalInit=true;
 S.approvals=[];S.approvalLog=[];
 var apCard=null,apDecisionBase=-1;
 function cardHTML(){
   if(!apCard)return '';
   var c=apCard,expired=c.status==='pending'&&c.expiresInMs<=0;
   var body=c.status==='pending'
     ? '<p class="small mut" style="line-height:1.6;margin:12px 0">Consequential action — OSMO stopped before running it.'+(c.remaining?' '+c.remaining+' more step(s) queued after it.':'')+(expired?' This approval has expired; approving will be refused and nothing will run.':' Expires in '+Math.ceil(c.expiresInMs/1000)+'s if undecided.')+'</p>'+
       '<div class="row"><button class="btn grow" data-act="decideApproval" data-arg="'+c.id+'" data-arg2="false">Deny</button>'+
       '<button class="btn primary grow" data-act="decideApproval" data-arg="'+c.id+'" data-arg2="true">Approve</button></div>'
     : c.status==='running'
     ? '<p class="small mut" style="margin:12px 0">'+(c.ok?'Approved — running now. Result will appear here when execution actually finishes.':'Denied — cancelling…')+'</p>'
     : '<p class="small mut" style="line-height:1.6;margin:12px 0">'+esc(c.result||'')+'</p>';
   return '<div class="card" style="margin:8px 0;border-color:rgba(var(--fg),.45)"><div class="row"><span class="ic a" style="width:40px;height:40px;border-radius:13px;display:grid;place-items:center;background:rgba(var(--fg),.12);color:var(--grey-lt)">'+ic('shield')+'</span>'+
    '<div class="grow"><b>'+esc(c.title)+'</b><div class="small mut">'+(c.status==='pending'?(expired?'Expired':'Waiting for your approval'):c.status==='running'?(c.ok?'Approved':'Denied'):(c.ok?'Result':'Cancelled'))+'</div></div></div>'+body+'</div>';
 }
 var origChat=window.vChat;
 if(origChat)window.vChat=function(){var h=origChat();var card=cardHTML();
   if(!card||h.indexOf('class="msgs"')<0)return h;
   var i=h.lastIndexOf('</div>');return h.slice(0,i)+card+h.slice(i)};
 window.decideApproval=function(id,ok){
   if(!apCard||String(apCard.id)!==String(id)||apCard.status!=='pending'){toast('That approval is no longer pending. Nothing was run.');return}
   apCard.status='running';apCard.ok=!!ok;
   apDecisionBase=S.msgs.filter(function(m){return m.role==='ai'}).length;
   S.approvals=[];window.__osmoRender?__osmoRender():render();
   try{ if(ok)OsmoBridge.approve(apCard.id); else OsmoBridge.deny(apCard.id); }
   catch(e){apCard.status='result';apCard.result='Bridge error: '+e+' — nothing was confirmed run.';render()}
 };
 function syncApproval(ev){
   var a=ev.approval,before=apCard?apCard.id+'/'+apCard.status+'/'+apCard.expiresInMs:'';
   if(a&&a.id!=null){
     if(!apCard||String(apCard.id)!==String(a.id)||apCard.status!=='pending'){
       apCard={id:a.id,title:a.title||'Approval needed',remaining:a.remaining||0,expiresInMs:a.expiresInMs||0,status:'pending'};
     }else{apCard.expiresInMs=a.expiresInMs||0;apCard.remaining=a.remaining||0}
     S.approvals=[{id:a.id,title:a.title,detail:'Phone action',reason:'Consequential action — stopped before running.'+(a.expiresInMs<=0?' Expired.':' Expires in '+Math.ceil(a.expiresInMs/1000)+'s.'),when:'Now'}];
   }else{
     S.approvals=[];
     if(apCard&&apCard.status==='running'){
       var ai=S.msgs.filter(function(m){return m.role==='ai'});
       if(ai.length>apDecisionBase){
         apCard.status='result';apCard.result=ai[ai.length-1].text;
         S.approvalLog.unshift({t:apCard.title,d:(apCard.ok?'Approved':'Denied')+' · just now',ok:apCard.ok});
       }
     }else if(apCard&&apCard.status==='pending'){
       apCard.status='result';apCard.ok=false;
       apCard.result='Approval ended without a decision (expired, replaced, or interrupted). Nothing was run.';
       S.approvalLog.unshift({t:apCard.title,d:'Expired/interrupted · just now',ok:false});
     }
   }
   var after=apCard?apCard.id+'/'+apCard.status+'/'+apCard.expiresInMs:'';
   if(after!==before)(window.__osmoRender?__osmoRender():render());
 }
 var origEvent=window.__osmoEvent;
 window.__osmoEvent=function(json){
   if(origEvent)origEvent(json);
   try{var ev=typeof json==='string'?JSON.parse(json):json;
     if(ev&&ev.type==='state')syncApproval(ev);}catch(e){}
 };
 try{var st=JSON.parse(OsmoBridge.getState());window.__osmoEvent(st)}catch(e){}
 render();
})();

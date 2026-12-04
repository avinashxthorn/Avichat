'use strict';
(() => {
const $=(s,c=document)=>c.querySelector(s), app=$('#app'), nav=$('#nav');
const icons={home:'<path d="m3 10 9-7 9 7v10H3V10Z"/><path d="M9 20v-6h6v6"/>',mock:'<rect x="5" y="3" width="14" height="18" rx="2"/><path d="M9 8h6m-6 4h6m-6 4h4"/>',spot:'<path d="M10 2h4M12 2v4m-5 1 4 4m-4-4a2 2 0 1 0-3 3l4 4m3-3h3a4 4 0 1 1-4 4m-5 6h14"/>',review:'<path d="M7 4h10v17l-5-4-5 4V4Z"/>',book:'<path d="M12 6v14m0-14c-3-2-6-2-10-1v14c4-1 7-1 10 1 3-2 6-2 10-1V5c-4-1-7-1-10 1Z"/>'};
const I=n=>'<svg class="ico" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.55" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">'+icons[n]+'</svg>';
const esc=x=>String(x??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const persist=(key,value)=>{try{localStorage.setItem('fieldbook.v1.'+key,JSON.stringify(value))}catch(_){}};
const restore=(key,fallback)=>{try{let v=localStorage.getItem('fieldbook.v1.'+key);return v?JSON.parse(v):fallback}catch(_){return fallback}};
const bank=(Array.isArray(globalThis.STUDY_BANK)?globalThis.STUDY_BANK:[]).filter(q=>q.id&&q.prompt&&q.answer&&['Anatomy','Physiology','Livestock Production Management','LPM','Veterinary Anatomy','Veterinary Physiology'].includes(q.subject));
const spots=(Array.isArray(globalThis.SPOT_BANK)?globalThis.SPOT_BANK:[]).filter(s=>s.id&&s.prompt&&s.answer);
const qById=new Map(bank.map(q=>[String(q.id),q]));
const order=['Anatomy','Veterinary Anatomy','Physiology','Veterinary Physiology','Livestock Production Management','LPM'];
const subjects=[...new Set(bank.map(q=>q.subject))].sort((a,b)=>order.indexOf(a)-order.indexOf(b));
const types={all:'Mixed formats',mcq:'Multiple choice',fill:'Fill in the blank',short:'Short answer',long:'Long answer'};
let saved=restore('saved',{}), missed=restore('missed',{}), stats=restore('stats',{}), session=restore('session',null), route='home', dispose, mode='saved';
const type=q=>types[q.type]||q.type;
const link=(r,label,cls='btn neutral')=>'<a class="'+cls+'" href="#'+r+'">'+label+'</a>';
const act=(command,label,cls='btn neutral',extra='')=>'<button type="button" class="'+cls+'" data-cmd="'+command+'" '+extra+'>'+label+'</button>';
const desc=(heading,sub)=>'<div class="summary-title narrow"><h1 class="page-title">'+heading+'</h1><p class="description">'+sub+'</p></div>';
const empty=t=>'<div class="panel empty">'+t+'</div>';
function header(){
 const labels={home:'Study dashboard',mock:'Mock tests',spot:'Practical lab',review:'Review notebook',library:'Subject library',credits:'Sources & credits'};
 return '<div class="header"><a class="mobile-brand" href="#home"><span class="brand-mark">'+I('book')+'</span><span>Fieldbook<small>Veterinary studies</small></span></a><span class="crumb">'+labels[route]+'</span><span class="chip"><span class="live"></span> Offline study</span></div>'
}
function navRender(){nav.innerHTML=[['home','Study'],['mock','Mock tests'],['spot','Practical lab'],['review','Review']].map(([r,label])=>'<a href="#'+r+'" '+((route===r||(r==='home'&&route==='library'))?'aria-current="page"':'')+'>'+I(r)+esc(label)+'</a>').join('')}
function atlasCard(group,title,meta,pic,label){
 const image=safeAsset(pic);
 return '<a class="atlas-card" href="#spot/'+group+'"><span class="atlas-media '+group+'"><span class="photo-tag">'+label+'</span>'+(image?'<img src="'+esc(image)+'" alt="" decoding="async">':'')+'</span><span class="atlas-caption"><span><strong>'+title+'</strong><small>'+meta+'</small></span><span class="arrow" aria-hidden="true"><svg viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M4 12 12 4m-5 0h5v5"/></svg></span></span></a>'
}
function home(){
 const done=Object.keys(stats).length, bones=Lab.bones, slides=Lab.slides;
 const bone=bones.find(s=>s.id==='skull')??bones[0], slide=slides.find(s=>s.id==='histology-dog-jejunum')??slides[0];
 const n=new Intl.NumberFormat('en-IN').format(bank.length);
 return '<section class="page-top"><div><p class="kicker">B.V.Sc. &amp; A.H. · First Professional</p><h1>Study dashboard</h1><p class="description">Practice for the written exam or identify specimens in the practical lab.</p></div></section><div class="deck-tray">'+atlasCard('bones','Bone atlas',bones.length+' specimens · rotatable 3D',bone?.image,'Anatomy / Osteology')+atlasCard('slides','Histology slides',slides.length+' slides · pan and zoom',slide?.image,'Anatomy / Microscopy')+'</div><section class="study-card"><span class="ico-wrap">'+I('mock')+'</span><span><strong>Mock exams</strong><small>'+n+' prompts · four question formats</small></span>'+link('mock',session&&!session.finished?'Resume mock':'Build mock','btn')+'</section><section class="section"><div class="section-head"><h2>Study by subject</h2><span>'+done+' attempted</span></div><div class="stack">'+(subjects.length?subjects.map(x=>'<a class="row" href="#library/'+encodeURIComponent(x)+'"><span class="subject-main"><span class="subject-icon">'+I('book')+'</span><span><strong>'+esc(x)+'</strong><small>'+bank.filter(y=>y.subject===x).length+' practice prompts</small></span></span><span aria-hidden="true">›</span></a>').join(''):empty('No question bank is bundled.'))+'</div></section><div class="footnotes">'+link('credits','Sources & credits','source-link')+'</div>'
}
function groupOptions(items, all){return '<option value="all">'+esc(all)+'</option>'+items.map(x=>'<option value="'+esc(x)+'">'+esc(x)+'</option>').join('')}
function mock(){if(session&&session.finished)return result();if(session)return play();return desc('Build your mock','Set a subject, format, and time limit. Written answers include model answers and self-check marking points.')+(bank.length?'<section class="panel narrow"><h2>Exam settings</h2><form id="mock-form"><div class="forms"><label>Subject<select class="field" id="subject">'+groupOptions(subjects,'All subjects')+'</select></label><label>Question format<select class="field" id="format">'+Object.entries(types).map(([k,v])=>'<option value="'+k+'">'+v+'</option>').join('')+'</select></label><label>Questions<select class="field" id="count"><option>10</option><option>20</option><option>30</option><option>50</option></select></label><label>Time limit<select class="field" id="minutes"><option value="0">Untimed</option><option value="10">10 minutes</option><option value="20" selected>20 minutes</option><option value="45">45 minutes</option><option value="60">60 minutes</option></select></label></div><button type="submit" class="btn">Start mock →</button></form></section>':empty('No questions are available in this build.'))}
function clip(s){return String(s??'').normalize('NFKC').toLowerCase().trim().replace(/[‐‑–—−]/g,'-').replace(/[^\p{L}\p{N}+%.]+/gu,' ').trim().replace(/[.]+$/,'')}
function score(q,a){if(a?.graded!==undefined)return a.graded;if(!a||!String(a.value??'').trim())return null;if(q.type==='mcq')return clip(a.value)===clip(q.answer);if(q.type==='fill')return [q.answer,...(Array.isArray(q.aliases)?q.aliases:[])].some(v=>clip(v)===clip(a.value));return null}
function rubrics(q){return Array.isArray(q.rubric)?q.rubric.filter(Boolean):[]}
function showModelAnswer(q,a){const good=score(q,a), written=q.type!=='mcq'&&q.type!=='fill';let extra='';if(written&&rubrics(q).length)extra='<p><strong>Marking points</strong></p>'+rubrics(q).map((x,i)=>'<label class="rubric-check"><input type="checkbox" data-rubric="'+i+'" '+((a.points||[]).includes(i)?'checked':'')+'><span>'+esc(x)+'</span></label>').join('');if(written)extra+='<div class="actions">'+act('grade-good','Mark correct','btn soft')+act('grade-miss','Needs review')+'</div>';return '<div class="feedback '+(good===false?'bad':'')+'"><strong>'+((good===true?'Correct':good===false?'Needs review':written?'Model answer':'Answer'))+'</strong><p>'+esc(q.answer)+'</p>'+(q.explanation&&q.explanation!==q.answer?'<p>'+esc(q.explanation)+'</p>':'')+cite(q)+extra+'</div>'}
function remaining(){if(!session?.deadline)return 0;return Math.max(0,Math.ceil((session.deadline-Date.now())/1000))}
function clock(){const t=remaining();return Math.floor(t/60)+':'+String(t%60).padStart(2,'0')}
function play(){const q=qById.get(session.ids[session.at]);if(!q){session=null;persist('session',null);return mock()}let a=session.answers[q.id]||{};const reveal=!!a.reveal, qCount=session.ids.length, at=session.at;
const choices=q.type==='mcq'?'<div class="choices" role="group" aria-label="Answer choices">'+(q.choices||[]).map((x,i)=>act('choice','<span>'+String.fromCharCode(65+i)+'</span>'+esc(x),'choice'+(clip(a.value)===clip(x)?' selected':'')+(reveal&&clip(x)===clip(q.answer)?' correct':reveal&&clip(a.value)===clip(x)?' incorrect':''),'data-idx="'+i+'" aria-pressed="'+(clip(a.value)===clip(x))+'"'+(reveal?' disabled':''))).join('')+'</div>':q.type==='fill'?'<label class="sr" for="answer-field">Your answer</label><input class="field" id="answer-field" autocomplete="off" placeholder="Type your answer" value="'+esc(a.value)+'" '+(reveal?'readonly':'')+'>':'<label class="sr" for="answer-field">Your written answer</label><textarea class="field" id="answer-field" placeholder="Outline your answer before checking the model response." '+(reveal?'readonly':'')+'>'+esc(a.value)+'</textarea>';
return '<section class="panel narrow"><div class="session-top"><span class="chip">Question '+(at+1)+' of '+qCount+'</span><span class="timer" id="timer">'+(session.deadline?clock():'Untimed')+'</span>'+act('bookmark',saved[q.id]?'Saved ✓':'Save','btn neutral','aria-pressed="'+!!saved[q.id]+'"')+'</div><div class="bar" aria-hidden="true"><span style="width:'+((at+1)/qCount*100)+'%"></span></div><span class="kicker">'+esc(q.subject)+' · '+esc(q.topic)+' · '+esc(type(q))+'</span><p class="question">'+esc(q.prompt)+'</p>'+choices+(reveal?showModelAnswer(q,a):'<div class="actions">'+act('reveal','Check answer','btn')+'</div>')+'<div class="button-row">'+act('prev','← Previous','btn neutral',at===0?'disabled':'')+(at===qCount-1?act('finish','Finish mock','btn'):act('next','Next →','btn'))+'</div><div class="quiz-jump" role="group" aria-label="Jump to question">'+session.ids.map((id,i)=>act('jump',i+1,'btn neutral '+(i===at?'current ':'')+(session.answers[id]?.value?'answered':''),'data-idx="'+i+'" aria-label="Question '+(i+1)+'"'+(i===at?' aria-current="step"':''))).join('')+'</div>'+(at!==qCount-1?'<div class="actions">'+act('finish','Finish early','btn neutral')+'</div>':'')+'</section>'}
function result(){const checks=session.ids.map(id=>{const q=qById.get(id);return {q,a:session.answers[id]||{},result:q?score(q,session.answers[id]):null}}).filter(x=>x.q);const correct=checks.filter(x=>x.result===true).length, incorrect=checks.filter(x=>x.result===false).length, ungraded=checks.length-correct-incorrect;return desc(session.expired?'Time is up':'Mock complete','This score includes automatically checked questions and any written answers you marked yourself.')+'<section class="panel narrow"><h2>Your result</h2><div class="stat-grid"><div class="stat"><strong>'+correct+'</strong><small>Correct</small></div><div class="stat"><strong>'+incorrect+'</strong><small>Needs review</small></div><div class="stat"><strong>'+ungraded+'</strong><small>Skipped or ungraded</small></div></div><div class="actions">'+act('new','Build another mock','btn')+link('review','Open review')+'</div></section><section class="section narrow"><div class="section-head"><h2>Answer key</h2><span>'+checks.length+' questions</span></div><div class="stack">'+checks.map(({q,a,result})=>'<details class="panel"><summary>'+esc(q.prompt)+' <small class="muted"> · '+(result===true?'Correct':result===false?'Needs review':a.value?'Ungraded':'Skipped')+'</small></summary>'+(a.value?'<p><strong>Your response:</strong> '+esc(a.value)+'</p>':'')+'<p><strong>Model answer:</strong> '+esc(q.answer)+'</p>'+(q.explanation&&q.explanation!==q.answer?'<p>'+esc(q.explanation)+'</p>':'')+(rubrics(q).length?'<ul>'+rubrics(q).map(x=>'<li>'+esc(x)+'</li>').join('')+'</ul>':'')+cite(q)+'</details>').join('')+'</div></section>'}
function library(){const subject=decodeSafe(location.hash.split('/')[1]||'');const group=bank.filter(q=>!subject||q.subject===subject), topics=[...new Set(group.map(q=>q.topic))];return desc(esc(subject||'Subject library'),'Browse by subject and topic, then start a focused practice set.')+'<section class="panel narrow"><div class="actions" style="margin:0">'+subjects.map(x=>link('library/'+encodeURIComponent(x),esc(x),x===subject?'btn soft':'btn neutral')).join('')+'</div>'+(topics.length?'<div class="stack section">'+topics.map(x=>'<div class="row"><span><strong>'+esc(x)+'</strong><small>'+group.filter(y=>y.topic===x).length+' prompts</small></span>'+act('topic','Practice','btn neutral','data-topic="'+esc(x)+'" data-subject="'+esc(subject)+'"')+'</div>').join('')+'</div>':'<p class="empty">No study topics are available.</p>')+'</section>'}
function review(){const items=Object.keys(mode==='saved'?saved:missed).map(id=>qById.get(id)).filter(Boolean);return desc('Your review','Return to bookmarked prompts or practice questions you previously missed.')+'<div class="review-menu">'+act('show-saved','Bookmarks · '+Object.keys(saved).length,mode==='saved'?'btn soft':'btn neutral')+act('show-missed','Needs review · '+Object.keys(missed).length,mode==='missed'?'btn soft':'btn neutral')+'</div>'+(items.length?'<section class="narrow"><div class="actions">'+act('review-set','Practice these','btn')+'</div><div class="stack section">'+items.map(q=>'<details class="panel"><summary>'+esc(q.prompt)+'</summary><p><strong>'+esc(q.answer)+'</strong></p><p>'+esc(q.explanation||'')+'</p>'+(saved[q.id]?act('unsave','Remove bookmark','btn neutral','data-id="'+esc(q.id)+'"'):'')+'</details>').join('')+'</div></section>':empty(mode==='saved'?'Save a question during a mock to find it here.':'Questions you get wrong appear here for another try.'))}
function safeAsset(v){return typeof v==='string'&&/^[a-zA-Z0-9][a-zA-Z0-9_. /-]*$/.test(v)&&!v.includes('..')?v:''}
const httpsLink=(u,label)=>typeof u==='string'&&/^https:\/\//i.test(u)?'<a class="source-link" href="'+esc(u)+'" target="_blank" rel="noopener noreferrer">'+esc(label||'Source')+'</a>':'';
function cite(q){if(!q?.source)return '';const ref=typeof q.source==='object'?q.source:null,u=ref?.url??q.source,t=ref?.title??q.sourceTitle;return '<p class="credit-line">Study source: '+(httpsLink(u,t||'Open reference')||esc(t||u))+'</p>'}
function creditRows(s){
 const creditSource=typeof s.source==='object'?s.source:null;
 if(creditSource)s={...s,sourceUrl:s.sourceUrl||creditSource.url,sourceTitle:s.sourceTitle||creditSource.title};
 const entries=Array.isArray(s.credits)?s.credits:(s.creator||s.license||s.sourceUrl||s.source)?[s]:[];
 return entries.map(c=>{const title=c.sourceTitle||c.title||s.title;return '<div class="asset-credit"><strong>'+esc(title||'Specimen asset')+'</strong>'+(c.creator?'<span>Creator: '+esc(c.creator)+'</span>':'')+(c.license?'<span>License: '+(httpsLink(c.licenseUrl,c.license)||esc(c.license))+'</span>':'')+(c.changes?'<span>Adaptation: '+esc(c.changes)+'</span>':'')+((c.sourceUrl||c.source)?'<span>Original: '+(httpsLink(c.sourceUrl||c.source,title||'Open original')||esc(c.sourceUrl||c.source))+'</span>':'')+'</div>'}).join('')
}
function credits(){const c=Array.isArray(globalThis.SPOT_CREDITS)?creditRows({credits:globalThis.SPOT_CREDITS}):spots.map(s=>creditRows(s)).filter(Boolean).join('');return desc('Sources & credits','The study questions are original practice, not official RAJUVAS exam questions. Specimen credits are readable offline.')+'<div class="stack narrow"><section class="panel"><h2>Study material</h2><p class="muted">Model answers and marking points are for revision. References are linked with individual questions where available. This app is not affiliated with RAJUVAS.</p></section><section class="panel"><h2>Practical assets</h2>'+(c||'<p class="muted">No third-party specimen credits are bundled in this build.</p>')+'</section><section class="panel"><h2>Histology slides</h2>'+((Array.isArray(globalThis.HISTOLOGY_BANK)?globalThis.HISTOLOGY_BANK.map(s=>creditRows(s)).join(''):'')||'<p class="muted">No slide credits bundled.</p>')+'</section><div class="actions">'+link('spot','Back to spotter')+'</div></div>'}
const Lab={
 bones:spots.filter(s=>!!s.model),
 slides:(Array.isArray(globalThis.HISTOLOGY_BANK)?globalThis.HISTOLOGY_BANK:[]).filter(s=>s.id&&s.prompt&&s.answer&&s.image),
 other:spots.filter(s=>!s.model)
};
const labLabels={bones:'Bone atlas',slides:'Histology slides',other:'Other practicals'};
let labGroup='bones', labIndex={bones:0,slides:0,other:0}, labRevealed=false, labView='model', expanded=false, enlarg={scale:1,x:0,y:0}, listOpen=false;
function labPickItems(query=''){const group=Lab[labGroup];return group.map((s,i)=>({s,i})).filter(({s})=>!query||clip([s.title,s.subject,s.stain].join(' ')).includes(clip(query))).map(({s,i})=>act('lab-pick',esc(s.title||('Station '+(i+1))),'btn '+(labIndex[labGroup]===i?'soft':'neutral'),'data-idx="'+i+'"')).join('')||'<p class="muted">No matching specimens.</p>'}
function markerMarkup(s){return labRevealed&&Array.isArray(s.markers)?s.markers.filter(m=>m&&Number.isFinite(Number(m.x))&&Number.isFinite(Number(m.y))).map((m,i)=>'<span class="marker" style="left:'+Math.min(100,Math.max(0,Number(m.x)))+'%;top:'+Math.min(100,Math.max(0,Number(m.y)))+'%" title="'+esc(m.label)+'">'+(i+1)+'</span>').join(''):''}
function specimenCredits(s){const credit=creditRows(s);return credit?'<details class="asset-details"><summary>Specimen source</summary>'+credit+'</details>':''}
function labTools(s,model){
 if(model)return '<div class="viewer-tools"><div class="zoom-controls"><span class="sr">Camera:</span><button type="button" class="btn neutral" data-spot-preset="default">Front</button><button type="button" class="btn neutral" data-spot-preset="opposite">Back</button><button type="button" class="btn neutral" data-spot-preset="top">Top</button><button type="button" class="btn neutral" data-spot-zoom="out" aria-label="Zoom out">−</button><button type="button" class="btn neutral" data-spot-zoom="in" aria-label="Zoom in">+</button></div>'+act('lab-expand',expanded?'Close':'Expand','btn neutral')+'</div>';
 return '<div class="viewer-tools"><div class="zoom-controls">'+act('lab-zoom-out','−','btn neutral','aria-label="Zoom out"')+act('lab-zoom-in','+','btn neutral','aria-label="Zoom in"')+act('lab-reset','Reset','btn neutral')+'<small id="zoom-value">100%</small></div>'+act('lab-expand',expanded?'Close':'Expand','btn neutral')+'</div>'
}
function spot(){
 const fromHash=location.hash.split('/')[1];
 if(Lab[fromHash]&&fromHash!==labGroup){labGroup=fromHash;resetLab(true)}
 const group=Lab[labGroup], index=labIndex[labGroup], s=group[index];
 const head='<div class="lab-titles"><div><p class="kicker">Practical identification</p><h1 class="page-title">Practical lab</h1></div><div class="segment" role="group" aria-label="Practical collections">'+Object.entries({bones:'Bones',slides:'Slides',other:'Other'}).map(([k,v])=>act('lab-group',v,'btn','data-group="'+k+'" aria-pressed="'+(labGroup===k)+'"')).join('')+'</div></div>';
 if(!s)return head+empty('No '+labLabels[labGroup].toLowerCase()+' are bundled.');
 const image=safeAsset(s.image), modelAvailable=!!s.model&&typeof globalThis.mountSpotModel==='function', model=labView==='model'&&modelAvailable, showMarkers=markerMarkup(s);
 const note=Array.isArray(s.notes)?'<ul>'+s.notes.map(n=>'<li>'+esc(n)+'</li>').join('')+'</ul>':'<p>'+esc(s.notes||'')+'</p>';
 const markerList=showMarkers?'<ol class="marker-list">'+s.markers.map(m=>'<li>'+esc(m.label)+'</li>').join('')+'</ol>':'';
 const confirmed=[s.species,s.stain,s.magnification].filter(x=>x&&!/not specified/i.test(x));
 const slideMeta=labGroup==='slides'&&confirmed.length?'<p class="slide-meta">'+confirmed.map(esc).join(' <span aria-hidden="true">·</span> ')+'</p>':'';
 const viewport=model?'<canvas id="spot-model" aria-label="Interactive bone scan"></canvas>':image?'<div class="viewport" id="slide-viewport" tabindex="0" aria-label="Zoomable specimen image"><div class="zoom-content" id="zoom-content"><div class="image-plane"><img src="'+esc(image)+'" alt="Unlabelled specimen '+(index+1)+'" draggable="false">'+showMarkers+'</div></div></div>':'<p class="muted">No image available for this station.</p>';
 const toggles=modelAvailable?'<div class="segment" role="group" aria-label="Specimen display">'+act('lab-image','Image','btn','aria-pressed="'+!model+'"')+act('lab-model','3D scan','btn','aria-pressed="'+model+'"')+'</div>':'<span class="view-tag">'+(labGroup==='slides'?'Microscopy':'Station image')+'</span>';
 const viewer='<section class="viewer'+(expanded?' expanded':'')+'" '+(expanded?' role="dialog" aria-modal="true"':'')+' aria-label="Specimen viewer"><div class="viewer-head"><span class="kicker">'+esc(labLabels[labGroup])+' · '+String(index+1).padStart(2,'0')+'</span>'+toggles+'</div><div class="specimen '+(labGroup==='slides'?'slides':'')+(model?' is-model':'')+'">'+viewport+'<span class="specimen-label">'+(model?'Drag to rotate · pinch to zoom':labGroup==='slides'?(esc(s.stain&&!/not specified/i.test(s.stain)?s.stain:'Slide')+' · pinch to zoom'):'Specimen still')+'</span></div>'+labTools(s,model)+'</section>';
 let notes='';
 if(labRevealed)notes='<div class="feedback"><strong>'+esc(s.answer)+'</strong>'+note+markerList+slideMeta+specimenCredits(s)+'</div>';
 return head+'<div class="lab">'+viewer+'<div><section class="panel answer-card"><div class="session-top"><span class="chip">Station '+(index+1)+' of '+group.length+'</span><span class="chip">'+esc(s.subject||'Anatomy')+'</span></div><p class="question">'+esc(s.prompt)+'</p>'+(notes||act('lab-reveal','Reveal answer','btn'))+'<div class="station-nav">'+act('lab-prev','← Previous','btn neutral',index===0?'disabled':'')+act('lab-next','Next →','btn neutral',index>=group.length-1?'disabled':'')+'</div></section><details class="panel station-picker" '+(listOpen?'open':'')+'><summary>Find a specimen</summary><label for="lab-search" class="sr">Search specimen names</label><input type="search" class="field" id="lab-search" placeholder="Search by specimen name"><div id="station-list" class="station-list">'+labPickItems()+'</div></details><div class="footnotes">'+link('credits','Practical credits','source-link')+'</div></div></div>'
}
function resetLab(groupChange=false){labRevealed=false;enlarg={scale:1,x:0,y:0};expanded=false;if(groupChange){labView=labGroup==='bones'?'model':'image';listOpen=false}}
function zoomPaint(){
 const field=$('#zoom-content');if(!field)return;
 field.parentElement.classList.toggle('zoomed',enlarg.scale>1);
 field.style.transform='translate('+enlarg.x+'px,'+enlarg.y+'px) scale('+enlarg.scale+')';
 const mark=$('#zoom-value');if(mark)mark.textContent=Math.round(enlarg.scale*100)+'%';
}
function clampPan(){
 const v=$('#slide-viewport'), rect=v?.querySelector('.image-plane');
 if(!v||!rect)return;
 const w=Math.max(0,(rect.clientWidth*enlarg.scale-v.clientWidth)/2), h=Math.max(0,(rect.clientHeight*enlarg.scale-v.clientHeight)/2);
 enlarg.x=Math.max(-w,Math.min(w,enlarg.x));enlarg.y=Math.max(-h,Math.min(h,enlarg.y));
}
function setZoom(z){enlarg.scale=Math.max(1,Math.min(6,z));clampPan();zoomPaint()}
function wireImage(){
 const v=$('#slide-viewport');if(!v)return;
 const plane=v.querySelector('.image-plane'), photo=plane?.querySelector('img');
 const fit=()=>{if(!photo?.naturalWidth)return;const r=photo.naturalWidth/photo.naturalHeight,w=v.clientWidth,h=v.clientHeight;if(!w||!h)return;plane.style.width=Math.min(w,h*r)+'px';plane.style.height=Math.min(h,w/r)+'px';clampPan();zoomPaint()};
 if(photo){photo.addEventListener('load',fit);fit();const ro=typeof ResizeObserver==='function'?new ResizeObserver(fit):null;ro?.observe(v);dispose=()=>ro?.disconnect()}
 zoomPaint();
 const touches=new Map();let held=false;
 const sep=()=>{if(touches.size!==2)return null;const [a,b]=[...touches.values()];return Math.max(10,Math.hypot(a.x-b.x,a.y-b.y))};
 v.addEventListener('pointerdown',e=>{if(e.pointerType==='mouse'&&e.button!==0)return;touches.set(e.pointerId,{x:e.clientX,y:e.clientY});held=true;v.classList.add('dragging');try{v.setPointerCapture(e.pointerId)}catch(_){}});
 v.addEventListener('pointermove',e=>{const prev=touches.get(e.pointerId);if(!prev||!held)return;const p=sep();touches.set(e.pointerId,{x:e.clientX,y:e.clientY});if(p){setZoom(enlarg.scale*sep()/p)}else if(enlarg.scale>1){enlarg.x+=e.clientX-prev.x;enlarg.y+=e.clientY-prev.y;clampPan();zoomPaint()}});
 const release=e=>{touches.delete(e.pointerId);if(!touches.size){held=false;v.classList.remove('dragging')}};
 for(const name of ['pointerup','pointercancel','lostpointercapture'])v.addEventListener(name,release);
 v.addEventListener('dblclick',()=>setZoom(enlarg.scale>1?1:2));
 v.addEventListener('wheel',e=>{if(!e.ctrlKey&&document.activeElement!==v)return;e.preventDefault();setZoom(enlarg.scale*Math.exp(-e.deltaY*.0014))},{passive:false});
 v.addEventListener('keydown',e=>{if(e.key==='+'||e.key==='=')setZoom(enlarg.scale*1.4);else if(e.key==='-')setZoom(enlarg.scale/1.4);else if(e.key==='Home')setZoom(1);else return;e.preventDefault()});
}
function handleLab(b,c){
 const s=Lab[labGroup][labIndex[labGroup]];
 if(c==='lab-group'){const group=b.dataset.group;if(!Lab[group])return;if(location.hash==='#spot/'+group)return;location.hash='spot/'+group;return}
 if(c==='lab-search')return;
 if(c==='lab-image'||c==='lab-model'){labView=c==='lab-model'?'model':'image';return render()}
 if(c==='lab-reveal'){labRevealed=true;return render()}
 if(c==='lab-next'||c==='lab-prev'||c==='lab-pick'){
   const number=c==='lab-pick'?Number(b.dataset.idx):labIndex[labGroup]+(c==='lab-next'?1:-1);
   if(!Lab[labGroup][number])return;labIndex[labGroup]=number;resetLab();listOpen=false;return render()
 }
 if(c==='lab-expand'){expanded=!expanded;render();$('.viewer [data-cmd="lab-expand"]')?.focus({preventScroll:true});return}
 if(c==='lab-zoom-in'){setZoom(enlarg.scale*1.4);return}
 if(c==='lab-zoom-out'){setZoom(enlarg.scale/1.4);return}
 if(c==='lab-reset'){setZoom(1);return}
}
function decodeSafe(x){try{return decodeURIComponent(x)}catch(_){return ''}}
function render(){
 if(typeof dispose==='function')dispose();dispose=null;
 route=location.hash.replace(/^#/,'').split('/')[0]||'home';if(!['home','mock','library','spot','review','credits'].includes(route))route='home';
 navRender();app.innerHTML=header()+({home,mock,library,spot,review,credits}[route])();
 if(route==='spot'){
   const canvas=$('#spot-model'), s=Lab[labGroup][labIndex[labGroup]];
   const picker=$('.station-picker');if(picker)picker.addEventListener('toggle',()=>{if(picker.isConnected)listOpen=picker.open});
   if(canvas&&s){try{dispose=globalThis.mountSpotModel(canvas,s.model)}catch(_){labView='image';render();report('3D preview unavailable. The specimen image is still available.')}}
   else wireImage()
 }
}
function report(s){$('#announce').textContent=s}
const update=()=>persist('session',session);
function shuffle(a){const x=a.slice();for(let i=x.length-1;i>0;i--){const j=Math.floor(Math.random()*(i+1));[x[i],x[j]]=[x[j],x[i]]}return x}
function choose(pool,count,mixed){
 const seen=new Set(), postponed=[], result=[];
 function add(q){const key=q.conceptId||q.id;if(seen.has(key)){postponed.push(q);return}seen.add(key);result.push(q)}
 const buckets=mixed?Object.keys(types).filter(k=>k!=='all').map(k=>shuffle(pool.filter(q=>q.type===k))):[shuffle(pool)];
 while(result.length<count&&buckets.some(xs=>xs.length)){for(const b of buckets){if(result.length<count&&b.length)add(b.pop())}}
 const final=result.concat(postponed.slice(0,Math.max(0,count-result.length)));return mixed?shuffle(final):final
}
function begin(pool,count=10,minutes=0,mixed=true){if(!pool.length){report('No questions match those filters.');const old=$('.notice',app);if(!old)app.insertAdjacentHTML('beforeend','<p class="notice narrow">No questions match those filters.</p>');return}if(session&&!session.finished&&!window.confirm('Replace your unfinished mock?'))return;session={ids:choose(pool,count,mixed).map(q=>String(q.id)),at:0,answers:{},deadline:minutes?Date.now()+minutes*60000:0,finished:false};update();if(route==='mock')render();else location.hash='mock'}
function mark(q,a){const v=score(q,a);if(a?.value||v!==null){stats[q.id]=true;if(v===true)delete missed[q.id];if(v===false)missed[q.id]=true;persist('stats',stats);persist('missed',missed)}}
function finish(expired){if(!session||session.finished)return;session.finished=true;session.expired=expired;for(const id of session.ids){const q=qById.get(id);if(q)mark(q,session.answers[id])}update();if(route==='mock')render()}
window.addEventListener('hashchange',()=>{render();window.scrollTo(0,0);app.focus({preventScroll:true})});
document.addEventListener('keydown',e=>{
 if(!expanded||route!=='spot')return;
 if(e.key==='Escape'){e.preventDefault();expanded=false;render();$('.viewer [data-cmd="lab-expand"]')?.focus({preventScroll:true});return}
 if(e.key==='Tab'){
   const nodes=Array.from(document.querySelectorAll('.viewer.expanded button:not(:disabled),.viewer.expanded [tabindex="0"]'));
   if(!nodes.length)return;const first=nodes[0],last=nodes[nodes.length-1],active=document.activeElement;
   if((e.shiftKey&&(active===first||!nodes.includes(active)))||(!e.shiftKey&&(active===last||!nodes.includes(active)))){e.preventDefault();(e.shiftKey?last:first).focus()}
 }
});
document.addEventListener('submit',e=>{if(e.target.id==='mock-form'){e.preventDefault();const s=$('#subject').value,f=$('#format').value;begin(bank.filter(q=>(s==='all'||q.subject===s)&&(f==='all'||q.type===f)),Number($('#count').value),Number($('#minutes').value),f==='all')}});
document.addEventListener('input',e=>{if(e.target.id==='lab-search'){const list=$('#station-list');if(list)list.innerHTML=labPickItems(e.target.value);return}if(e.target.id==='answer-field'&&session&&!session.finished){const id=session.ids[session.at];(session.answers[id]??={}).value=e.target.value;update()}});
document.addEventListener('change',e=>{if(e.target.id==='station-jump'){spotIndex=Number(e.target.value);showSpot=false;useModel=false;return render()}if(e.target.matches('[data-rubric]')&&session&&!session.finished){const id=session.ids[session.at], a=session.answers[id]??={}, point=Number(e.target.dataset.rubric);let ps=new Set(a.points||[]);e.target.checked?ps.add(point):ps.delete(point);a.points=[...ps];update()}});
document.addEventListener('click',e=>{const b=e.target.closest('[data-cmd]');if(!b||b.disabled)return;const c=b.dataset.cmd;
if(c.startsWith('lab-'))return handleLab(b,c);
if(c==='show-saved'||c==='show-missed'){mode=c==='show-saved'?'saved':'missed';return render()}
if(c==='unsave'){delete saved[b.dataset.id];persist('saved',saved);return render()}
if(c==='review-set')return begin(Object.keys(mode==='saved'?saved:missed).map(id=>qById.get(id)).filter(Boolean),25);
if(c==='topic')return begin(bank.filter(q=>q.topic===b.dataset.topic&&(!b.dataset.subject||q.subject===b.dataset.subject)),15);
if(c==='new'){session=null;update();return render()}
if(!session||session.finished)return;
const q=qById.get(session.ids[session.at]);if(!q)return;const a=session.answers[q.id]??={};
switch(c){
case 'bookmark':saved[q.id]?delete saved[q.id]:saved[q.id]=true;persist('saved',saved);break;
case 'prev':session.at--;break;
case 'next':session.at++;break;
case 'jump':session.at=Number(b.dataset.idx);break;
case 'choice':if(!a.reveal)a.value=q.choices[Number(b.dataset.idx)];break;
case 'reveal':a.reveal=true;mark(q,a);break;
case 'grade-good':case 'grade-miss':a.graded=c==='grade-good';mark(q,a);break;
case 'finish':if(session.ids.some(id=>!session.answers[id]?.value)&&!window.confirm('Finish with unanswered questions?'))return;finish(false);return;
default:return}
update();render()
});
setInterval(()=>{if(session&&!session.finished&&session.deadline){const el=$('#timer');if(el)el.textContent=clock();if(remaining()<=0)finish(true)}},1000);
render();
})();

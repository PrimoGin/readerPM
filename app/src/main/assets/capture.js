// readerPM: tìm link video trong trang, chuyển từ bản iPhone (readerPM-iOS Sources/Browser/CaptureScript.swift, 26/12/2026).
// Chèn vào mọi khung trước khi trang chạy; báo về qua __rpm.found(link, kiểu, trang) và __rpm.foundText(danh sách, trang).
// Phụ đề của trang (30/12/2026): __rpm.sub(link, chữ, tên, tiếng, trang); ảnh xem trước của thanh tua: __rpm.nosub(link).
// Nhận ra danh sách HLS theo nội dung (#EXTM3U), theo kiểu file (mpegurl, dash), thẻ video, blob:, Worker, PerformanceObserver.
(function(){
if(window.__rpmC||!window.__rpm||!window.__rpm.found)return;window.__rpmC=1;
var seen={},EXT=/\.(m3u8|mpd|mp4|m4v|webm|mov|mkv)(?:[?#]|$)/i,CT=/mpegurl|dash\+xml|^video\/(?!mp2t|iso\.segment)/i;
function send(u,how,type,text){try{u=new URL(u,location.href).href;}catch(e){return;}
 var h=text?3:/mpegurl/i.test(type||'')?2:1;if(!/^https?:/.test(u)||seen[u]>=h)return;seen[u]=h;
 try{__rpm.found(u,type||'',location.href);}catch(e){}}
// danh sách HLS nhận ra theo nội dung: địa chỉ không đuôi .m3u8, kiểu file ghi sai, hoặc chỉ nằm trong bộ nhớ trang (blob:)
var M3=/^\s*#EXTM3U/;
// luồng phụ đề ghi trong danh sách HLS: #EXT-X-MEDIA:TYPE=SUBTITLES
function inlist(u,text){if(text&&/TYPE=SUBTITLES/.test(text))text.split('\n').forEach(function(l){if(!/^#EXT-X-MEDIA:.*TYPE=SUBTITLES/.test(l))return;
 function at(k){var m=l.match(new RegExp('[:,]'+k+'="([^"]*)"'));return m?m[1]:'';}var s=at('URI');if(s)try{sub(new URL(s,u).href,'',at('NAME'),at('LANGUAGE'));}catch(e){}});}
function list(u,text){if(/^https?:/.test(u))inlist(u,text);if(/^https?:/.test(u))send(u,'list','application/vnd.apple.mpegurl',text&&text.length<4e6?text:'');
 else if(text&&text.length<4e6&&!seen[text.length+text.slice(-200)]){seen[text.length+text.slice(-200)]=1;
  try{__rpm.foundText(text,location.href);}catch(e){}}}
var mk=URL.createObjectURL;URL.createObjectURL=function(b){var r=mk.apply(this,arguments);
 try{if(b instanceof Blob&&b.size<4e6)b.slice(0,64).text().then(function(t){if(M3.test(t))b.text().then(function(x){list(r,x);});});}catch(e){}return r;};
// phụ đề: file .vtt/.srt/.ass trang tự tải, thẻ <track>, hoặc nhận ra theo nội dung
var SX=/\.(vtt|srt|ass|ssa)(?:[?#]|$)/i,SB=/^\uFEFF?\s*(?:WEBVTT|\[Script Info\]|\d+\s*\r?\n\d\d?:\d\d:\d\d[,.]\d{3}\s*-->)/,subs={};
function sub(u,text,name,lang){try{u=u?new URL(u,location.href).href:'';}catch(e){return;}if(!/^https?:/.test(u))u='';if(!u&&!text||text&&text.length>4e6)return;
 if(text&&/#xywh=/.test(text)){if(u&&subs[u]!==9){subs[u]=9;try{__rpm.nosub(u);}catch(e){}}return;}
 var k=u||text.length+text.slice(-200),h=(text?2:0)+(name||lang?1:0);if(k in subs&&(subs[k]|h)===subs[k])return;subs[k]=(subs[k]||0)|h;
 try{__rpm.sub(u,text||'',name||'',lang||'',location.href);}catch(e){}}
function look(u,how){if(typeof u!=='string')return;if(EXT.test(u))send(u,how);else if(SX.test(u))sub(u);}
function tracks(v){[].forEach.call(v.querySelectorAll('track'),function(t){var s=t.src;if(!s||/^(metadata|chapters|descriptions)$/.test(t.kind))return;
 if(/^(blob|data):/.test(s))f.call(window,s).then(function(r){return r.text();}).then(function(x){if(SB.test(x))sub('',x,t.label,t.srclang);}).catch(function(){});else sub(s,'',t.label,t.srclang);});}
var f=window.fetch;if(f)window.fetch=function(a){var u=a&&a.url||String(a);look(u,'fetch');var p=f.apply(this,arguments);
 p.then(function(r){var t=r.headers.get('content-type')||'';if(CT.test(t))send(r.url||u,'fetch-type',t);
  if(!/^(video|audio)\//i.test(t)||/mpegurl/i.test(t))try{var g=r.clone().body.getReader(),d=new TextDecoder(),s='';g.read().then(function n(x){if(x.value)s+=d.decode(x.value,{stream:true});
   var m=M3.test(s);if(!m&&!SB.test(s)||s.length>4e6){g.cancel();return;}if(x.done){m?list(r.url||String(u),s):sub(r.url||String(u),s);return;}return g.read().then(n);}).catch(function(){});}catch(e){}},function(){});return p;};
var X=XMLHttpRequest.prototype,o=X.open;X.open=function(m,u){look(String(u),'xhr');
 this.addEventListener('readystatechange',function(){if(this.readyState===2){var t=this.getResponseHeader('content-type')||'';if(CT.test(t))send(this.responseURL||u,'xhr-type',t);}
  if(this.readyState===4)try{var k=this.responseType,b=k===''||k==='text'?this.responseText:k==='arraybuffer'&&this.response?new TextDecoder().decode(new Uint8Array(this.response,0,Math.min(64,this.response.byteLength))):'';
   var m=b&&M3.test(b.slice(0,64));if(m||b&&SB.test(b.slice(0,200))){b=k==='arraybuffer'&&this.response.byteLength<4e6?new TextDecoder().decode(this.response):b;(m?list:sub)(this.responseURL||String(u),b);}}catch(e){}});
 return o.apply(this,arguments);};
var d=Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype,'src');
if(d&&d.set)Object.defineProperty(HTMLMediaElement.prototype,'src',{configurable:true,enumerable:d.enumerable,get:d.get,set:function(v){if(!/^blob:|^data:/.test(v))send(v,'src');d.set.call(this,v);}});
['loadstart','play'].forEach(function(n){document.addEventListener(n,function(e){var v=e.target;if(v&&v.currentSrc&&!/^blob:/.test(v.currentSrc))send(v.currentSrc,n);if(v&&v.querySelectorAll){tracks(v);setTimeout(tracks,2500,v);}},true);});
// luồng phụ (Worker): chèn cùng cách nghe vào đầu worker dạng blob, báo về qua BroadcastChannel
var W=window.Worker;if(W&&window.BroadcastChannel){var ch='rpm'+Math.random();new BroadcastChannel(ch).onmessage=function(e){send(e.data,'worker');};
 var shim="(function(){var b=new BroadcastChannel('"+ch+"'),E=/\\.(m3u8|mpd|mp4)(?:[?#]|$)/i,C=/mpegurl|dash\\+xml/i,f=self.fetch;self.fetch=function(a){var u=a&&a.url||String(a);if(E.test(u))b.postMessage(u);var p=f.apply(self,arguments);p.then(function(r){if(C.test(r.headers.get('content-type')||''))b.postMessage(r.url||u);},function(){});return p;};var o=XMLHttpRequest.prototype.open;XMLHttpRequest.prototype.open=function(m,u){if(E.test(u))b.postMessage(String(u));return o.apply(this,arguments);};})();";
 window.Worker=function(u,opt){try{if(/^blob:/.test(String(u))&&!(opt&&opt.type==='module'))u=URL.createObjectURL(new Blob([shim+"importScripts('"+u+"');"],{type:'text/javascript'}));}catch(e){}return new W(u,opt);};window.Worker.prototype=W.prototype;}
try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){look(e.name,'perf');});}).observe({type:'resource',buffered:true});}catch(e){}
})();

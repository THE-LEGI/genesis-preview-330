(function(mode,arg){
/* Update 40: what a page offers as files. Runs inside GENESIS's browser view; reads the page, changes nothing.
   mode "files": every video, sound and picture, each at the largest address the page itself offers.
   mode "best":  the largest address for the one picture whose address is given. */
var V=/\.(mp4|webm|m4v|mov|mkv|3gp)$/,A=/\.(mp3|ogg|oga|opus|m4a|aac|wav|flac)$/,I=/\.(jpe?g|png|gif|webp|avif|bmp)$/;
var BIG=['data-original','data-orig-file','data-full','data-full-src','data-fullsize','data-large','data-large-src','data-large-file','data-zoom-src','data-zoom-image','data-hires','data-src-full','data-file-url','data-image-full','data-original-src'];
function abs(u){try{u=new URL(u,location.href).href}catch(e){return ''}return u.indexOf('https://')===0?u:''}
function path(u){return u.split(/[?#]/)[0].toLowerCase()}
function clean(t){return (t||'').replace(/\s+/g,' ').trim().slice(0,80)}
/* As browsers read it: an address runs to the next space, so commas inside belong to it; then comes its size up to the next comma. */
function fromSet(set,base,list){
  var one=/[\s,]*(\S+)([^,]*)/y,m,u,s,e;
  while(set&&(m=one.exec(set))){
    u=m[1];s=m[2];
    for(e=u.length;e&&u[e-1]===',';)e--;
    if(e<u.length){u=u.slice(0,e);one.lastIndex-=s.length;s='';}
    s=/(?:^|\s)(\d+(?:\.\d+)?)([wx])(?=\s|$)/.exec(s);
    if(u)list.push([u,s?(s[2]==='w'?+s[1]:+s[1]*base):base]);
  }
}
function best(img){
  var c=[],base=img.naturalWidth||1,a=img.closest('a[href]'),link=a?abs(a.href):'';
  var linkIsPicture=link&&I.test(path(link));
  if(linkIsPicture)c.push([link,1e9]);
  BIG.forEach(function(n){var v=img.getAttribute(n);if(v)c.push([v,5e8]);});
  fromSet(img.getAttribute('srcset')||img.getAttribute('data-srcset'),base,c);
  var pic=img.closest('picture');
  if(pic)pic.querySelectorAll('source').forEach(function(s){fromSet(s.getAttribute('srcset')||s.getAttribute('data-srcset'),base,c);});
  var lazy=img.getAttribute('data-src')||img.getAttribute('data-lazy-src');if(lazy)c.push([lazy,base+1]);
  var own=img.currentSrc||img.src;c.push([own,base]);
  c.sort(function(x,y){return y[1]-x[1]});
  for(var i=0;i<c.length;i++){var u=abs(c[i][0]);if(u)return {u:u,same:u===abs(own),page:(link&&!linkIsPicture)?link:''};}
  return null;
}
if(mode==='best'){
  var want=abs(arg),found='';
  document.querySelectorAll('img').forEach(function(i){if(found)return;if(abs(i.currentSrc||i.src)===want||abs(i.src)===want){var b=best(i);if(b)found=b.u;}});
  return JSON.stringify({u:found||want});
}
var out=[],seen={};
function add(u,k,l,w,h,p,dw,dh){u=abs(u);if(!u||seen[u]||out.length>=600)return;seen[u]=1;out.push({u:u,k:k,l:clean(l),w:w||0,h:h||0,p:p||'',dw:dw||0,dh:dh||0});}
function meta(names,k){names.forEach(function(n){document.querySelectorAll('meta[property="'+n+'"],meta[name="'+n+'"]').forEach(function(m){var v=m.getAttribute('content');if(v&&(k==='image'||V.test(path(abs(v)))||A.test(path(abs(v)))))add(v,k,document.title);});});}
document.querySelectorAll('video,audio').forEach(function(m){
  var k=m.tagName==='AUDIO'?'audio':'video',l=m.title||m.getAttribute('aria-label')||document.title;
  if(m.currentSrc)add(m.currentSrc,k,l);if(m.getAttribute('src'))add(m.src,k,l);
  m.querySelectorAll('source[src]').forEach(function(s){add(s.src,k,(s.getAttribute('label')||s.getAttribute('res')||s.getAttribute('size')||'')+' '+l);});
});
meta(['og:video:secure_url','og:video:url','og:video'],'video');meta(['og:audio:secure_url','og:audio:url','og:audio'],'audio');
var HASV=!!document.querySelector('video,meta[property="og:video"],meta[property="og:video:url"]'),HASA=!!document.querySelector('audio,meta[property="og:audio"]');
/* Update 71: a download ICON counts like the word "download". A page draws such an icon as a named sign: an icon-font class (fa-download,
   bi-download, mdi-download), an SVG sign (#download, data-icon), a picture named download, or an icon-font word (file_download, get_app,
   save_alt). DLICON reads those names; it looks at names only, never at the pixels. */
/*DLICON-START*/
function DLICON(names){
  return /(^|[^a-z])(download(s|ing)?|file[-_ ]?download|get[-_ ]app|save[-_ ]alt|(cloud|tray|inbox|box|file|circle|square)[-_ ]arrow[-_ ](in[-_ ])?down([-_ ]tray)?|arrow[-_ ]down[-_ ](to[-_ ](line|bracket|square)|tray|on[-_ ]square)|arrow[-_ ]alt[-_ ]circle[-_ ]down|cloud[-_ ]download([-_ ]alt)?|herunterladen|descargar)([^a-z]|$)/i.test(String(names||'').replace(/([a-z])([A-Z])/g,'$1 $2'));
}
/*DLICON-END*/
function signs(a){
  var out=[a.className&&a.className.baseVal!==undefined?a.className.baseVal:a.className,a.id,a.getAttribute('data-icon'),a.getAttribute('data-action'),a.title,a.getAttribute('aria-label')],n=0;
  a.querySelectorAll('i,span,svg,use,img,em,b').forEach(function(e){
    if(n++>12)return;var c=e.className;out.push(c&&c.baseVal!==undefined?c.baseVal:c,e.getAttribute('data-icon'),e.getAttribute('aria-label'),e.getAttribute('title'),e.getAttribute('alt'),e.getAttribute('href'),e.getAttribute('xlink:href'));
    if(e.tagName==='IMG'){var f=String(e.getAttribute('src')||'').split(/[?#]/)[0].split('/').pop();if(f.length<60)out.push(f);}
    if(/material|icon|symbol/i.test(String(c&&c.baseVal!==undefined?c.baseVal:c))&&e.children.length===0)out.push(e.textContent);
  });
  return out.join(' ');
}
document.querySelectorAll('a[href]').forEach(function(a){
  var u=abs(a.href);if(!u)return;var p=path(u),t=clean(a.innerText||a.title||a.getAttribute('aria-label')||a.getAttribute('download'));
  var ICON=!V.test(p)&&!A.test(p)&&!I.test(p)&&!a.hasAttribute('download')&&(HASV||HASA)&&u.split('#')[0]!==location.href.split('#')[0]&&DLICON(signs(a));
  if(ICON&&/^(file_download|get_app|save_alt|download)?$/i.test(t))t='Download';
  if(V.test(p))add(u,'video',t);else if(A.test(p))add(u,'audio',t);
  else if(I.test(p)){if(/original|full ?size|full ?res|hi-?res|download|view larger|originalbild|volle gr/i.test(t))add(u,'image',t||'Original');}
  else if(ICON||a.hasAttribute('download')||/\b(downloads?|herunterladen|speichern|t\u00e9l\u00e9charger|descargar|scarica)\b/i.test(t)||/^\s*(mp4|webm|mkv|mov|mp3|flac|wav|m4a|ogg)\b/i.test(t)){
    /* a download link whose address does not end in a file name, e.g. "MP4 - 1280x720 (428 MB)" */
    if(/\b(mp4|webm|mkv|mov|m4v)\b/i.test(t))add(u,'video',t);else if(/\b(mp3|flac|wav|m4a|ogg|opus|aac)\b/i.test(t))add(u,'audio',t);
    /* Update 70: the site's own download link without a format in its name. It is listed when the page plays a video or a sound, or when the
       link is marked as a download by the page itself. Whether it really is a media file is checked when it is fetched; a page is never saved. */
    else if(a.hasAttribute('download')||HASV||HASA)add(u,HASV?'video':'audio','\u2B07 '+(t||'Download'));
  }
});
meta(['og:image:secure_url','og:image:url','og:image'],'image');
document.querySelectorAll('img').forEach(function(i){
  var b=best(i);if(!b)return;
  var small=i.naturalWidth<120||i.naturalHeight<120;
  if(small&&b.same&&!b.page)return;            /* icons and spacers */
  if(small&&b.same&&b.page&&i.naturalWidth<60)return;
  add(b.u,'image',i.alt||i.title,b.same?i.naturalWidth:0,b.same?i.naturalHeight:0,b.same?b.page:'',i.naturalWidth,i.naturalHeight);
});
if(mode==='main'){
  /* the one full picture of a picture page: a link named "original" first, else the largest picture shown, else the page's own preview picture */
  var pics=out.filter(function(o){return o.k==='image'&&!o.p}),pick='';
  for(var i=0;i<pics.length&&!pick;i++)if(/original|full ?size|full ?res|hi-?res|download|originalbild/i.test(pics[i].l)&&I.test(path(pics[i].u)))pick=pics[i].u;
  /* the picture shown largest wins; its address is already the largest one the page offers for it */
  if(!pick){var area=0;pics.forEach(function(o){if(o.dw>=300&&o.dw*o.dh>area){area=o.dw*o.dh;pick=o.u;}});}
  if(!pick){var big=pics.filter(function(o){return !o.w});if(big.length)pick=big[0].u;}
  return JSON.stringify({u:pick});
}
return JSON.stringify(out);
})

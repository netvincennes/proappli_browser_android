(function(){try{
var W=innerWidth,H=innerHeight,h=location.hostname,P=null;      // P : point du clic droit, sinon milieu de l'écran
function on(e){var r=e.getBoundingClientRect(),w=Math.min(r.right,W)-Math.max(r.left,0),t=Math.min(r.bottom,H)-Math.max(r.top,0);return w>0&&t>0?w*t:0}
function all(s,r){return [].slice.call((r||document).querySelectorAll(s))}
var POST='article,[role=article],[data-testid=tweet],[data-e2e=recommend-list-item-container],[aria-posinset],shreddit-post,.feed-shared-update-v2,[data-testid^=feedItem],[data-testid^=postThreadItem],.tgme_widget_message,._post,.status';
var LINK=/\/(posts|videos?|reels?|p|tv|status|photo|post|comments|pin|permalink|feed\/update|clip|spotlight|stories)\/|story_fbid=|\/permalink\.php|\/watch\/?\?|\/photo\/?\?|t\.me\/\w+\/\d+|wall-?\d+_\d+/;
var boxes=all('[role=dialog],dialog[open]').filter(function(d){return on(d)>W*H*0.2&&(d.querySelector(POST)||(d.querySelector('video,img')&&!/cookie/i.test(d.textContent)))}),root=boxes.length?boxes[boxes.length-1]:document;
var c=all(POST,root).filter(on);
c=c.filter(function(e){return !c.some(function(o){return o!==e&&o.contains(e)})});
function links(e){var a=all('a[href]',e).filter(function(x){return LINK.test(x.href)&&!/\/(analytics|photo_tagging|likes|retweets|quotes)$/.test(x.href)});
 return a.filter(function(x){return x.querySelector('time')}).concat(a).map(function(x){return x.href})}
function at(e){var r=e.getBoundingClientRect();return P&&r.top<=P[1]&&r.bottom>=P[1]&&r.left<=P[0]&&r.right>=P[0]}
var here=LINK.test(location.href),key=(location.href.match(/\/(?:status|p|reels?|video|photo|post|pin|comments|posts)\/([\w:.-]+)/)||[])[1],post=null,best=-1;
c.forEach(function(e){var r=e.getBoundingClientRect(),mid=r.top<=H/2&&r.bottom>=H/2&&r.left<=W/2&&r.right>=W/2,s=on(e)+(mid?W*H:0);
 if(key&&links(e).some(function(u){return u.indexOf(key)>=0}))s+=3*W*H;if(at(e))s+=9*W*H;if(s>best){best=s;post=e}});
var area=post||(boxes.length?root:document.querySelector('main,[role=main]')||document.body);
var url=here?location.href:'',l=post?links(post):[];
if(post&&(!url||(key&&l.length&&!l.some(function(u){return u.indexOf(key)>=0})&&c.length>1&&!boxes.length)))url=l[0]||url;
if(!url&&/tiktok\.com$/.test(h)){var x=area.querySelector('[id^=xgwrapper-]'),n=x&&(x.id.match(/(\d{15,})$/)||[])[1],a=area.querySelector('a[href*="/@"]'),u=a&&(a.getAttribute('href').match(/@[\w.]+/)||[])[0];if(n&&u)url='https://www.tiktok.com/'+u+'/video/'+n}
if(/(^|\.)facebook\.com$/.test(h)&&!LINK.test(url)){var fv=all('[data-video-id]',area),f1=fv.filter(at)[0]||fv[0],fi=f1&&f1.getAttribute('data-video-id');if(/^\d+$/.test(fi||''))url='https://www.facebook.com/watch/?v='+fi}
var sp=post&&post.getAttribute('permalink');if(sp)url=new URL(sp,location.href).href;
function txt(e){return (e.innerText||e.textContent||'').replace(/[ \t]+\n/g,'\n').trim()}
function first(s){var r=all(s,area).filter(function(e){return txt(e)});r=r.filter(function(e){return !r.some(function(o){return o!==e&&o.contains(e)})});return r}
var T=first('[data-testid=tweetText],[data-ad-preview=message],[data-ad-comet-preview=message],[data-ad-rendering-role=story_message],[data-e2e=browse-video-desc],[data-e2e=video-desc],[data-testid=postText],.update-components-text,.tgme_widget_message_text,[slot=text-body],[slot=title],.wall_post_text,.status__content');
if(/(^|\.)(x|twitter)\.com$/.test(h))T=T.slice(0,1);
var text=T.map(txt).join('\n\n');
var meta=function(n){var m=document.querySelector('meta[property="'+n+'"],meta[name="'+n+'"]');return m?m.content:''};
if(!text&&here&&!post)text=meta('og:description')||meta('description');
if(!T.length&&!text)text=first('h1').map(txt).join('\n\n');
if(!text)text=first('[dir=auto]').map(txt).sort(function(a,b){return b.length-a.length})[0]||'';
if(!text&&here)text=meta('og:description')||meta('description');
var sel=String(getSelection()||'').trim();if(sel)text=sel;
var A=area.querySelector('[data-testid=User-Name] a,[data-e2e=video-author-uniqueid],[data-e2e=browse-username],[data-ad-rendering-role=profile_name],.tgme_widget_message_owner_name,.update-components-actor__name,h2 a,h3 a,h4 a');
if(!A)A=first('header a[href],a[href^="/profile/"]')[0];
var by=A?txt(A).split('\n')[0]:(area.getAttribute&&area.getAttribute('author'))||'';
var tm=area.querySelector('time[datetime]');
var im=all('img',area).filter(function(i){var r=i.getBoundingClientRect(),w=i.naturalWidth||r.width,t=i.naturalHeight||r.height;
 return w>=200&&t>=150&&r.width>=100&&!/emoji|profile_images|avatar|static\.xx|rsrc\.php/.test(i.currentSrc||i.src)&&!i.closest('[data-testid=videoPlayer]')}).map(function(i){
 var b=i.currentSrc||i.src,m=0;(i.srcset||'').split(/,\s+/).forEach(function(s){var p=s.trim().split(/\s+/),n=parseFloat(p[1])||0;if(n>m){m=n;b=p[0]}});return {u:new URL(b,location.href).href,a:(i.alt||'').slice(0,300)}});
all('.tgme_widget_message_photo_wrap',area).forEach(function(e){var m=(e.style.backgroundImage||'').match(/url\(["']?(https:[^"')]+)/);if(m)im.push({u:m[1],a:''})});
var v=!!area.querySelector('video,[data-testid=videoPlayer],.tgme_widget_message_video_player,shreddit-player,shreddit-player-2');
return JSON.stringify({url:url||location.href,exact:!!url,by:by,date:tm?tm.getAttribute('datetime'):'',text:text,images:im,video:v,title:document.title})
}catch(e){return JSON.stringify({url:location.href,error:String(e)})}})()
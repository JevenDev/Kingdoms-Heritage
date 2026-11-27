(() => {
'use strict';
const K=HeritageKit,T=HeritageItemText,images=new Map(),glyphs=new Map(),tints=new Map(),glyphChoices=new Map();
const purseTitleColor='#bd9838';
const coinImage=coin=>'numismatic/'+coin+'_coin.png';
let assetPromise,playerGeometry,tooltip,tooltipKey='',tooltipState=null,tooltipFrame=null;
const reducedMotion=matchMedia('(prefers-reduced-motion: reduce)');
const assetBase=new URL('assets/',document.currentScript.src),atlasUrls=[0,1].map(page=>new URL('items-'+page+'.png',assetBase).href);
function image(name) {return images.get(name);}
async function assets() {
  if(assetPromise)return assetPromise;
  assetPromise=(async()=>{
    const files=[...HeritagePlayerData.textures.map(texture=>texture.file),...Object.keys(HeritageEquipmentData.assets),...['armor','health','hunger','info','mana',...['armor','health','hunger'].flatMap(kind=>['empty','half','full'].map(state=>kind+'_'+state))].map(name=>'stats/'+name+'.png'),'inventory.png','steve.png','items-0.png','items-1.png','numismatic/purse_widget.png',...['gold','silver','bronze'].map(coinImage),...['helmet','chestplate','leggings','boots','shield'].map(slot=>'empty_armor_slot_'+slot+'.png'),'armor/leather_layer_1_overlay.png','armor/leather_layer_2_overlay.png',...['leather','chainmail','iron','gold','diamond','netherite','turtle'].flatMap(material=>[1,2].map(layer=>'armor/'+material+'_layer_'+layer+'.png')).filter(file=>!file.includes('turtle_layer_2'))];
    const base=assetBase;
    await Promise.all([fetch(new URL('player/models.bin',base)).then(response=>{if(!response.ok)throw new Error('Player models could not load.');return response.arrayBuffer();}).then(buffer=>{playerGeometry=buffer;}),...files.map(async file=>{const img=new Image();img.src=new URL(file,base);await img.decode();images.set(file,img);})]);
    for(const provider of HeritageAssets.providers) {
      const img=new Image();img.src=provider.image;await img.decode();
      const c=document.createElement('canvas');c.width=img.width;c.height=img.height;const ctx=c.getContext('2d',{willReadFrequently:true});ctx.drawImage(img,0,0);
      const pixels=ctx.getImageData(0,0,c.width,c.height).data,rows=provider.chars.map(row=>Array.from(row)),sw=c.width/rows[0].length,sh=c.height/rows.length,scale=(provider.height||8)/sh;
      rows.forEach((row,y)=>row.forEach((ch,x)=>{
        if(ch==='\0'||glyphs.has(ch))return;
        let width=0;
        for(let col=sw-1;col>=0&&!width;col--)for(let r=0;r<sh;r++)if(pixels[((y*sh+r)*c.width+x*sw+col)*4+3]){width=col+1;break;}
        glyphs.set(ch,{img,x:x*sw,y:y*sh,sw,sh,scale,ascent:provider.ascent,advance:Math.floor(.5+width*scale)+1});
      }));
    }
    glyphs.get(' ').advance=4;
    for(const [ch,glyph] of glyphs){if(!glyphChoices.has(glyph.advance))glyphChoices.set(glyph.advance,[]);glyphChoices.get(glyph.advance).push(ch);}
    const response=await fetch(new URL('text.json',base));if(!response.ok)throw new Error('Item text data could not load.');T.configure(await response.json());
    const attributes=await fetch(new URL('attributes.json',base));if(!attributes.ok)throw new Error('Item attributes could not load.');const durability=await fetch(new URL('durability.json',base));if(!durability.ok)throw new Error('Item durability could not load.');HeritageKitStats.configure(await attributes.json(),await durability.json());
  })();
  return assetPromise;
}
function textWidth(text) {return Array.from(text).reduce((sum,ch)=>sum+(glyphs.get(ch)||glyphs.get('?')).advance,0);}
function text(ctx,value,x,y,color='#fff',shadow=false) {
  if(shadow)text(ctx,value,x+1,y+1,'#3f3f3f');
  for(const ch of String(value)) {
    const g=glyphs.get(ch)||glyphs.get('?'),key=ch+color;
    if(!tints.has(key)) {
      if(tints.size>=3072)tints.clear();
      const c=document.createElement('canvas');c.width=g.sw;c.height=g.sh;const cc=c.getContext('2d');cc.drawImage(g.img,g.x,g.y,g.sw,g.sh,0,0,g.sw,g.sh);cc.globalCompositeOperation='source-in';cc.fillStyle=color;cc.fillRect(0,0,c.width,c.height);tints.set(key,c);
    }
    ctx.drawImage(tints.get(key),x,y+7-g.ascent,g.sw*g.scale,g.sh*g.scale);x+=g.advance;
  }
}
function icon(id) {
  const node=document.createElement('span'),item=K.items.get(K.normalize(id));
  node.className='mc-item';node.setAttribute('aria-hidden','true');
  if(item?.page!==undefined) {node.style.backgroundImage='url("'+atlasUrls[item.page]+'")';node.style.backgroundPosition=-item.x+'px '+(-item.y)+'px';}
  else if(item?.coin){
    node.classList.add('mc-mod-icon');
    node.style.backgroundImage='url("'+new URL(coinImage(item.coin),assetBase).href+'")';
  }else {
    node.classList.add('mc-missing');
    const show=sprite=>{
      if(!sprite)return;
      node.classList.replace('mc-missing','mc-mod-icon');node.style.backgroundImage='url("'+sprite.url+'")';
    };
    if(item?.sprite===undefined)item?.loadIcon?.().then(show);else show(item.sprite);
  }
  return node;
}
function item(ctx,stack,x,y,onMissing,offsetX=0) {
  const data=K.items.get(K.normalize(stack.id)),iconX=x+offsetX;
  if(data?.page!==undefined)ctx.drawImage(image('items-'+data.page+'.png'),data.x,data.y,32,32,iconX,y,16,16);
  else if(data?.coin&&image(coinImage(data.coin)))ctx.drawImage(image(coinImage(data.coin)),iconX,y,16,16);
  else if(data?.sprite)ctx.drawImage(data.sprite.canvas,iconX,y,16,16);
  else {
    if(data?.loadIcon&&data.sprite===undefined)onMissing?.(data);
    ctx.fillStyle='#000';ctx.fillRect(iconX,y,16,16);ctx.fillStyle='#f0f';ctx.fillRect(iconX,y,8,8);ctx.fillRect(iconX+8,y+8,8,8);
  }
  const bar=HeritageKitStats.durability(stack);if(bar){ctx.fillStyle='#000';ctx.fillRect(x+2,y+13,13,2);ctx.fillStyle='hsl('+bar.hue+' 100% 50%)';ctx.fillRect(x+2,y+13,bar.width,1);}
  if((stack.count??1)>1) {const count=String(stack.count);text(ctx,count,x+17-textWidth(count),y+9,'#fff',true);}
}
function glyphAdvance(glyph){return (glyphs.get(glyph.ch)||glyphs.get('?')).advance+(glyph.bold?1:0);}
function drawTooltipText(ctx,line,x,y,tick){
  const draws=line.map((glyph,index)=>{
    const original=glyphs.get(glyph.ch)||glyphs.get('?'),choices=glyphChoices.get(original.advance);
    return {...glyph,ch:glyph.obfuscated&&glyph.ch!==' '?choices[(tick*37+index*71)%choices.length]:glyph.ch};
  });
  for(const shadow of [true,false]){
    let cursor=x;
    for(const glyph of draws){
      const advance=glyphAdvance(glyph),raw=Number.parseInt(glyph.color.slice(1),16);
      const tint=shadow?'#'+((raw&0xfcfcfc)>>2).toString(16).padStart(6,'0'):glyph.color,offset=shadow?1:0;
      ctx.save();ctx.translate(cursor+offset,y+offset);
      if(glyph.italic)ctx.transform(1,0,-.25,1,1,0);
      text(ctx,glyph.ch,0,0,tint);
      if(glyph.bold)text(ctx,glyph.ch,1,0,tint);
      ctx.restore();
      ctx.fillStyle=tint;
      if(glyph.underlined)ctx.fillRect(cursor+offset-1,y+offset+8,advance+1,1);
      if(glyph.strikethrough)ctx.fillRect(cursor+offset-1,y+offset+3.5,advance+1,1);
      cursor+=advance;
    }
  }
}
function showTooltip(lines,x,y,owner,coins=[],hud=null){
  if(!glyphs.size)return;
  if(!lines.length){hideTooltip();return;}
  if(!tooltip){tooltip=document.createElement('canvas');tooltip.id='inventory-tooltip';tooltip.className='mc-tooltip';tooltip.setAttribute('popover','manual');document.body.append(tooltip);}
  if(tooltipState?.owner!==owner){hideTooltip();owner.setAttribute('aria-describedby',((owner.getAttribute('aria-describedby')||'')+' '+tooltip.id).trim());}
  const host=owner.closest('dialog[open]')??document.body;
  if(tooltip.parentElement!==host)host.append(tooltip);
  tooltipState={lines,x,y,owner,coins,hud};
  const styled=lines.map((line,index)=>Array.isArray(line)?line:T.parse(line,{color:index?'#aaaaaa':'#ffffff'}));
  const limit=Math.max(20,Math.min(280,Math.floor((innerWidth-20)/2)-8)),wrapped=T.wrap(styled,limit,glyphAdvance);
  const animated=wrapped.some(line=>line.some(glyph=>glyph.obfuscated))&&!reducedMotion.matches,tick=animated?Math.floor(performance.now()/50):0;
  const width=Math.max(...wrapped.map(line=>line.reduce((sum,glyph)=>sum+glyphAdvance(glyph),0)),
    ...coins.map(([,count])=>12+textWidth(String(count))),hud?Math.min(10,hud.slots)*8+1:0)+8;
  const hudHeight=hud?9+Math.max(0,Math.ceil(hud.slots/10)-1)*Math.max(3,10-Math.max(0,Math.ceil(hud.slots/10)-2))+2:0;
  const rows=wrapped.length+coins.length,height=(rows===1?8:rows*10)+8+hudHeight,key=JSON.stringify([wrapped,coins,hud,width,tick]);
  if(key!==tooltipKey){
    tooltipKey=key;tooltip.width=width*2;tooltip.height=height*2;
    const ctx=tooltip.getContext('2d');ctx.scale(2,2);ctx.imageSmoothingEnabled=false;ctx.fillStyle='#100010f0';ctx.fillRect(1,0,width-2,height);ctx.fillRect(0,1,width,height-2);
    const border=ctx.createLinearGradient(0,0,0,height);border.addColorStop(0,'#5000ff50');border.addColorStop(1,'#28007f50');ctx.fillStyle=border;ctx.fillRect(1,1,width-2,1);ctx.fillRect(1,height-2,width-2,1);ctx.fillRect(1,1,1,height-2);ctx.fillRect(width-2,1,1,height-2);
    if(hud)drawHud(ctx,hud,4,4);
    wrapped.forEach((line,index)=>drawTooltipText(ctx,line,4,4+hudHeight+index*10+(index?2:0),tick));
    for(const [index,[coin,count]] of coins.entries()){
      const row=6+hudHeight+(wrapped.length+index)*10;
      ctx.drawImage(image(coinImage(coin)),0,row-5,16,16);
      drawTooltipText(ctx,Array.from(String(count),ch=>({ch,color:T.colors.gray})),16,row,tick);
    }
    const textLines=wrapped.map(line=>line.map(glyph=>glyph.ch).join(''));
    tooltip.setAttribute('role','tooltip');
    tooltip.setAttribute('aria-label',[...textLines,...coins.map(([coin,count])=>count+' '+coin)].join('\n'));
  }
  const bounds=globalThis.HeritageSession?.viewportBounds?.()??{left:0,top:0,right:innerWidth,bottom:innerHeight};
  tooltip.hidden=false;tooltip.style.left=Math.max(bounds.left+4,Math.min(x+12,bounds.right-width*2-4))+'px';tooltip.style.top=Math.max(bounds.top+4,Math.min(y-12,bounds.bottom-height*2-4))+'px';
  if(!tooltip.matches(':popover-open'))tooltip.showPopover();
  tooltipState.animated=animated;if(!tooltipFrame)tooltipFrame=requestAnimationFrame(updateTooltip);
}
function updateTooltip(){
  tooltipFrame=null;const state=tooltipState;if(!state)return;
  if(!state.owner.isConnected||!state.owner.checkVisibility()){hideTooltip();return;}
  if(state.animated)showTooltip(state.lines,state.x,state.y,state.owner,state.coins,state.hud);
  else tooltipFrame=requestAnimationFrame(updateTooltip);
}
function hideTooltip(){
  if(tooltipState){
    const owner=tooltipState.owner,ids=(owner.getAttribute('aria-describedby')||'').split(' ').filter(id=>id&&id!==tooltip.id);
    if(ids.length)owner.setAttribute('aria-describedby',ids.join(' '));else owner.removeAttribute('aria-describedby');
  }
  if(tooltip){if(tooltip.matches(':popover-open'))tooltip.hidePopover();tooltip.hidden=true;}
  tooltipState=null;if(tooltipFrame){cancelAnimationFrame(tooltipFrame);tooltipFrame=null;}
}
function bindTooltip(node,lines,coins,hud,position) {
  const show=(x,y)=>{
    if(position)({x,y}=position());
    showTooltip(typeof lines==='function'?lines():lines,x,y,node,coins?.(),hud?.());
  };
  node.addEventListener('pointermove',event=>show(event.clientX,event.clientY));
  node.addEventListener('pointerleave',hideTooltip);
  const showAtControl=()=>{const r=node.getBoundingClientRect();show(r.right,r.top);};
  node.addEventListener('focus',showAtControl);
  node.addEventListener('blur',hideTooltip);
}
function setupTooltips(screen='kit') {
  const sprites=new WeakMap();
  HeritageTooltips.setup({screen,font:glyphs,sprite:(glyph,color)=>{
    let colors=sprites.get(glyph);if(!colors){colors=new Map();sprites.set(glyph,colors);}
    if(!colors.has(color)){
      const canvas=document.createElement('canvas');canvas.width=glyph.sw;canvas.height=glyph.sh;
      const ctx=canvas.getContext('2d');ctx.drawImage(glyph.img,glyph.x,glyph.y,glyph.sw,glyph.sh,0,0,glyph.sw,glyph.sh);
      ctx.globalCompositeOperation='source-in';ctx.fillStyle='#'+color.toString(16).padStart(6,'0');ctx.fillRect(0,0,canvas.width,canvas.height);colors.set(color,canvas);
    }
    return colors.get(color);
  }});
}
const rotate=(p,yaw,pitch=0)=>{const cy=Math.cos(yaw),sy=Math.sin(yaw),cp=Math.cos(pitch),sp=Math.sin(pitch);const x=p[0]*cy+p[2]*sy,z=p[2]*cy-p[0]*sy;return [x,p[1]*cp-z*sp,p[1]*sp+z*cp];};
const shaded=new WeakMap(),leather=new Map();
function leatherTexture(layer,stack) {
  const raw=stack.components?.['minecraft:dyed_color'],color=typeof raw==='number'?raw:raw?.rgb??0xa06540,key=layer+':'+color;
  if(leather.has(key))return leather.get(key);
  const base=image('armor/leather_layer_'+layer+'.png'),c=document.createElement('canvas');c.width=base.width;c.height=base.height;
  const ctx=c.getContext('2d');ctx.drawImage(base,0,0);ctx.globalCompositeOperation='multiply';ctx.fillStyle='#'+(color&0xffffff).toString(16).padStart(6,'0');ctx.fillRect(0,0,c.width,c.height);ctx.globalCompositeOperation='destination-in';ctx.drawImage(base,0,0);ctx.globalCompositeOperation='source-over';ctx.drawImage(image('armor/leather_layer_'+layer+'_overlay.png'),0,0);leather.set(key,c);if(leather.size>32)leather.delete(leather.keys().next().value);return c;
}
function shadeTexture(texture,shade) {
  if(shade===1)return texture;
  if(!shaded.has(texture))shaded.set(texture,new Map());
  const cache=shaded.get(texture);
  if(cache.has(shade))return cache.get(shade);
  const c=document.createElement('canvas');c.width=texture.width;c.height=texture.height;const ctx=c.getContext('2d');ctx.drawImage(texture,0,0);ctx.globalCompositeOperation='source-atop';ctx.fillStyle='rgba(0,0,0,'+(1-shade)+')';ctx.fillRect(0,0,c.width,c.height);cache.set(shade,c);return c;
}
const modelCache=new Map();
function modelFaces(range) {
  const key=range[0]+':'+range[1];
  if(!modelCache.has(key)){
    modelCache.set(key,HeritagePlayer.quads(playerGeometry,range));
    if(modelCache.size>64)modelCache.delete(modelCache.keys().next().value);
  }
  return modelCache.get(key);
}
function modelSurface(face) {
  if(face.surface)return face.surface;
  const data=HeritagePlayerData.textures[face.texture],texture=image(data.file),xs=face.uv.map(p=>p[0]*texture.width),ys=face.uv.map(p=>p[1]*texture.height);
  const x=Math.floor(Math.min(...xs)),y=Math.floor(Math.min(...ys)),w=Math.ceil(Math.max(...xs))-x,h=Math.ceil(Math.max(...ys))-y;
  const canvas=document.createElement('canvas');canvas.width=Math.max(1,w);canvas.height=Math.max(1,h);
  const ctx=canvas.getContext('2d'),pattern=ctx.createPattern(texture,'repeat');
  const paint=()=>{ctx.save();ctx.translate(-x,-y);ctx.fillStyle=pattern;ctx.fillRect(x,y,canvas.width,canvas.height);ctx.restore();};paint();
  if(face.color!==0xffffff){
    ctx.globalCompositeOperation='multiply';ctx.fillStyle='#'+face.color.toString(16).padStart(6,'0');ctx.fillRect(0,0,canvas.width,canvas.height);
    ctx.globalCompositeOperation='destination-in';paint();
  }
  return face.surface={texture:canvas,uv:xs.map((u,i)=>[u-x,ys[i]-y])};
}
function drawModelFace(ctx,face) {
  const [a,b,c]=face.points,[u,v,w]=face.uv,du=v[0]-u[0],dv=v[1]-u[1],eu=w[0]-u[0],ev=w[1]-u[1],det=du*ev-eu*dv;
  if(Math.abs(det)<1e-9)return;
  const ax=((b[0]-a[0])*ev-(c[0]-a[0])*dv)/det,ay=((b[1]-a[1])*ev-(c[1]-a[1])*dv)/det,bx=(du*(c[0]-a[0])-eu*(b[0]-a[0]))/det,by=(du*(c[1]-a[1])-eu*(b[1]-a[1]))/det;
  ctx.save();ctx.beginPath();face.points.forEach((point,i)=>i?ctx.lineTo(point[0],point[1]):ctx.moveTo(point[0],point[1]));ctx.closePath();ctx.clip();
  ctx.transform(ax,ay,bx,by,a[0]-ax*u[0]-bx*u[1],a[1]-ay*u[0]-by*u[1]);
  ctx.drawImage(shadeTexture(face.texture,face.shade),0,0);ctx.restore();
}
function player(ctx,kit,aim,x=51,y=47,scale=1.75) {
  const P=HeritagePlayer,equipped=P.equipment(kit),lookYaw=-Math.atan(aim.x/40),lookPitch=-Math.atan(aim.y/40),yaw=lookYaw*.35,pitch=lookPitch*.12,faces=[];
  const project=p=>{const q=rotate([p[0],p[1]-16,p[2]],yaw,pitch);return [x+q[0]*scale,y+q[1]*scale,q[2]];};
  const head=p=>P.head(p,lookYaw,lookPitch),right=p=>P.arm(p,-1,!!equipped.main),left=p=>P.arm(p,1,!!equipped.off);
  function box(texture,cx,cy,cz,w,h,d,u,v,inflate=0,attach=p=>p) {
    if(!texture)return;
    const x0=cx-w/2-inflate,x1=cx+w/2+inflate,y0=cy-h/2-inflate,y1=cy+h/2+inflate,z0=cz-d/2-inflate,z1=cz+d/2+inflate;
    const vertices=[[x0,y0,z0],[x1,y0,z0],[x1,y1,z0],[x0,y1,z0],[x0,y0,z1],[x1,y0,z1],[x1,y1,z1],[x0,y1,z1]];
    const definitions=[
      [[0,1,2,3],u+d,v+d,w,h,1],[[5,4,7,6],u+d+w+d,v+d,w,h,.68],
      [[4,0,3,7],u,v+d,d,h,.78],[[1,5,6,2],u+d+w,v+d,d,h,.88],
      [[4,5,1,0],u+d,v,w,d,1],[[3,2,6,7],u+d+w,v,w,d,.55]
    ];
    for(const [indexes,tx,ty,tw,th,shade] of definitions) {
      const points=indexes.map(i=>project(attach(vertices[i])));
      const cross=(points[1][0]-points[0][0])*(points[3][1]-points[0][1])-(points[1][1]-points[0][1])*(points[3][0]-points[0][0]);
      if(cross<=0)continue;
      faces.push({points,texture,tx,ty,tw,th,shade,depth:points.reduce((sum,p)=>sum+p[2],0)/4});
    }
  }
  function model(range,attach) {
    for(const face of modelFaces(range)){
      const vertices=face.points.map(attach),points=vertices.map(project);
      if(!P.visible(points))continue;
      const ab=vertices[1].map((n,i)=>n-vertices[0][i]),ad=vertices[3].map((n,i)=>n-vertices[0][i]),normal=[ab[1]*ad[2]-ab[2]*ad[1],ab[2]*ad[0]-ab[0]*ad[2],ab[0]*ad[1]-ab[1]*ad[0]];
      const shade=Math.round((.65+.35*Math.abs(normal[2])/Math.max(1e-9,Math.hypot(...normal)))*20)/20;
      faces.push({...modelSurface(face),points,shade,depth:points.reduce((sum,p)=>sum+p[2],0)/4});
    }
  }
  const skin=image('steve.png');
  box(skin,0,4,0,8,8,8,0,0,0,head);box(skin,0,14,0,8,12,4,16,16);
  box(skin,-6,14,0,4,12,4,40,16,0,right);box(skin,6,14,0,4,12,4,32,48,0,left);
  box(skin,-2,26,0,4,12,4,0,16);box(skin,2,26,0,4,12,4,16,48);
  box(skin,0,4,0,8,8,8,32,0,.25,head);box(skin,0,14,0,8,12,4,16,32,.25);
  box(skin,-6,14,0,4,12,4,40,32,.25,right);box(skin,6,14,0,4,12,4,48,48,.25,left);
  box(skin,-2,26,0,4,12,4,0,32,.25);box(skin,2,26,0,4,12,4,0,48,.25);
  for(const [slot,stack] of equipped.armor) {
    const data=K.items.get(K.normalize(stack.id));
    if(!data?.material)continue;
    const layer=slot===37?2:1,texture=data.material==='leather'?leatherTexture(layer,stack):image('armor/'+data.material+'_layer_'+layer+'.png');
    if(slot===39)box(texture,0,4,0,8,8,8,0,0,1,head);
    if(slot===38){box(texture,0,14,0,8,12,4,16,16,1);box(texture,-6,14,0,4,12,4,40,16,1,right);box(texture,6,14,0,4,12,4,40,16,1,left);}
    if(slot===37){box(texture,0,14,0,8,12,4,16,16,.5);box(texture,-2,26,0,4,12,4,0,16,.5);box(texture,2,26,0,4,12,4,0,16,.5);}
    if(slot===36){box(texture,-2,26,0,4,12,4,0,16,1);box(texture,2,26,0,4,12,4,0,16,1);}
  }
  for(const [stack,side,context] of [[equipped.main,-1,0],[equipped.off,1,1]])if(stack){
    const range=HeritagePlayerData.models[K.normalize(stack.id)];
    if(range)model(range,p=>P.hand(p,side,HeritagePlayerData.transforms[range[2]][context]));
  }
  if(equipped.head){
    const id=K.normalize(equipped.head.id),range=HeritagePlayerData.models[id];
    if(range)model(range,p=>head(P.headItem(p,id,HeritagePlayerData.transforms[range[2]][2])));
  }
  const worn=equipped.chest&&HeritagePlayerData.worn[K.normalize(equipped.chest.id)];
  if(worn)model(worn,p=>p.map(n=>n*16));
  faces.sort((a,b)=>b.depth-a.depth);
  for(const face of faces) {
    if(face.uv){drawModelFace(ctx,face);continue;}
    const [a,b,,d]=face.points;ctx.save();ctx.transform((b[0]-a[0])/face.tw,(b[1]-a[1])/face.tw,(d[0]-a[0])/face.th,(d[1]-a[1])/face.th,a[0],a[1]);
    ctx.drawImage(shadeTexture(face.texture,face.shade),face.tx,face.ty,face.tw,face.th,0,0,face.tw,face.th);ctx.restore();
  }
}
let carriedGhost,carriedKey='',carriedPointer={x:20,y:20};
function moveCursor(event) {carriedPointer={x:event.clientX,y:event.clientY};if(carriedGhost){carriedGhost.style.left=event.clientX+10+'px';carriedGhost.style.top=event.clientY-16+'px';}}
function setCursor(stack) {
  document.addEventListener('pointermove',moveCursor,{passive:true});
  const key=JSON.stringify(stack?[stack,!!K.items.get(K.normalize(stack.id))?.loadIcon]:null);if(key===carriedKey)return;carriedKey=key;carriedGhost?.remove();carriedGhost=null;
  document.body.classList.toggle('mc-carrying',!!stack);
  if(!stack)return;
  carriedGhost=document.createElement('div');carriedGhost.className='mc-drag-stack mc-carried-stack';carriedGhost.setAttribute('aria-hidden','true');carriedGhost.append(icon(stack.id));
  if((stack.count??1)>1){const count=document.createElement('span');count.textContent=stack.count;carriedGhost.append(count);}
  document.body.append(carriedGhost);moveCursor({clientX:carriedPointer.x,clientY:carriedPointer.y});hideTooltip();
}
function dragStart(event,payload,onDrop,options={}) {
  if(!(options.buttons??[0]).includes(event.button)||event.isPrimary===false)return;
  const source=options.source??event.target.closest('button');if(!source)return;
  const start={x:event.clientX,y:event.clientY,time:performance.now()},pointerId=event.pointerId;
  let active=true,moved=false,cancelled=false,ghost,target,ghostKey;const visited=[],button=event.button;
  source.setPointerCapture(pointerId);
  function clearPreview() {
    ghost?.remove();ghost=null;target?.classList.remove('mc-drop-target');target=null;
    document.body.classList.remove('mc-dragging');hideTooltip();options.onPreviewEnd?.();
  }
  function cleanup() {
    if(!active)return;
    active=false;clearPreview();
    window.removeEventListener('pointermove',move,true);window.removeEventListener('pointerup',up,true);window.removeEventListener('pointercancel',cancel,true);window.removeEventListener('keydown',escape,true);window.removeEventListener('blur',cleanup);
    source.removeEventListener('lostpointercapture',cancel);
    if(source.hasPointerCapture(pointerId))source.releasePointerCapture(pointerId);
  }
  function destination(event) {
    const element=document.elementFromPoint(event.clientX,event.clientY);
    if(options.dropTarget)return options.dropTarget(element);
    const slot=element?.closest('.mc-slot');
    return slot?.closest('.mc-inventory')?.dataset.editable==='true'?slot:null;
  }
  function move(event) {
    if(!active||cancelled||event.pointerId!==pointerId)return;
    let changed=!moved;
    if(!moved){
      if(Math.hypot(event.clientX-start.x,event.clientY-start.y)<5)return;
      if(event.pointerType==='touch'&&performance.now()-start.time<180)return;
      moved=true;hideTooltip();document.body.classList.add('mc-dragging');
      ghost=document.createElement('div');ghost.className='mc-drag-stack';ghost.setAttribute('aria-hidden','true');document.body.append(ghost);
    }
    event.preventDefault();ghost.style.left=event.clientX+10+'px';ghost.style.top=event.clientY-16+'px';
    const next=destination(event);
    if(target!==next){target?.classList.remove('mc-drop-target');target=next;target?.classList.add('mc-drop-target');if(target){const raw=target.dataset.slot,value=/^\d+$/.test(raw)?Number(raw):raw;if(!visited.includes(value)){visited.push(value);changed=true;}}}
    if(changed){
      const preview=options.onPreview?.({slots:[...visited],button}),stack=preview?preview.cursor?.entry.item:payload.item,key=JSON.stringify(stack??null);
      if(key!==ghostKey){
        ghostKey=key;ghost.hidden=!stack;ghost.replaceChildren();
        if(stack){ghost.append(icon(stack.id));if((stack.count??1)>1){const count=document.createElement('span');count.textContent=stack.count;ghost.append(count);}}
      }
    }
  }
  function up(event) {
    if(!active||event.pointerId!==pointerId)return;
    const raw=destination(event)?.dataset.slot,value=raw===undefined?null:/^\d+$/.test(raw)?Number(raw):raw,dragged=moved;
    cleanup();
    if(!dragged&&!cancelled&&!options.onTap)return;
    event.preventDefault();
    const suppress=event=>{event.preventDefault();event.stopImmediatePropagation();};
    for(const type of ['click','contextmenu'])window.addEventListener(type,suppress,{capture:true,once:true});setTimeout(()=>{for(const type of ['click','contextmenu'])window.removeEventListener(type,suppress,true);},0);
    if(!cancelled&&!dragged){options.onTap?.(event);return;}
    if(!cancelled&&value!==null&&(options.dropTarget||HeritageEquipment.valid(value)))onDrop(value,{slots:visited,button:event.button??0});
  }
  function cancel(event){if(event.pointerId===pointerId)cleanup();}
  function escape(event){if(event.key==='Escape'){cancelled=true;clearPreview();event.preventDefault();event.stopImmediatePropagation();}}
  window.addEventListener('pointermove',move,{capture:true,passive:false});window.addEventListener('pointerup',up,true);window.addEventListener('pointercancel',cancel,true);window.addEventListener('keydown',escape,true);window.addEventListener('blur',cleanup);
  source.addEventListener('lostpointercapture',cancel);
  return cleanup;
}
function createPursePopup(inventory,toggle,control) {
  const stats=HeritageKitStats,coins=Object.keys(stats.denominations);
  const element=document.createElement('div'),canvas=document.createElement('canvas');
  element.className='mc-purse-popup';element.hidden=true;element.setAttribute('role','group');
  const panelWidth=37,panelHeight=59,countColumn=12,buttons=[];
  canvas.width=panelWidth;canvas.height=panelHeight;canvas.setAttribute('aria-hidden','true');element.append(canvas);
  toggle.setAttribute('aria-expanded','false');
  function render() {
    const sheet=image('numismatic/purse_widget.png');
    if(element.hidden||!sheet||!glyphs.size)return;
    const counts=stats.purseCounts(inventory.kit);
    const extra=Math.max(0,...coins.map(coin=>textWidth(String(counts[coin]))-12));
    const panel={x:control.x-30-extra,y:control.y+15,width:panelWidth+extra,height:panelHeight};
    if(canvas.width!==panel.width||!element.style.width){
      canvas.width=panel.width;
      inventory.position(element,panel);
      for(const {button,x,y,width,height} of buttons){
        const left=x>=countColumn?x+extra:x,buttonWidth=x<countColumn?width+extra:width;
        Object.assign(button.style,{left:left/panel.width*100+'%',top:y/panelHeight*100+'%',
          width:buttonWidth/panel.width*100+'%',height:height/panelHeight*100+'%'});
      }
    }
    const ctx=canvas.getContext('2d');ctx.imageSmoothingEnabled=false;
    ctx.clearRect(0,0,canvas.width,canvas.height);
    function blit(u,v,x,y,width,height){
      if(extra&&x<countColumn){
        const left=countColumn-x,right=width-left-1;
        ctx.drawImage(sheet,u,v,left,height,x,y,left,height);
        ctx.drawImage(sheet,u+left,v,1,height,countColumn,y,extra+1,height);
        ctx.drawImage(sheet,u+left+1,v,right,height,countColumn+extra+1,y,right,height);
      }else{
        ctx.drawImage(sheet,u,v,width,height,x+(x>=countColumn?extra:0),y,width,height);
      }
    }
    blit(0,0,0,0,panelWidth,panelHeight);
    coins.forEach((coin,index)=>text(ctx,String(counts[coin]),5,12+index*12));
    for(const {button,x,y,width,height,u,v} of buttons){
      const sourceY=v+(button.matches(':hover,:focus-visible')?height:0);
      blit(u,sourceY,x,y,width,height);
    }
    element.setAttribute('aria-label','Purse balance. '+coins.map(coin=>counts[coin]+' '+coin).join(', '));
  }
  function addButton(label,x,y,width,height,u,v,press) {
    const button=document.createElement('button');button.type='button';button.className='mc-control';
    button.setAttribute('aria-label',label);
    button.addEventListener('click',press);
    for(const event of ['pointerenter','pointerleave','focus','blur'])button.addEventListener(event,render);
    buttons.push({button,x,y,width,height,u,v});element.append(button);
  }
  function close() {
    element.hidden=true;toggle.setAttribute('aria-expanded','false');
  }
  coins.forEach((coin,index)=>{
    for(const step of [1,-1]){
      addButton((step>0?'Add ':'Remove ')+coin+' '+(step>0?'to':'from')+' purse',18,10+index*12+(step<0?6:0),9,5,step>0?37:46,24,event=>{
        if(step<0&&!stats.purseCounts(inventory.kit)[coin])return;
        inventory.callbacks.onAdjustPurse?.(coin,BigInt(step*(event.shiftKey?10:1)));
      });
    }
  });
  addButton('Withdraw purse balance',3,46,24,8,37,0,()=>{
    const value=stats.purseBalance(inventory.kit);
    if(value>0n)inventory.callbacks.onWithdrawPurse?.(value);
  });
  toggle.addEventListener('click',()=>{
    if(!inventory.editable)return;hideTooltip();
    if(!element.hidden){close();return;}
    element.hidden=false;toggle.setAttribute('aria-expanded','true');render();
  });
  for(const node of [element,toggle])node.addEventListener('keydown',event=>{
    if(event.key!=='Escape'||element.hidden)return;
    event.stopPropagation();close();toggle.focus();hideTooltip();
  });
  return {element,refresh:render,close};
}

function drawHud(ctx,{kind,filled,slots},x,y){
  const rows=Math.ceil(slots/10),step=Math.max(3,10-Math.max(0,rows-2));
  for(let i=slots-1;i>=0;i--){
    const left=x+(kind==='hunger'?9-i%10:i%10)*8,top=y+(rows-1-Math.floor(i/10))*step,points=filled-2*i;
    ctx.drawImage(image('stats/'+kind+'_empty.png'),left,top,9,9);
    if(points>0)ctx.drawImage(image('stats/'+kind+'_'+(points===1?'half':'full')+'.png'),left,top,9,9);
  }
}
class StatPanel {
  constructor(host){
    this.element=document.createElement('div');this.element.className='mc-stats';this.element.hidden=true;this.element.setAttribute('role','group');this.element.setAttribute('aria-label','Starting stats');
    this.canvas=document.createElement('canvas');this.canvas.setAttribute('aria-hidden','true');this.element.append(this.canvas);host.append(this.element);this.buttons=new Map();this.scale=2;
    assets().then(()=>{if(this.destroyed)return;this.ready=true;if(this.kit)this.set(this.kit);},error=>{if(this.destroyed)return;this.element.hidden=false;this.element.textContent=error.message;});
  }
  set(kit){
    this.kit=kit;if(!this.ready)return;
    const stats=HeritageKitStats.preview(kit),key=JSON.stringify(stats);this.element.hidden=false;if(key===this.key)return;this.key=key;
    const n=HeritageKitStats.number,attribute=id=>T.plain(T.parse({translate:'attribute.name.'+id.replace('minecraft:',''),fallback:id}));
    const info=[];
    if(stats.effects?.length){
      info.push(T.parse('Starting effects',{color:T.colors.gold}),...stats.effects.map(effect=>{
        const duration=effect.duration===HeritageKitStats.infiniteEffectDuration?'∞':effect.duration/20+' s';
        return T.parse(T.effectName(effect.effect)+' '+T.effectLevel((effect.amplifier??0)+1)+' · '+duration);
      }));
    }
    info.push(...stats.bonuses.map(bonus=>attribute(bonus.attribute)+' '+(bonus.amount>=0?'+':'')+n(bonus.amount*((bonus.operation??'add_value')==='add_value'?1:100))+({add_value:'',add_multiplied_base:'% of base',add_multiplied_total:'% of total'}[bonus.operation??'add_value'])));
    if(stats.unknown.length)info.push('Mod equipment attributes need an in-game check: '+[...new Set(stats.unknown)].join(', '));
    const rows=[...(info.length?[{kind:'info',value:'',lines:info}]:[]),
      {kind:'armor',value:String(stats.armor),lines:[stats.armor+' armor points'],hud:{kind:'armor',filled:stats.armor,slots:10}},
      {kind:'health',value:n(stats.health),lines:[n(stats.health)+' / '+n(stats.maxHealth)+' health points'],hud:{kind:'health',filled:Math.ceil(stats.health),slots:Math.ceil(stats.maxHealth/2)}},
      {kind:'hunger',value:String(stats.hunger),lines:[stats.hunger+' / 20 hunger points'],hud:{kind:'hunger',filled:stats.hunger,slots:10}}];
    if(stats.mana){
      const {amount,capacity}=stats.mana,value=(amount===null?'?':n(amount))+' / '+n(capacity);
      rows.push({kind:'mana',value,lines:[value+' mana',...(amount===null?['Current mana is unchanged on arrival.']:[])]});
    }
    let x=0;
    for(const row of rows){row.x=x;row.width=9+(row.value?3+textWidth(row.value):0);x+=row.width+6;}
    this.width=x-6;this.canvas.width=this.width*2;this.canvas.height=18;const ctx=this.canvas.getContext('2d');ctx.scale(2,2);ctx.imageSmoothingEnabled=false;
    for(const row of rows){
      ctx.drawImage(image('stats/'+row.kind+'.png'),row.x,0,9,9);if(row.value)text(ctx,row.value,row.x+12,0,'#fff',true);
      let button=this.buttons.get(row.kind);
      if(!button){
        button=document.createElement('button');button.type='button';button.dataset.stat=row.kind;this.buttons.set(row.kind,button);this.element.append(button);
        const infoPosition=row.kind==='info'?()=>{
          const bounds=this.element.getBoundingClientRect();
          return {x:bounds.right,y:bounds.bottom+16*this.scale};
        }:undefined;
        bindTooltip(button,()=>button.stat.lines,null,()=>button.stat.hud,infoPosition);
      }
      button.stat=row;button.hidden=false;button.setAttribute('aria-label',row.lines.map(line=>Array.isArray(line)?T.plain(line):line).join('. '));button.style.left=row.x/this.width*100+'%';button.style.width=row.width/this.width*100+'%';
    }
    for(const [kind,button] of this.buttons)if(!rows.some(row=>row.kind===kind))button.hidden=true;
    this.resize(this.scale);this.element.hidden=false;
  }
  resize(scale){this.scale=scale;if(!this.width)return;this.element.style.width=this.width*scale+'px';this.element.style.height=9*scale+'px';}
  place(x,y,scale){if(!this.width)return;this.resize(scale);Object.assign(this.element.style,{position:'absolute',left:x-this.width*scale/2+'px',top:y+'px',margin:'0'});}
  destroy(){this.destroyed=true;this.element.remove();}
}

class Inventory {
  constructor(host,{editable=false,onSelect,onMove,onDrop,onClick,onCollect,onClone,getCursor,getWarnings,onControl,isSelecting,getSelection,onToggleSelection,onMovePreview,onMovePreviewEnd,onAdjustPurse,onWithdrawPurse,scaleWidth=0,scaleHeight=0,fillHost=false}={}) {
    this.host=host;this.callbacks={onSelect,onMove,onDrop,onClick,onCollect,onClone,getCursor,getWarnings,onControl,isSelecting,getSelection,onToggleSelection,onMovePreview,onMovePreviewEnd,onAdjustPurse,onWithdrawPurse};this.kit={items:[]};this.options={mode:'player'};this.selected=0;this.hover=null;this.aim={x:-12,y:0};this.scaleWidth=scaleWidth;this.scaleHeight=scaleHeight;this.fillHost=fillHost;this.editable=editable;this.ready=false;this.visible=true;this.dirty=true;this.bounds=null;
    this.frame=document.createElement('div');this.frame.className='mc-inventory';this.frame.dataset.editable=String(editable);this.frame.setAttribute('aria-busy','true');
    this.canvas=document.createElement('canvas');this.canvas.setAttribute('aria-hidden','true');this.background=document.createElement('canvas');
    this.slotControls=document.createElement('div');
    this.frame.append(this.canvas,this.slotControls);host.replaceChildren(this.frame);if(!fillHost){this.statPanel=new StatPanel(host);host.insertBefore(this.statPanel.element,this.frame);}this.buttons=new Map();this.controls=new Map();this.entries=new Map();this.stacks=new Map();
    const pendingIcons=new Set();
    this.iconFrame=0;
    this.requestIcon=data=>{
      if(pendingIcons.has(data))return;
      pendingIcons.add(data);
      data.loadIcon().then(sprite=>{
        pendingIcons.delete(data);
        if(!sprite||this.iconFrame||this.destroyed||!this.frame.isConnected)return;
        this.iconFrame=requestAnimationFrame(()=>{this.iconFrame=0;if(this.destroyed)return;this.dirty=true;this.draw();});
      });
    };
    this.set(this.kit);
    this.invalidate=()=>{this.bounds=null;hideTooltip();};
    this.refit=()=>{this.invalidate();this.fit();};
    this.pointer=event=>{
      if(this.options.controlledAim||!this.ready||!this.visible||document.hidden||reducedMotion.matches||!this.frame.isConnected)return;
      const r=this.bounds??=this.frame.getBoundingClientRect();if(!r.width)return;
      const scale=r.width/this.layout.width,x=Math.round(Math.max(-160,Math.min(160,(event.clientX-r.left)/scale-this.layout.inventoryX-this.layout.playerX))*2)/2,y=Math.round(Math.max(-160,Math.min(160,(event.clientY-r.top)/scale-this.layout.inventoryY-32))*2)/2;
      if(this.aim.x===x&&this.aim.y===y)return;this.aim={x,y};
      if(!this.frameRequest)this.frameRequest=requestAnimationFrame(()=>{this.frameRequest=0;if(this.frame.isConnected&&this.visible)this.draw();});
    };
    this.frame.addEventListener('wheel',event=>{
      if(this.options.passiveWheel||this.layout.mode==='player'||!this.layout.maxOffset||!event.deltaY)return;
      const r=this.frame.getBoundingClientRect(),x=(event.clientX-r.left)*this.layout.width/r.width;
      if(x>=this.layout.inventoryX)return;
      event.preventDefault();this.callbacks.onControl?.({kind:'page',value:Math.max(0,Math.min(this.layout.maxOffset,this.layout.offset+Math.sign(event.deltaY)))});
    },{passive:false});
    document.addEventListener('pointermove',this.pointer,{passive:true});document.addEventListener('scroll',this.invalidate,{passive:true,capture:true});window.addEventListener('resize',this.refit,{passive:true});
    this.resize=new ResizeObserver(()=>this.fit());this.resize.observe(this.host);
    this.visibility=new IntersectionObserver(entries=>{this.visible=entries[0].isIntersecting;if(this.visible){this.refit();this.draw();}});this.visibility.observe(this.frame);
    assets().then(()=>{if(this.destroyed||!this.frame.isConnected)return;this.ready=true;this.frame.setAttribute('aria-busy','false');this.labels();this.draw();}).catch(error=>{if(!this.destroyed)host.textContent='Inventory assets could not load: '+error.message;});
  }
  setRenderScale(scale) {
    const next=Math.max(1,Math.ceil(scale));
    if(this.renderScale===next)return;
    this.renderScale=next;this.fit();
  }
  fit() {
    let scale=1;
    if(this.fillHost){
      scale=this.renderScale??1;
      this.frame.style.width=this.frame.style.height='100%';
    }else{
      let ratio=devicePixelRatio||1;
      for(let node=this.host;node;node=node.parentElement)ratio*=Number.parseFloat(getComputedStyle(node).zoom)||1;
      const maximum=Number.parseFloat(getComputedStyle(this.host).maxHeight),available=this.editable&&Number.isFinite(maximum)?Math.min(this.host.clientWidth,maximum*Math.max(this.layout.width,this.scaleWidth)/Math.max(this.layout.height,this.scaleHeight)):this.host.clientWidth;
      scale=HeritagePlayer.guiScale(Math.max(this.layout.width,this.scaleWidth),available,ratio);
      this.frame.style.width=this.layout.width*scale/ratio+'px';this.frame.style.height=this.layout.height*scale/ratio+'px';
      this.host.style.overflowX=this.host.clientWidth<this.layout.width*scale/ratio?'auto':'';this.statPanel?.resize(scale/ratio);
    }
    const width=this.layout.width*scale,height=this.layout.height*scale;
    this.scale=scale;
    if(this.canvas.width!==width||this.canvas.height!==height){
      this.canvas.width=this.background.width=width;this.canvas.height=this.background.height=height;this.scale=scale;this.dirty=true;this.bounds=null;this.draw();
    }
  }
  position(node,position) {
    node.style.left=position.x/this.layout.width*100+'%';node.style.top=position.y/this.layout.height*100+'%';node.style.width=position.width/this.layout.width*100+'%';node.style.height=position.height/this.layout.height*100+'%';
  }
  buildSlots() {
    const focused=this.frame.contains(document.activeElement)?document.activeElement.dataset.slot:null;
    for(const button of this.buttons.values())button.remove();this.buttons.clear();
    for(const position of this.layout.slots) {
      const value=position.id,button=document.createElement('button');button.type='button';button.className='mc-slot';button.dataset.slot=String(value);
      this.position(button,{x:position.x-1,y:position.y-1,width:18,height:18});
      button.addEventListener('click',event=>{if(this.editable&&this.callbacks.isSelecting?.(event)){this.callbacks.onToggleSelection?.(value,event);return;}if(!this.editable||event.altKey||!this.entry(value)&&!this.callbacks.getCursor?.()){this.select(value);this.callbacks.onSelect?.(value,event);}else if(!event.detail)this.callbacks.onClick?.(value,event);});
      button.addEventListener('keydown',event=>{
        if(!event.key.startsWith('Arrow'))return;
        event.preventDefault();const next=HeritageEquipment.neighbor(this.layout,value,event.key);this.select(next,true);this.callbacks.onSelect?.(next);
      });
      button.addEventListener('pointerenter',()=>{this.hover=value;this.draw();});button.addEventListener('pointerleave',()=>{this.hover=null;this.draw();});
      bindTooltip(button,()=>{
        const entry=this.entry(value);if(!entry)return [HeritageEquipment.name(value)];
        const warnings=this.callbacks.getWarnings?.(entry)??[];
        return [...T.tooltip(entry.item,HeritageEquipment.name(value)),...warnings.map(message=>T.parse(message,{color:T.colors.yellow}))];
      });
      if(this.editable) {
        button.addEventListener('contextmenu',event=>event.preventDefault());
        button.addEventListener('dblclick',event=>{if(!event.altKey&&!this.callbacks.isSelecting?.(event))this.callbacks.onCollect?.(value);});
        button.addEventListener('auxclick',event=>{if(event.button===1)event.preventDefault();});
        button.addEventListener('pointerdown',event=>{
          if(event.altKey||this.callbacks.isSelecting?.(event))return;
          if(event.button===1){event.preventDefault();this.callbacks.onClone?.(value);return;}
          const stack=this.callbacks.getCursor?.()??this.entry(value)?.item;if(!stack)return;
          const payload={item:{...stack,count:event.button===2&&!this.callbacks.getCursor?.()?Math.ceil((stack.count??1)/2):stack.count??1}};
          this.cancelDrag=dragStart(event,payload,(destination,gesture)=>this.callbacks.onMove?.(value,destination,gesture),{
            buttons:[0,2],onTap:up=>this.callbacks.onClick?.(value,{button:event.button===2?1:0,shiftKey:up.shiftKey}),
            onPreview:gesture=>{const state=this.callbacks.onMovePreview?.(value,gesture);if(state)this.preview(state.document);return state;},
            onPreviewEnd:()=>{this.preview(null);this.callbacks.onMovePreviewEnd?.();}
          });
        });
      }
      this.slotControls.append(button);this.buttons.set(value,button);
    }
    for(const control of this.layout.controls) {
      let node=this.controls.get(control.key);
      if(!node) {
        node=document.createElement(control.kind==='scroll'?'input':'button');node.className='mc-control';node.dataset.control=control.key;
        if(control.kind==='scroll') {
          node.type='range';node.min=0;node.step=1;
          node.addEventListener('input',()=>this.callbacks.onControl?.({...this.layout.controls.find(item=>item.key===control.key),value:Number(node.value)}));
        }else{
          node.type='button';
          if(control.kind==='purse')this.pursePopup=createPursePopup(this,node,control);
          else node.addEventListener('click',()=>this.callbacks.onControl?.(this.layout.controls.find(item=>item.key===control.key)));
          node.addEventListener('pointerenter',()=>{this.hoverControl=control.key;this.draw();});node.addEventListener('pointerleave',()=>{this.hoverControl=null;this.draw();});
        }
        if(control.kind==='purse')bindTooltip(node,[T.parse(control.label,{color:purseTitleColor})],()=>this.options.purse);
        else bindTooltip(node,()=>[this.layout.controls.find(item=>item.key===control.key)?.label||'Equipment control']);
        (control.kind==='purse'?this.frame:this.slotControls).append(node);
        if(control.kind==='purse')this.frame.append(this.pursePopup.element);
        this.controls.set(control.key,node);
      }
      this.position(node,control);node.setAttribute('aria-label',control.label);node.disabled=control.disabled??false;
      if(control.kind==='scroll'){node.max=control.max;node.value=control.value;node.classList.add('mc-native-scroll');}
    }
    for(const [key,node] of this.controls)if(!this.layout.controls.some(control=>control.key===key)){
      node.remove();this.controls.delete(key);
      if(key==='purse'){this.pursePopup.element.remove();this.pursePopup=null;}
    }
    if(focused!==null){const value=/^\d+$/.test(focused)?Number(focused):focused;this.buttons.get(value)?.focus({preventScroll:true});}
  }
  entry(value){return (this.previewEntries??this.entries).get(value);}
  labels() {
    for(const [value,button] of this.buttons){
      const entry=this.entry(value),warnings=entry?this.callbacks.getWarnings?.(entry)??[]:[];
      button.setAttribute('aria-label',HeritageEquipment.name(value)+(entry?': '+T.name(entry.item)+', '+(entry.item.count??1):': empty')+(warnings.length?'. '+warnings.join(' '):''));
      const marker=button.querySelector('.mc-validation-warning');
      if(warnings.length&&!marker){
        const icon=document.createElement('img');icon.src=new URL('warning.png',assetBase).href;icon.alt='';icon.draggable=false;icon.className='mc-validation-warning';button.append(icon);
      }else if(!warnings.length)marker?.remove();
    }
  }
  preview(kit,interactive=true) {
    if(!kit&&!this.previewKit)return;
    this.previewKit=kit;this.previewEntries=kit?new Map((kit.items??[]).map(entry=>[HeritageEquipment.id(entry),entry])):null;
    this.dirty=true;if(interactive)this.labels();this.draw();
  }
  select(value,focus=false) {
    if(!HeritageEquipment.valid(value))return;
    this.selected=value;
    const selection=this.callbacks.getSelection?.(),multiple=selection?.size||this.callbacks.isSelecting?.({});
    for(const [slot,button] of this.buttons){button.tabIndex=slot===value?0:-1;button.setAttribute('aria-pressed',String(this.editable&&(multiple?selection?.has(slot):slot===value)));}
    if(!this.buttons.has(value))this.buttons.values().next().value?.setAttribute('tabindex','0');
    if(focus)this.buttons.get(value)?.focus({preventScroll:true});this.draw();
  }
  set(kit,options=this.sourceOptions??this.options) {
    this.cancelDrag?.();
    this.sourceOptions=options;this.options={...options,purse:options.purse??HeritageKitStats.pursePreview(kit)};options=this.options;this.kit=kit.enabled===false?{items:[]}:kit;
    this.entries=new Map((this.kit.items||[]).map(entry=>[HeritageEquipment.id(entry),entry]));
    this.stacks=new Map((this.kit.items||[]).filter(entry=>(entry.inventory??'player')==='player').map(entry=>[entry.index,entry.item]));
    const layout=HeritageEquipment.layout(this.kit,options),layoutKey=JSON.stringify(layout);
    if(layoutKey!==this.layoutKey) {
      this.layout=layout;this.layoutKey=layoutKey;this.dirty=true;this.bounds=null;this.hover=this.hoverControl=null;hideTooltip();
      this.fit();this.buildSlots();
    }
    this.pursePopup?.refresh();
    const key=JSON.stringify([this.kit.items,this.kit.selected_slot,this.options.hideCrafting===true]);if(key!==this.contentKey){this.dirty=true;this.contentKey=key;}
    this.labels();
    this.select(this.selected);
  }
  destroy() {
    this.destroyed=true;if(this.iconFrame)cancelAnimationFrame(this.iconFrame);
    this.cancelDrag?.();this.statPanel?.destroy();
    document.removeEventListener('pointermove',this.pointer);document.removeEventListener('scroll',this.invalidate,true);window.removeEventListener('resize',this.refit);
    this.resize.disconnect();this.visibility.disconnect();if(this.frameRequest)cancelAnimationFrame(this.frameRequest);hideTooltip();
  }
  blit(ctx,part) {
    const img=image(part.file);if(!part.nine){ctx.drawImage(img,part.sx,part.sy,part.sw,part.sh,part.x,part.y,part.width,part.height);return;}
    const border=HeritageEquipmentData.assets[part.file].metadata.gui.scaling.border;
    const bx=Math.min(border,Math.floor(part.width/2)),by=Math.min(border,Math.floor(part.height/2));
    const sourceX=[0,bx,img.width-bx,img.width],sourceY=[0,by,img.height-by,img.height],targetX=[part.x,part.x+bx,part.x+part.width-bx,part.x+part.width],targetY=[part.y,part.y+by,part.y+part.height-by,part.y+part.height];
    for(let row=0;row<3;row++)for(let col=0;col<3;col++){
      const sw=sourceX[col+1]-sourceX[col],sh=sourceY[row+1]-sourceY[row];
      if(!sw||!sh)continue;
      for(let y=targetY[row];y<targetY[row+1];y+=sh)for(let x=targetX[col];x<targetX[col+1];x+=sw){
        const width=Math.min(sw,targetX[col+1]-x),height=Math.min(sh,targetY[row+1]-y);
        ctx.drawImage(img,sourceX[col],sourceY[row],width,height,x,y,width,height);
      }
    }
  }
  renderBase(hiddenStackSlot) {
    const {width,height,inventoryX,inventoryY,mode}=this.layout,ctx=this.background.getContext('2d');ctx.setTransform(this.scale,0,0,this.scale,0,0);ctx.imageSmoothingEnabled=false;ctx.clearRect(0,0,width,height);
    for(const part of this.layout.blits)this.blit(ctx,part);
    if((this.options.hideCrafting||mode===K.cosmeticArmorInventory)&&mode!=='accessories'){ctx.fillStyle='#c6c6c6';ctx.fillRect(inventoryX+95,inventoryY+4,78,74);}
    else if(mode!=='accessories')text(ctx,'Crafting',inventoryX+97,inventoryY+6,'#404040');
    for(const position of this.layout.slots) {
      if(position.inventory===K.cosmeticArmorInventory)ctx.drawImage(image('inventory.png'),7,7,18,18,position.x-1,position.y-1,18,18);
      const entry=this.entry(position.id);
      if(entry){
        if(position.id!==hiddenStackSlot)item(ctx,entry.item,position.x,position.y,this.requestIcon);
      }else if(position.inventory==='player'&&position.index>=36){const name=({36:'boots',37:'leggings',38:'chestplate',39:'helmet',40:'shield'})[position.index];ctx.drawImage(image('empty_armor_slot_'+name+'.png'),position.x,position.y,16,16);}
      else if(position.icon)ctx.drawImage(image(position.icon),position.x,position.y,16,16);
      else if(position.inventory!=='player')text(ctx,'?',position.x+Math.floor((17-textWidth('?'))/2),position.y+4,'#555555');
      if(this.editable&&position.inventory==='player'&&position.index===(this.kit.selected_slot??0)){ctx.fillStyle='#ffaa00';ctx.fillRect(position.x,position.y+15,16,1);}
    }
    this.dirty=false;this.renderedHiddenStackSlot=hiddenStackSlot;
  }
  draw(hiddenStackSlot=null) {
    if(this.destroyed||!this.ready||!this.visible)return;
    if(this.statPanel){if(this.options.showStats===false)this.statPanel.element.hidden=true;else this.statPanel.set(this.previewKit??this.kit);}
    const {width,height,inventoryX,inventoryY,playerX}=this.layout,ctx=this.canvas.getContext('2d');ctx.setTransform(this.scale,0,0,this.scale,0,0);ctx.imageSmoothingEnabled=false;ctx.clearRect(0,0,width,height);
    if(this.options.modelOnly){
      const scale=Math.max(1,Math.floor(height/2))/16;
      player(ctx,this.previewKit??this.kit,this.aim,width/2,height/2+scale,scale);
      return;
    }
    if(this.dirty||this.renderedHiddenStackSlot!==hiddenStackSlot)this.renderBase(hiddenStackSlot);
    ctx.drawImage(this.background,0,0,width,height);
    const purseCoins=this.previewKit?HeritageKitStats.pursePreview(this.previewKit):this.options.purse;
    const purse=this.layout.mode==='player'&&purseCoins?.length?{x:inventoryX+160,y:inventoryY+5,width:11,height:13,key:'purse'}:null;
    if(purse){
      const {x,y,width,height}=purse,hovered=this.hoverControl===purse.key;
      ctx.drawImage(image('numismatic/purse_widget.png'),62,hovered?height:0,width,height,x,y,width,height);
    }
    ctx.save();ctx.beginPath();ctx.rect(inventoryX+26,inventoryY+8,this.layout.mode==='accessories'?124:49,70);ctx.clip();ctx.translate(inventoryX+playerX-51,inventoryY);player(ctx,this.previewKit??this.kit,this.aim);ctx.restore();
    const hovered=this.layout.slots.find(slot=>slot.id===this.hover),selected=this.layout.slots.find(slot=>slot.id===this.selected);
    if(hovered){ctx.fillStyle='#ffffff80';ctx.fillRect(hovered.x,hovered.y,16,16);}
    const selection=this.callbacks.getSelection?.();
    if(this.editable&&selection?.size)for(const position of this.layout.slots)if(selection.has(position.id)){ctx.fillStyle='#e4c17a45';ctx.fillRect(position.x,position.y,16,16);ctx.strokeStyle='#e4c17a';ctx.lineWidth=1;ctx.strokeRect(position.x-.5,position.y-.5,17,17);}
    if(this.editable&&selected&&!selection?.size){ctx.strokeStyle='#fff';ctx.lineWidth=1;ctx.strokeRect(selected.x-.5,selected.y-.5,17,17);}
    const control=this.layout.controls.find(item=>item.key===this.hoverControl);
    if(control?.kind==='cosmetics'){
      if(this.layout.mode==='curios')ctx.drawImage(image('curios/gui/curios/cosmetic_'+(this.options.cosmetics?'on':'off')+'_highlighted.png'),control.x,control.y,control.width,control.height);
      else if(this.layout.mode==='accessories')this.blit(ctx,{file:'widget/button_highlighted.png',x:control.x,y:control.y,width:control.width,height:control.height,nine:true});
    }
  }
}
window.addEventListener('heritage:viewport-change',hideTooltip);
window.addEventListener('blur',hideTooltip);
document.addEventListener('visibilitychange',hideTooltip);
document.addEventListener('pointerdown',hideTooltip);
document.addEventListener('keydown',event=>{if(event.key==='Escape')hideTooltip();});
globalThis.HeritageInventory={Inventory,StatPanel,item,icon,assets,bindTooltip,hideTooltip,dragStart,setCursor,setupTooltips};
})();

(() => {
'use strict';
const normalize=id=>id.includes(':')?id:'minecraft:'+id;
const defaultImage='pack/assets/default.png';
const sourceImage=id=>/^kingdomsheritage:textures\/gui\/locations\/(default|random|plains|village)\.png$/.test(id??'')
  ?'pack/assets/'+id.split('/').at(-1):id?'pack/assets/card_fallback.png':defaultImage;

function mount(host,config){
  const list=host.querySelector('#spawn-group-list'),add=host.querySelector('#add-spawn-group'),status=host.querySelector('#spawn-group-status');
  const uploadRequests=new WeakMap();
  let drag=null,activeUpload=null;
  const groups=()=>config.state().selectionMetadata?.spawn_groups??[];
  function node(tag,text,className){
    const element=document.createElement(tag);
    if(text)element.textContent=text;
    if(className)element.className=className;
    return element;
  }
  function button(text,label,action,disabled=false){
    const element=node('button',text,'quiet');
    element.type='button';element.setAttribute('aria-label',label);element.title=label;element.disabled=disabled;
    element.addEventListener('click',action);
    return element;
  }
  function apply(label,focus){
    config.changed(label);
    render();
    if(focus)list.querySelector(focus)?.focus({preventScroll:true});
  }
  function moveGroup(from,to){
    const entries=groups();
    if(from===to||!entries[from]||to<0||to>=entries.length)return;
    entries.splice(to,0,...entries.splice(from,1));
    apply('Reorder spawn groups','[data-group-index="'+to+'"] input');
  }
  function moveLocation(id,index,before){
    if(id===before)return;
    const entries=groups();
    for(const group of entries)group.locations=(group.locations??[]).filter(location=>normalize(location)!==id);
    if(index>=0){
      const members=entries[index].locations,position=before?members.findIndex(location=>normalize(location)===before):-1;
      if(position<0)members.push(id);else members.splice(position,0,id);
    }
    apply('Organize spawn groups','[data-group-member="'+CSS.escape(id)+'"] select');
  }
  function removeUnusedImage(id){
    const pictures=config.state().groupPictures;
    if(pictures&&Object.hasOwn(pictures,id)&&!groups().some(group=>group.image===id))delete pictures[id];
  }
  async function upload(group,file){
    const pack=config.state();
    if(!file)return;
    const request={image:group.image};
    uploadRequests.set(group,request);activeUpload=request;
    status.textContent='Preparing image...';
    let url,failure='';
    try{
      if(!/\.(png|jpe?g|webp)$/i.test(file.name)||file.size>10*1024*1024)throw new Error('Choose a PNG, JPEG or WebP under 10 MB.');
      url=URL.createObjectURL(file);
      const image=new Image();image.src=url;await image.decode();
      const picture={name:file.name,...await HeritagePictureEditor.prepare(image,{file})};
      HeritagePack.pictureBytes(picture);
      if(config.state()!==pack||!groups().includes(group)||uploadRequests.get(group)!==request||group.image!==request.image)return;
      const previous=group.image;
      group.image=pack.namespace+':textures/gui/groups/'+crypto.randomUUID()+'.png';
      (pack.groupPictures??={})[group.image]=picture;
      removeUnusedImage(previous);
      apply('Change group picture');
    }catch(error){failure='Could not prepare group picture. '+error.message;}
    finally{
      if(url)URL.revokeObjectURL(url);
      if(uploadRequests.get(group)===request)uploadRequests.delete(group);
      if(activeUpload===request){status.textContent=failure;activeUpload=null;}
    }
  }
  function field(label,value,change){
    const wrap=node('label',label,'stack'),input=node('input');
    input.type='text';input.value=value??'';
    input.addEventListener('change',()=>change(input.value.trim(),input));
    wrap.append(input);
    return [wrap,input];
  }
  function locationRow(location,index,visible,row){
    const item=node('li',null,'group-member');
    item.dataset.groupMember=location.id;item.draggable=true;
    const title=node('span',location.title),assign=node('select');
    title.title=location.id;assign.setAttribute('aria-label','Move '+location.title+' to group');
    const prompt=new Option('Move to group','',true,true);
    prompt.disabled=true;
    assign.add(prompt);
    if(index>=0)assign.add(new Option('Ungrouped','-1'));
    for(const [destination,entry] of groups().entries()){
      if(destination!==index)assign.add(new Option(entry.title||entry.title_key||'Untitled group',String(destination)));
    }
    assign.disabled=assign.options.length===1;
    assign.addEventListener('change',()=>{
      if(assign.value!=='')moveLocation(location.id,Number(assign.value));
    });
    item.append(title,assign);
    if(index>=0){
      item.append(button('\u2191','Move '+location.title+' up',()=>moveLocation(location.id,index,visible[row-1].id),row===0),
        button('\u2193','Move '+location.title+' down',()=>moveLocation(location.id,index,visible[row+2]?.id),row===visible.length-1));
    }
    return item;
  }
  function render(){
    const locations=config.locations(),entries=groups(),byId=new Map(locations.map(location=>[location.id,location])),assigned=new Set();
    host.dataset.groupLayout=config.state().selectionMetadata?.group_card_layout??'row';
    add.disabled=entries.length>=50;
    const panels=entries.map((group,index)=>{
      const panel=node('section',null,'spawn-group'),heading=node('div',null,'spawn-group-head');
      panel.dataset.groupIndex=String(index);
      const picture=node('img',null,'spawn-group-cover');picture.alt='';picture.draggable=false;
      const showPicture=()=>{picture.src=HeritagePack.groupPicture(config.state(),group.image)||sourceImage(group.image);};
      showPicture();
      const [title,titleInput]=field('Group name',group.title??group.title_key,value=>{
        group.title=value;
        for(const option of list.querySelectorAll('.group-member select option[value="'+index+'"]'))option.textContent=value||'Untitled group';
        config.changed('Rename group');
      });
      titleInput.maxLength=120;
      const [image]=field('Image resource ID',group.image,value=>{
        const previous=group.image;
        if(value)group.image=value;else delete group.image;
        removeUnusedImage(previous);showPicture();config.changed('Change group picture');
      });
      const uploadLabel=node('label','Upload image','file-button'),file=node('input',null,'sr-only');
      file.type='file';file.accept='image/png,image/jpeg,image/webp';file.addEventListener('change',()=>upload(group,file.files[0]));uploadLabel.append(file);
      const moves=node('div',null,'spawn-group-actions'),handle=node('span','\u2195','group-drag-handle');
      handle.draggable=true;handle.dataset.groupDrag=String(index);handle.title='Drag to reorder group';
      const up=button('\u2191','Move group up',()=>moveGroup(index,index-1),index===0);
      moves.append(handle,up,button('\u2193','Move group down',()=>moveGroup(index,index+1),index===entries.length-1),
        button('Remove','Remove group',()=>{
          entries.splice(index,1);removeUnusedImage(group.image);apply('Remove spawn group');add.focus();
        }));
      const fields=node('div',null,'spawn-group-fields');fields.append(title,image,uploadLabel);
      heading.append(picture,fields,moves);panel.append(heading);
      const members=node('ul',null,'group-members');
      const visible=(group.locations??[]).map(normalize).flatMap(id=>{assigned.add(id);return byId.has(id)?[byId.get(id)]:[];});
      members.append(...visible.map((location,row)=>locationRow(location,index,visible,row)));
      if(!visible.length)members.append(node('li','Drag locations here.','hint group-empty'));
      panel.append(members);return panel;
    });
    const ungrouped=node('section',null,'spawn-group');ungrouped.dataset.groupIndex='-1';
    const outside=node('ul',null,'group-members'),remaining=locations.filter(location=>!assigned.has(location.id));
    outside.append(...remaining.map(location=>locationRow(location,-1)));
    if(!remaining.length)outside.append(node('li','All locations are grouped.','hint group-empty'));
    ungrouped.append(node('h3','Ungrouped locations'),outside);
    list.replaceChildren(...panels,ungrouped);
  }
  add.addEventListener('click',()=>{
    if(groups().length>=50)return;
    const state=config.state(),selection=state.selectionMetadata??(state.selectionMetadata=HeritagePack.selectionDocument(state));
    const entries=selection.spawn_groups??(selection.spawn_groups=[]);
    entries.push({title:'Group '+(entries.length+1),locations:[]});
    apply('Add spawn group','[data-group-index="'+(entries.length-1)+'"] input');
  });
  function clear(){
    for(const element of list.querySelectorAll('.group-drop,.group-drop-before,.group-drop-after'))
      element.classList.remove('group-drop','group-drop-before','group-drop-after');
  }
  function target(event){
    if(!drag)return null;
    const panel=event.target.closest('[data-group-index]');
    if(!panel)return null;
    const index=Number(panel.dataset.groupIndex);
    if(drag.type==='group')return index>=0?{panel,index}:null;
    const row=event.target.closest('[data-group-member]');
    if(index<0||!row)return {panel,index};
    const box=row.getBoundingClientRect();
    const after=event.clientY>=box.top+box.height/2;
    return {panel,index,row,after,before:(after?row.nextElementSibling:row)?.dataset.groupMember};
  }
  list.addEventListener('dragstart',event=>{
    const group=event.target.closest('[data-group-drag]'),member=event.target.closest('[data-group-member]');
    if(!group&&!member)return;
    drag=group?{type:'group',index:Number(group.dataset.groupDrag)}:{type:'location',id:member.dataset.groupMember};
    event.dataTransfer.setData('text/plain',drag.id??String(drag.index));event.dataTransfer.effectAllowed='move';
  });
  list.addEventListener('dragover',event=>{
    const drop=target(event);clear();if(!drop)return;
    event.preventDefault();event.dataTransfer.dropEffect='move';
    (drop.row??drop.panel).classList.add(drop.row?(drop.after?'group-drop-after':'group-drop-before'):'group-drop');
  });
  list.addEventListener('drop',event=>{
    const drop=target(event),source=drag;clear();drag=null;if(!drop)return;
    event.preventDefault();
    if(source.type==='group')moveGroup(source.index,drop.index);
    else moveLocation(source.id,drop.index,drop.before);
  });
  list.addEventListener('dragleave',event=>{if(!list.contains(event.relatedTarget))clear();});
  list.addEventListener('dragend',()=>{drag=null;clear();});
  return {render};
}
globalThis.HeritageGroups={mount};
})();

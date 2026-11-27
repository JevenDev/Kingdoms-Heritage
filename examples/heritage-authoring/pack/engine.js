(() => {
'use strict';
const registry=typeof module!=='undefined'?require('./locations.js'):HeritageLocations;
const preview=typeof module!=='undefined'?require('../editor/engine.js'):HeritagePreview;
const scenes=typeof module!=='undefined'?require('../editor/scenes.js'):HeritageScenes;
const fieldError=(field,message)=>Object.assign(new Error(message),{field});
const labels={min_party_size:'Minimum party size',max_party_size:'Maximum party size',search_radius:'Search distance',random_radius:'Random spawn distance',order:'Position in the menu',title:'Location name'};
const object=value=>value!==null&&typeof value==='object'&&!Array.isArray(value);
const copy=value=>JSON.parse(JSON.stringify(value));
const validatedIntroDocuments=new WeakMap();
const resourceId=value=>value.includes(':')?value:'minecraft:'+value;
const types=['default','random','biome','structure','fixed','pool'];
const bundledSpawns=['default','random','plains','village'];
function bundledLocationIds(state){
  if(!state.keepLocations)return [];
  const custom=new Set(state.locations.map(entry=>state.namespace+':'+entry.path));
  return bundledSpawns.map(name=>'kingdomsheritage:'+name).filter(id=>!custom.has(id)&&state.bundledLocations?.[id]?.enabled!==false);
}
const selectionPath='data/kingdomsheritage/heritage/selection.json';
const bundledKitPath=resource=>'data/'+resource.replace(':','/heritage/kits/')+'.json';
let stockKits=[];
function setBundledKits(entries){
  stockKits=entries.map(({id:resource,...document})=>({
    id:resource==='kingdomsheritage:default'?'bundled-empty':resource,
    resource,name:document.title,document
  }));
}
if(typeof module!=='undefined')setBundledKits(require('./assets/defaults.json').kits);
function bundledKitDocument(state,entry){
  return state.bundledKits?.[entry.resource]??(entry.id==='bundled-empty'?state.bundledKit:undefined)??entry.document;
}
function bundledKits(state){
  if(!state.keepKits)return [];
  const custom=new Set((state.kits??[]).filter(kit=>kit.included).map(kit=>state.namespace+':'+kit.path));
  return stockKits.flatMap(entry=>{
    const document=bundledKitDocument(state,entry);
    return document.enabled===false||custom.has(entry.resource)?[]:[{...entry,name:document.title??entry.name,document}];
  });
}
function bundledKitFiles(state,ranks){
  if(!state.keepKits)return [];
  return stockKits.flatMap(entry=>{
    const document=bundledKitDocument(state,entry);
    const rank=state.kitOrder?ranks.get(entry.id):undefined;
    if(document===entry.document&&rank===undefined)return [];
    return [{path:bundledKitPath(entry.resource),document:rank===undefined?document:{...document,order:rank}}];
  });
}
const kitPreview=state=>state.kitPreview===undefined?state.selectionMetadata?.kit_preview:state.kitPreview;
function selectionDocument(state){
  const document={...copy(state.selectionMetadata??{intro_scene:scenes.defaultSceneId}),gui_scale:state.guiScale===undefined?0:state.guiScale};
  const mode=kitPreview(state);
  if(mode!==undefined)document.kit_preview=mode;
  return document;
}
const emptyKit={id:'builtin-empty',name:'Empty-handed',document:{title:'Empty-handed',description:'Begin with an empty inventory.',items:[]},error:'',warnings:[]};
const numericFields=['max_uses','min_party_size','max_party_size','x','y','z','order','search_radius','random_radius'];
const fields=['max_uses','min_party_size','max_party_size','fallback_only','title','subtitle','description','outline','title_key','subtitle_key','description_key','type','dimension','target','piece','x','y','z','order','search_radius','random_radius','image'];
const destinationFields=['type','dimension','target','piece','x','y','z','search_radius','random_radius','intro'];
const slug=value=>String(value).toLowerCase().replace(/[^a-z0-9_-]+/g,'_').replace(/^_+|_+$/g,'')||'untitled';
function fileId(value,label) {
  if(typeof value!=='string'||!value||!/^[a-z0-9/._-]+$/.test(value)||value.split('/').some(part=>!part||/^\.+$/.test(part)))throw fieldError('path',label+' must use lowercase letters, numbers, _, - or /, without empty or dot-only path segments.');
  return value;
}
function resource(value,label,tags=false) {
  if(typeof value!=='string'||!new RegExp('^'+(tags?'#?':'')+'(?:[a-z0-9_.-]+:)?[a-z0-9/._-]+$').test(value))throw new Error(label+' must be a resource ID'+(tags?' or #tag':'')+'.');
  return value;
}
const usesPicture=entry=>entry.imageMode!=='manual'&&entry.picture!==undefined;
const pictureId=(namespace,path)=>namespace+':textures/gui/locations/'+path+'.png';
const decodedPictures=new WeakMap();
function pictureBytes(picture) {
  const cached=object(picture)?decodedPictures.get(picture):null;
  if(cached&&cached.name===picture.name&&cached.data===picture.data&&cached.keepResolution===picture.keepResolution)return cached.bytes.slice();
  if(!object(picture)||typeof picture.name!=='string'||typeof picture.data!=='string'||picture.keepResolution!==undefined&&typeof picture.keepResolution!=='boolean'||picture.data.length>(picture.keepResolution===true?24*1024*1024:150000)||(picture.data.length-22)%4!==0||!/^data:image\/png;base64,[A-Za-z0-9+/]+={0,2}$/.test(picture.data))throw fieldError('image','This saved picture is invalid. Choose the image again.');
  const decoded=atob(picture.data.slice(22)),bytes=new Uint8Array(decoded.length);
  for(let index=0;index<decoded.length;index++)bytes[index]=decoded.charCodeAt(index);
  const signature=[137,80,78,71,13,10,26,10,0,0,0,13,73,72,68,82],end=[0,0,0,0,73,69,78,68,174,66,96,130];
  if(bytes.length<57||signature.some((byte,index)=>bytes[index]!==byte)||end.some((byte,index)=>bytes[bytes.length-end.length+index]!==byte))throw fieldError('image','This saved picture is not a PNG. Choose the image again.');
  const view=new DataView(bytes.buffer);
  const width=view.getUint32(16),height=view.getUint32(20);
  if(picture.keepResolution===true){if(width<1||height<1||width>8192||height>8192||width*height>16777216||Math.abs(width*3-height*2)>3)throw fieldError('image','This saved picture must fit the card ratio and stay within 8192 pixels per side and 16 megapixels. Choose the image again.');}
  else if(width!==128||height!==192)throw fieldError('image','This saved picture must be 128 × 192 pixels. Choose the image again.');
  decodedPictures.set(picture,{name:picture.name,data:picture.data,keepResolution:picture.keepResolution,bytes});
  return bytes.slice();
}
function integer(value,min,max,label) {
  if(!Number.isInteger(value)||value<min||value>max)throw new Error(label+' must be a whole number from '+min+' to '+max+'.');
}
function drafts(raw,kind,validators) {
  if(!raw)return {entries:[],error:''};
  let saved;
  try{saved=typeof raw==='string'?JSON.parse(raw):raw;}catch(error){return {entries:[],error:'Saved '+kind+' could not be read: '+error.message};}
  const collection=kind==='kits'?'kits':'intros';
  const entries=saved?.version===2&&Array.isArray(saved[collection])?saved[collection]:typeof saved?.source==='string'?[{id:'legacy',state:saved}]:null;
  if(!entries)return {entries:[],error:'Saved '+kind+' use an unsupported format. Open the editor to save them again.'};
  const ids=new Set(),result=[],intros=new Map();
  for(const entry of entries) {
    if(!entry||typeof entry.id!=='string'||ids.has(entry.id)||!object(entry.state))return {entries:result,error:'Saved '+kind+' contain an invalid or duplicate draft.'};
    ids.add(entry.id);
    const state=entry.state,previous=state.document;
    const draft={id:entry.id,name:kind==='kits'?(previous?.title||previous?.title_key||'Untitled kit'):(state.name||previous?.title||'Untitled intro'),document:previous?copy(kind==='kits'?previous:previous.intro??previous):null,source:state.source,error:'',issue:null,warnings:[]};
    try {
      if(typeof state.source!=='string')throw new Error('This draft has no saved JSON.');
      const rawDocument=JSON.parse(state.source);draft.document=kind==='kits'?rawDocument:rawDocument?.intro??rawDocument;
      if(kind==='kits') {
        const parsed=validators.kit(state.source);draft.document=parsed.document;draft.warnings=parsed.warnings;
        if(state.error&&!state.error.validation&&state.error.target!=='kit-json')throw Object.assign(new Error(state.error.message||'Fix the draft error in the kit creator.'),{path:state.error.path});
        if(state.drafts?.length)throw new Error('Apply or revert pending item edits in the kit creator.');
        if(state.cursor)throw new Error('Place or return the held item in the kit creator.');
        if(parsed.document.enabled===false)throw new Error('This kit is disabled. Enable it in the kit creator.');
        draft.name=parsed.document.title||parsed.document.title_key||draft.name;
      } else {
        if(!intros.has(state.source)){const {document,wrapped}=validators.intro(state.source);intros.set(state.source,{document,wrapped});}
        const parsed=intros.get(state.source);draft.document=copy(parsed.wrapped?parsed.document.intro:parsed.document);
        if(validators.intro===preview.readJson)validatedIntroDocuments.set(draft.document,JSON.stringify({intro:draft.document}));
        if(parsed.wrapped&&parsed.document.type)draft.spawn=copy(parsed.document);
        const asset=scenes.sceneAsset(state.animationAsset,draft.document.scene);
        if(asset)draft.animationAsset=asset;
        if(state.validation?.error&&!state.validation.fromJson)throw new Error(state.validation.error.message||'Fix the draft error in the intro editor.');
      }
    } catch(error) {draft.error=error.message;draft.issue={path:error.path,field:error.field};}
    result.push(draft);
  }
  return {entries:result,error:''};
}
function location(id,index=1) {
  return {id,path:'location_'+index,fields:{title:'Location '+index,description:'',type:'default',dimension:'minecraft:overworld',order:String(index-1)},document:{},destinations:[],intro:'',kitMode:'all',kits:[]};
}
function importSpawn(entry,draft) {
  const result=copy(entry),spawn=copy(draft.spawn);
  if(!spawn)throw new Error('This intro was not saved as a full starting location.');
  result.document=spawn;
  result.fields=Object.fromEntries(fields.filter(key=>Object.hasOwn(spawn,key)).map(key=>[key,spawn[key]]));
  result.destinations=copy(spawn.pool??[]);
  return result;
}
function settings(values,allowed,strict=true) {
  const result={};
  for(const field of allowed) {
    const value=values[field];
    if(value===undefined||value==='')continue;
    if(numericFields.includes(field)) {
      if(typeof value==='string'&&!/^-?\d+$/.test(value)){
        if(strict)throw fieldError(field,(labels[field]??field.toUpperCase())+' must be a whole number.');
        result[field]=value;continue;
      }
      result[field]=typeof value==='number'?value:Number(value);
    } else result[field]=value;
  }
  return result;
}
function dimensionSuggestion(value) {
  const name=/^(?:minecraft:)?(nether|end)$/.exec(value)?.[1];
  return name?'minecraft:the_'+name:'';
}
function validateDestinationId(value,kind) {
  try{resource(value,kind==='biome'?'Biome':kind==='structure'?'Structure':'Dimension',kind!=='dimension');}
  catch(error){throw fieldError(kind==='dimension'?'dimension':'target',error.message);}
}
function isCustomResource(value,kind) {
  const tag=value.startsWith('#'),id=resourceId(tag?value.slice(1):value);
  return !registry[kind+(tag?'Tags':'')].includes(id);
}
function validateSpawn(document,validatedIntros=new Set()) {
  if(!object(document))throw new Error('A location must be an object.');
  const title=document.title??document.title_key;
  if(typeof title!=='string'||!title.trim()||title.length>120)throw fieldError(document.title===undefined&&document.title_key!==undefined?'title_key':'title','Enter a location title or title key from 1 to 120 characters.');
  for(const [key,max] of [['subtitle',120],['description',4000],['title_key',256],['subtitle_key',256],['description_key',256]])if(document[key]!==undefined&&(typeof document[key]!=='string'||document[key].length>max))throw fieldError(key,key+' must be text up to '+max+' characters.');
  if(document.outline!==undefined&&typeof document.outline!=='boolean')throw fieldError('outline','Text outline must be true or false.');
  if(document.fallback_only!==undefined&&typeof document.fallback_only!=='boolean')throw fieldError('fallback_only','Fallback only must be true or false.');
  if(document.max_uses!==undefined){
    if(document.fallback_only)throw fieldError('max_uses','A fallback-only location must be unlimited.');
    if(!Number.isInteger(document.max_uses)||document.max_uses<1||document.max_uses>2147483647)throw fieldError('max_uses','Use a whole number from 1 to 2147483647, or leave blank for unlimited uses.');
  }
  for(const field of ['min_party_size','max_party_size']){
    const size=document[field];
    if(size!==undefined&&(!Number.isInteger(size)||size<1||size>8))throw fieldError(field,'Use a whole number from 1 to 8, or leave it blank.');
  }
  if(document.min_party_size>document.max_party_size)throw fieldError('max_party_size','Maximum party size must be at least the minimum.');
  const type=typeof document.type==='string'?document.type.toLowerCase():'';
  if(!types.includes(type))throw fieldError('type','Choose a location type.');
  if(document.enabled===false)throw fieldError('enabled','This location is disabled.');
  if(document.intro!==undefined&&(!object(document.intro)||!validatedIntros.has(document.intro))) {
    try{const source=JSON.stringify({intro:document.intro});if(!validatedIntros.has(source)&&validatedIntroDocuments.get(document.intro)!==source)preview.readJson(source);validatedIntros.add(source);validatedIntros.add(document.intro);validatedIntroDocuments.set(document.intro,source);}
    catch(error){throw Object.assign(fieldError('intro',error.message),{path:error.path});}
  }
  if(document.dimension!==undefined)validateDestinationId(document.dimension,'dimension');
  if(document.image!==undefined)try{resource(document.image,'Image');}catch(error){throw fieldError('image',error.message);}
  if(document.order!==undefined)try{integer(document.order,-2147483648,2147483647,'Order');}catch(error){throw fieldError('order',error.message);}
  for(const key of ['search_radius','random_radius'])if(document[key]!==undefined) {try{integer(document[key],16,30000,labels[key]);}catch(error){throw fieldError(key,error.message);}}
  for(const key of ['x','y','z'])if(document[key]!==undefined)try{integer(document[key],key==='y'?-2147483648:-29999984,key==='y'?2147483647:29999984,key.toUpperCase());}catch(error){throw fieldError(key,error.message);}
  if(type==='fixed'&&['x','y','z'].some(key=>document[key]===undefined))throw fieldError(['x','y','z'].find(key=>document[key]===undefined),'Fixed locations require X, Y and Z coordinates.');
  if(type==='biome'||type==='structure')validateDestinationId(document.target,type);
  if(document.piece!==undefined) {
    if(type!=='structure')throw fieldError('piece','Only structures support a preferred piece.');
    try{resource(document.piece,'Preferred piece');}catch(error){throw fieldError('piece',error.message);}
  }
  if(type==='pool') {
    if(['target','x','y','z'].some(key=>Object.hasOwn(document,key)))throw fieldError(['target','x','y','z'].find(key=>Object.hasOwn(document,key)),'Coordinates and targets belong inside pool destinations.');
    if(!Array.isArray(document.pool)||document.pool.length<1||document.pool.length>128)throw fieldError('pool','A pool needs 1 to 128 destinations.');
    document.pool.forEach((entry,index)=>{
      try {
        if(!object(entry)||Object.keys(entry).some(key=>!destinationFields.includes(key)))throw new Error('Unsupported destination field.');
        if(typeof entry.type!=='string'||entry.type.toLowerCase()==='pool')throw fieldError('type','Choose a destination type other than pool.');
        const inherited={...document,...entry};delete inherited.pool;
        if(entry.intro===null)delete inherited.intro;
        validateSpawn(inherited,validatedIntros);
      }catch(error){throw Object.assign(new Error('Place '+(index+1)+': '+error.message),{field:error.field,path:error.path,destination:index});}
    });
  } else if(document.pool!==undefined)throw fieldError('pool','Only pools support destinations.');
  return document;
}
function linkedIntro(id,catalog) {
  const intro=catalog.intros.find(draft=>draft.id===id);
  if(!intro)throw fieldError('intro','The linked intro is missing. Restore it or choose another intro.');
  if(intro.error)throw Object.assign(fieldError('intro','Intro '+intro.name+': '+intro.error),{path:['intro',...(intro.issue?.path?.[0]==='intro'?intro.issue.path.slice(1):intro.issue?.path??[])]});
  const document=copy(intro.document),source=JSON.stringify({intro:document});
  if(validatedIntroDocuments.get(intro.document)===source)validatedIntroDocuments.set(document,source);
  return document;
}
function orderedKitIds(state,catalog){
  const selections=Array.isArray(state.kits)?state.kits:[],stock=new Map(bundledKits(state).map(entry=>[entry.id,entry]));
  const ids=[...selections.map(entry=>entry.id),...stock.keys()],ranks=new Map((Array.isArray(state.kitOrder)?state.kitOrder:[]).map((id,index)=>[id,index]));
  const drafts=new Map(catalog.kits.map(entry=>[entry.id,entry.document])),definitions=new Map();
  for(const selection of selections){const entry=stock.get(selection.id),resource=entry?.resource??state.namespace+':'+selection.path,[namespace,path]=resource.split(':');definitions.set(selection.id,{namespace,path,order:(entry?.document??drafts.get(selection.id))?.order??0});}
  for(const [id,entry] of stock){const [namespace,path]=entry.resource.split(':');definitions.set(id,{namespace,path,order:entry.document.order??0});}
  return ids.sort((a,b)=>{if(ranks.has(a)||ranks.has(b))return (ranks.get(a)??Infinity)-(ranks.get(b)??Infinity);const first=definitions.get(a),second=definitions.get(b);return first.order-second.order||(first.path<second.path?-1:first.path>second.path?1:first.namespace<second.namespace?-1:first.namespace>second.namespace?1:0);});
}
function locationDocument(entry,namespace,{strict=true,resolveIntro,kits}) {
  const replaced=new Set([...fields,'pool','intro','kits','enabled'].filter(key=>!['outline','max_uses','min_party_size','max_party_size','fallback_only'].includes(key)||entry.fields?.[key]!==undefined)),type=entry.fields?.type;
  const document=copy(Object.fromEntries(Object.entries(entry.document??{}).filter(([key])=>!replaced.has(key))));
  const relevant=fields.filter(key=>key!=='piece'||type==='structure').filter(key=>key!=='target'||['biome','structure'].includes(type)).filter(key=>!['x','y','z'].includes(key)||type==='fixed');
  Object.assign(document,settings(entry.fields??{},relevant,strict));
  if(usesPicture(entry))document.image=pictureId(namespace,entry.path);
  else if(entry.imageMode==='upload')delete document.image;
  if(!strict&&entry.fields?.title==='')document.title='';
  if(type==='pool')document.pool=(entry.destinations??[]).map((destination,index)=>{
    try {
      const value=settings(destination,destinationFields,strict);
      if(typeof value.intro==='string')value.intro=resolveIntro(value.intro);
      return value;
    }catch(error){throw Object.assign(new Error('Place '+(index+1)+': '+error.message),{field:error.field,path:error.path,destination:index});}
  });
  if(entry.intro)document.intro=resolveIntro(entry.intro);
  document.kits=copy(kits);
  return document;
}
function groupImagePath(id){
  const normalized=resourceId(id),colon=normalized.indexOf(':');
  return 'assets/'+normalized.slice(0,colon)+'/'+normalized.slice(colon+1);
}
function groupPicture(state,id){
  if(typeof id!=='string'||!id)return '';
  const picture=state?.groupPictures?.[id];if(picture)return picture.data;
  const imported=state?.importedFiles?.resources?.find(file=>file.path===groupImagePath(id));
  return imported&&!imported.text?'data:image/png;base64,'+imported.base64:'';
}
function validateGroups(selection){
  const fail=(field,message,path=[field])=>{throw Object.assign(fieldError('spawnGroups',message),{path});};
  if(selection.spawn_groups_enabled!==undefined&&typeof selection.spawn_groups_enabled!=='boolean')fail('spawn_groups_enabled','Use true or false.');
  if(selection.group_card_layout!==undefined&&!['row','tiles'].includes(selection.group_card_layout))fail('group_card_layout','Choose Row or Tiles for group cards.');
  if(selection.spawn_groups===undefined)return;
  if(!Array.isArray(selection.spawn_groups)||selection.spawn_groups.length>50)fail('spawn_groups','Use a list of up to 50 spawn groups.');
  const assigned=new Set();
  for(const [index,group] of selection.spawn_groups.entries()){
    const path=['spawn_groups',index],name='Group '+(index+1);
    if(!object(group))fail('spawn_groups',name+' must be an object.',path);
    const title=Object.hasOwn(group,'title')?group.title:group.title_key;
    if(typeof title!=='string'||!title.trim()||title.length>120)fail('spawn_groups',name+' needs a title from 1 to 120 characters.',[...path,'title']);
    if(group.title_key!==undefined&&(typeof group.title_key!=='string'||group.title_key.length>256))fail('spawn_groups',name+' has an invalid translation key.',[...path,'title_key']);
    if(group.image!==undefined){
      try{resource(group.image,'Group picture');}
      catch(error){fail('spawn_groups',error.message,[...path,'image']);}
    }
    if(group.locations===undefined)continue;
    if(!Array.isArray(group.locations)||group.locations.length>128)fail('spawn_groups',name+' needs a list of location IDs.',[...path,'locations']);
    for(const [member,id] of group.locations.entries()){
      const memberPath=[...path,'locations',member];
      try{resource(id,'Location ID');}
      catch(error){fail('spawn_groups',error.message,memberPath);}
      const normalized=resourceId(id);
      if(assigned.has(normalized))fail('spawn_groups',normalized+' can appear in only one group.',memberPath);
      assigned.add(normalized);
    }
  }
}
function previewFiles(state,catalog,exporting,dataMetadata) {
  const files=[],kitIds=new Map(),namespace=state.namespace??'',ranks=new Map(orderedKitIds(state,catalog).map((id,index)=>[id,index]));
  const add=(path,document,source)=>files.push(exporting?{path,content:source??JSON.stringify(document,null,2)+'\n'}:{path,document});
  for(const selected of state.kits.filter(entry=>entry.included)) {
    const draft=catalog.kits.find(entry=>entry.id===selected.id);
    kitIds.set(selected.id,namespace+':'+selected.path);
    if(draft){const document=copy(draft.document);if(state.kitOrder&&!draft.error)document.order=ranks.get(selected.id);add('data/'+namespace+'/heritage/kits/'+selected.path+'.json',document,exporting?(state.kitOrder&&!draft.error?JSON.stringify(document,null,2):typeof draft.source==='string'?draft.source:JSON.stringify(document,null,2)):undefined);}
  }
  for(const entry of bundledKits(state))kitIds.set(entry.id,entry.resource);
  for(const {path,document} of bundledKitFiles(state,ranks))if(!files.some(file=>file.path===path)){
    add(path,document,exporting?JSON.stringify(document,null,2):undefined);
  }
  if(state.keepLocations&&object(state.bundledLocations))for(const [id,document] of Object.entries(state.bundledLocations)){const name=id.replace('kingdomsheritage:',''),path='data/kingdomsheritage/heritage/spawns/'+name+'.json';if(bundledSpawns.includes(name)&&object(document)&&!state.locations.some(entry=>state.namespace==='kingdomsheritage'&&entry.path===name))add(path,copy(document),exporting?JSON.stringify(document,null,2):undefined);}
  for(const entry of state.locations) {
    const ids=entry.kitMode==='selected'?entry.kits:[...kitIds.keys()];
    const document=locationDocument(entry,namespace,{strict:false,kits:ids.map(id=>kitIds.get(id)??id),
      resolveIntro:id=>copy(catalog.intros.find(draft=>draft.id===id)?.document??null)});
    add('data/'+namespace+'/heritage/spawns/'+entry.path+'.json',document);
  }
  add(selectionPath,selectionDocument(state));
  add('pack.mcmeta',dataMetadata);
  return files;
}
function importedFiles(files) {
  if(files===undefined)return [];
  if(!Array.isArray(files)||files.length>4096)throw new Error('Imported pack files are invalid.');
  const names=new Set();let total=0;
  return files.map(file=>{
    if(!object(file)||typeof file.path!=='string'||file.path.includes('\\')||file.path.includes(':')||/[\x00-\x1f]/.test(file.path)||file.path.split('/').some(part=>!part||/^\.+$/.test(part))||names.has(file.path))throw new Error('Unsafe or duplicate imported file path.');
    names.add(file.path);
    if(typeof file.base64!=='string'||file.base64.length>44*1024*1024)throw new Error('Imported file data is invalid or too large.');
    const decoded=atob(file.base64);total+=decoded.length;if(total>64*1024*1024)throw new Error('Imported pack files exceed 64 MiB.');
    const bytes=Uint8Array.from(decoded,char=>char.charCodeAt(0));
    return {path:file.path,content:/\.(json|mcmeta)$/.test(file.path)?new TextDecoder('utf-8',{fatal:true}).decode(bytes):bytes};
  });
}
function inspect(state,catalog,{exporting=false,resources=exporting}={}) {
  const errors=[],warnings=[],files=[],issues=[],resourceFiles=[],intros=new Map(),validatedIntros=new Set();
  const introAssets=new Map();
  const resolveIntro=id=>{
    if(!intros.has(id)){
      const intro=linkedIntro(id,catalog);
      const asset=scenes.sceneAsset(catalog.intros.find(draft=>draft.id===id)?.animationAsset,intro.scene);
      if(asset)introAssets.set(asset.path,asset);
      intros.set(id,intro);
    }
    return intros.get(id);
  };
  const report=(label,action,locationId,filePath,kitId)=>{try{return action();}catch(error){
    errors.push(label+': '+error.message);
    const path=error.path??error.field?.split('.')??[];
    issues.push({label,locationId,kitId,filePath,field:error.field,destination:error.destination,path:error.destination===undefined?path:['pool',error.destination,...path],message:error.message});
    return null;
  }};
  const namespace=report('Pack ID',()=>{
    if(typeof state.namespace!=='string'||!/^[a-z0-9_.-]+$/.test(state.namespace)||/^\.+$/.test(state.namespace))throw fieldError('namespace','Use lowercase letters, numbers, _, - or .');
    return state.namespace;
  });
  report('Pack name',()=>{if(typeof state.name!=='string'||!state.name.trim())throw fieldError('name','Enter a name for the download.');});
  report('Pack description',()=>{if(typeof state.description!=='string'||!state.description.trim())throw fieldError('description','Enter a description.');});
  const paths=new Set(),kitIds=new Map(),documents=new Map(),kitRanks=new Map(orderedKitIds(state,catalog).map((id,index)=>[id,index]));
  const add=(path,document)=>{
    if(paths.has(path))throw new Error('Duplicate export path: '+path);
    paths.add(path);files.push(exporting?{path,content:JSON.stringify(document,null,2)+'\n'}:{path,document});
  };
  const selection=selectionDocument(state);
  report('GUI scale',()=>{
    if(!Number.isInteger(selection.gui_scale)||selection.gui_scale<0||selection.gui_scale>4)throw Object.assign(fieldError('guiScale','Use a whole number from 0 to 4.'),{path:['gui_scale']});
  },undefined,selectionPath);
  report('Kit preview',()=>{
    if(selection.kit_preview!==undefined&&!['inventory','model'].includes(selection.kit_preview))throw Object.assign(fieldError('kitPreview','Choose Inventory or Model only.'),{path:['kit_preview']});
  },undefined,selectionPath);
  report('Default intro animation',()=>{
    if(selection.intro_scene!==undefined&&(typeof selection.intro_scene!=='string'||!/^(?:[a-z0-9_.-]+:)?[a-z0-9/._-]+$/.test(selection.intro_scene)))throw Object.assign(fieldError('introScene','Enter a cinematic resource ID.'),{path:['intro_scene']});
  },undefined,selectionPath);
  report('Card borders',()=>{
    if(selection.card_borders!==undefined&&typeof selection.card_borders!=='boolean')throw Object.assign(fieldError('cardBorders','Card borders must be true or false.'),{path:['card_borders']});
  },undefined,selectionPath);
  report('Border style',()=>{
    if(selection.card_border_style!==undefined&&!['classic','tooltip'].includes(selection.card_border_style))throw Object.assign(fieldError('cardBorderStyle','Border style must be Classic or Tooltip.'),{path:['card_border_style']});
  },undefined,selectionPath);
  report('Card layout',()=>{
    if(selection.card_layout!==undefined&&!['row','tiles'].includes(selection.card_layout))throw Object.assign(fieldError('cardLayout','Choose Row or Tiles.'),{path:['card_layout']});
  },undefined,selectionPath);
  report('Cards per page',()=>{
    const count=selection.cards_per_page;
    if(count!==undefined&&(!Number.isInteger(count)||count<1||count>2147483647))throw Object.assign(fieldError('cardsPerPage','Use a whole number from 1 to 2,147,483,647.'),{path:['cards_per_page']});
  },undefined,selectionPath);
  report('Spawn groups',()=>{
    validateGroups(selection);
    const images=new Set(selection.spawn_groups?.map(group=>group.image).filter(Boolean));
    for(const id of images){
      const picture=state.groupPictures?.[id];if(!picture)continue;
      const bytes=resources?pictureBytes(picture):null;
      resourceFiles.push({path:groupImagePath(id),...(resources?{content:bytes}:{})});
    }
  },undefined,selectionPath);
  add(selectionPath,selection);
  report('Kit order',()=>{if(state.kitOrder!==undefined&&(!Array.isArray(state.kitOrder)||state.kitOrder.some(id=>typeof id!=='string')||new Set(state.kitOrder).size!==state.kitOrder.length))throw fieldError('kitOrder','List each kit at most once.');});
  const selected=(Array.isArray(state.kits)?state.kits:[]).filter(entry=>entry.included);
  for(const selection of selected)report('Kit '+(selection.path||selection.id),()=>{
    const draft=catalog.kits.find(entry=>entry.id===selection.id);
    if(!draft)throw new Error('The saved draft is missing. Restore it or remove it from this pack.');
    if(draft.error)throw Object.assign(new Error(draft.error),draft.issue);
    const path=fileId(selection.path,'Kit file name'),id=namespace+':'+path;
    if(kitIds.has(selection.id))throw new Error('This kit is selected more than once.');
    const document=copy(draft.document);if(state.kitOrder)document.order=kitRanks.get(selection.id);
    add('data/'+namespace+'/heritage/kits/'+path+'.json',document);
    kitIds.set(selection.id,id);documents.set(id,document);
    warnings.push(...draft.warnings);
  },undefined,'data/'+namespace+'/heritage/kits/'+selection.path+'.json',selection.id);
  for(const entry of bundledKits(state)){
    kitIds.set(entry.id,entry.resource);
    documents.set(entry.resource,entry.document);
  }
  for(const {path,document} of bundledKitFiles(state,kitRanks))if(!paths.has(path))add(path,document);
  const count=documents.size;
  if(count<1)errors.push('Include at least one kit, or keep the bundled starter kits.');
  if(count>128)errors.push('A datapack can contain at most 128 enabled kits, including bundled kits.');
  const locations=Array.isArray(state.locations)?state.locations:[];
  if(locations.length<1)errors.push('Add at least one starting location.');
  const spawnIds=new Set(bundledLocationIds(state));
  const unlimited=[...spawnIds].map(id=>state.bundledLocations?.[id]??{}).filter(spawn=>spawn.max_uses===undefined);
  for(const entry of locations)report('Location '+(entry.fields?.title||entry.path||'Untitled'),()=>{
    const path=fileId(entry.path,'Location file name');
    const picture=usesPicture(entry)?(resources?pictureBytes(entry.picture):true):null;
    const ids=entry.kitMode==='selected'?entry.kits:[...kitIds.keys()];
    if(!Array.isArray(ids))throw fieldError('kits','Choose allowed kits.');
    const allowed=ids.map(id=>{
      if(!kitIds.has(id))throw fieldError('kits','An assigned kit is missing or excluded. Include it or change this location’s kits.');
      return kitIds.get(id);
    });
    if(!allowed.length)throw fieldError('kits','Choose at least one allowed kit.');
    const document=locationDocument(entry,namespace,{kits:[...new Set(allowed)],resolveIntro});
    const imported=entry.importedKitSelectors;
    if(Array.isArray(imported)){
      const matching=[...documents].filter(([id,kit])=>imported.some(selector=>selector.startsWith('#')?(kit.tags??[]).some(tag=>resourceId(tag)===resourceId(selector.slice(1))):resourceId(selector)===id)).map(([id])=>id);
      if(!imported.length&&entry.kitMode!=='selected'||imported.length&&document.kits.length===matching.length&&document.kits.every(id=>matching.includes(id)))document.kits=copy(imported);
    }
    if(document.kits.length>128)throw fieldError('kits','A location can allow at most 128 kits.');
    validateSpawn(document,validatedIntros);
    if(document.max_uses===undefined)unlimited.push(document);
    for(const place of [document,...(document.pool??[])]) {
      const type=place.type.toLowerCase();
      if(place.dimension&&isCustomResource(place.dimension,'dimension'))warnings.push('Custom dimensions must be installed and checked in-game with /heritage validate @s.');
      if(['biome','structure'].includes(type)&&isCustomResource(place.target,type))warnings.push('Custom biomes, structures and groups must be installed and checked in-game with /heritage validate @s.');
    }
    add('data/'+namespace+'/heritage/spawns/'+path+'.json',document);spawnIds.add(namespace+':'+path);
    if(picture)resourceFiles.push({path:'assets/'+namespace+'/textures/gui/locations/'+path+'.png',...(resources?{content:picture}:{})});
    else if(document.image)warnings.push('Pictures entered as resource paths must be supplied by an enabled resource pack.');
  },entry.id,'data/'+namespace+'/heritage/spawns/'+entry.path+'.json');
  if(state.keepLocations&&state.bundledLocations!==undefined)report('Default location order',()=>{
    if(!object(state.bundledLocations)||Object.keys(state.bundledLocations).some(id=>!bundledSpawns.some(name=>id==='kingdomsheritage:'+name)))throw fieldError('keepLocations','The saved default locations are invalid.');
    for(const [id,document] of Object.entries(state.bundledLocations)){
      const path='data/kingdomsheritage/heritage/spawns/'+id.split(':')[1]+'.json';
      if(paths.has(path))continue;
      if(document.enabled!==false)validateSpawn(document,validatedIntros);
      add(path,copy(document));
    }
  });
  if(spawnIds.size&&!unlimited.length)errors.push('All spawn locations have limited uses. Make one location unlimited or add a fallback-only card.');
  const uncovered=Array.from({length:8},(_,index)=>index+1).filter(size=>!unlimited.some(spawn=>size>=(spawn.min_party_size??1)&&size<=(spawn.max_party_size??8)));
  if(unlimited.length&&uncovered.length)errors.push('No unlimited location accepts these party sizes: '+uncovered.join(', ')+'. Adjust the rules or add a fallback-only card.');
  if(spawnIds.size>50)errors.push('A datapack can contain at most 50 starting locations, including bundled locations.');
  const originalDescription=state.packMetadata?.pack?.description;
  const descriptionChanged=state.description!==(typeof originalDescription==='string'?originalDescription:JSON.stringify(originalDescription));
  const metadata=(saved,format)=>{const result=copy(saved??{});result.pack={...result.pack,pack_format:format};if(!saved||descriptionChanged)result.pack.description=state.description;return result;};
  const dataMetadata=metadata(state.packMetadata,48);
  add('pack.mcmeta',dataMetadata);
  report('Imported datapack files',()=>{for(const file of importedFiles(state.importedFiles?.data))if(!paths.has(file.path)){
    const stockKit=stockKits.some(entry=>bundledKitPath(entry.resource)===file.path);
    const stockLocation=/^data\/kingdomsheritage\/heritage\/spawns\/(?:default|random|plains|village)\.json$/.test(file.path);
    if((stockKit&&state.keepKits||stockLocation&&state.keepLocations)&&JSON.parse(file.content).enabled===false)continue;
    paths.add(file.path);files.push(file);
  }});
  if(!state.keepLocations)for(const id of bundledSpawns) {
    const path='data/kingdomsheritage/heritage/spawns/'+id+'.json';
    if(!paths.has(path))add(path,{enabled:false});
  }
  if(!state.keepKits)for(const entry of stockKits){
    const path=bundledKitPath(entry.resource);
    if(!paths.has(path))add(path,{enabled:false});
  }
  files.sort((a,b)=>a.path==='pack.mcmeta'?-1:b.path==='pack.mcmeta'?1:a.path.localeCompare(b.path));
  const pictureCount=resourceFiles.length;
  report('Imported resource files',()=>{
    const paths=new Set(resourceFiles.map(file=>file.path));
    const sources=[...introAssets.values(),...(state.importedFiles?.resources??[]).filter(file=>!introAssets.has(file.path))];
    for(const file of resources?importedFiles(sources):sources)if(!paths.has(file.path)&&file.path!=='pack.mcmeta'){
      paths.add(file.path);resourceFiles.push(file);
    }
  });
  if(resourceFiles.length)resourceFiles.unshift({path:'pack.mcmeta',...(resources?{content:JSON.stringify(metadata(state.resourceMetadata,34),null,2)+'\n'}:{})});
  return {files:errors.length?[]:files,resourceFiles:errors.length?[]:resourceFiles,pictureCount,previewFiles:errors.length?previewFiles(state,catalog,exporting,dataMetadata):files.filter(file=>file.document||typeof file.content==='string'),errors,issues,warnings:[...new Set(warnings)],kitCount:count,locationCount:spawnIds.size};
}
function build(state,catalog){return inspect(state,catalog,{exporting:true});}
const api={copy,setBundledKits,bundledKits,bundledLocationIds,orderedKitIds,slug,fileId,resource,drafts,location,importSpawn,dimensionSuggestion,validateSpawn,build,inspect,emptyKit,types,fields,destinationFields,usesPicture,pictureId,pictureBytes,groupPicture,selectionPath,selectionDocument,kitPreview};
if(typeof module!=='undefined')module.exports=api;
else globalThis.HeritagePack=api;
})();

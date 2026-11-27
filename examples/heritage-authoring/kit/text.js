(() => {
'use strict';
const colors={black:'#000000',dark_blue:'#0000aa',dark_green:'#00aa00',dark_aqua:'#00aaaa',dark_red:'#aa0000',dark_purple:'#aa00aa',gold:'#ffaa00',gray:'#aaaaaa',dark_gray:'#555555',blue:'#5555ff',green:'#55ff55',aqua:'#55ffff',red:'#ff5555',light_purple:'#ff55ff',yellow:'#ffff55',white:'#ffffff'};
const flags=['bold','italic','underlined','strikethrough','obfuscated'],legacy='0123456789abcdef',rarityColors={common:'white',uncommon:'yellow',rare:'aqua',epic:'light_purple'};
let translations=Object.create(null),rarities={};
function configure(data){translations=Object.assign(Object.create(null),data.language);rarities=data.rarities;}
function color(value){return Object.hasOwn(colors,value)?colors[value]:typeof value==='string'&&/^#[0-9a-f]{6}$/i.test(value)?value.toLowerCase():undefined;}
function style(value,inherited){
  const result={...inherited};
  if(value&&typeof value==='object'&&!Array.isArray(value)){
    const tint=color(value.color);if(tint)result.color=tint;
    for(const key of flags)if(typeof value[key]==='boolean')result[key]=value[key];
  }
  return result;
}
function parse(value,inherited={color:colors.white}){
  const result=[];
  function literal(text,base){
    let current=base,buffer='';
    const flush=()=>{if(buffer){result.push({text:buffer,...current});buffer='';}};
    const chars=Array.from(String(text));
    for(let i=0;i<chars.length;i++){
      if(chars[i]==='§'&&i+1<chars.length){
        flush();const code=chars[++i].toLowerCase(),index=legacy.indexOf(code);
        if(index>=0)current={...base,...Object.fromEntries(flags.map(key=>[key,false])),color:Object.values(colors)[index]};
        else if(code==='r')current=base;
        else{const key={k:'obfuscated',l:'bold',m:'strikethrough',n:'underlined',o:'italic'}[code];if(key)current={...current,[key]:true};}
      }else buffer+=chars[i];
    }
    flush();
  }
  function visit(node,parent,depth=0){
    if(depth>64)return;
    if(Array.isArray(node)){
      if(!node.length)return;
      visit(node[0],parent,depth+1);
      const root=style(node[0],parent);
      for(const sibling of node.slice(1))visit(sibling,root,depth+1);
      return;
    }
    if(node===null||node===undefined)return;
    if(typeof node!=='object'){literal(node,parent);return;}
    const own=style(node,parent);
    if(node.text!==undefined)literal(node.text,own);
    else if(typeof node.translate==='string'){
      const template=String(translations[node.translate]??node.fallback??node.translate),args=Array.isArray(node.with)?node.with:[];
      let cursor=0,next=0;
      for(const match of template.matchAll(/%(?:(\d+)\$)?s|%%/g)){
        literal(template.slice(cursor,match.index),own);
        if(match[0]==='%%')literal('%',own);
        else{const index=match[1]?Number(match[1])-1:next++;if(index<args.length)visit(args[index],own,depth+1);else literal(match[0],own);}
        cursor=match.index+match[0].length;
      }
      literal(template.slice(cursor),own);
    }else if(node.keybind)literal(translations[node.keybind]??node.keybind,own);
    else if(node.selector)literal(node.selector,own);
    else if(node.score)literal(node.score.value??node.score.name??'',own);
    else if(node.nbt)literal(node.nbt,own);
    for(const extra of Array.isArray(node.extra)?node.extra:[])visit(extra,own,depth+1);
  }
  visit(value,inherited);return result;
}
function decode(value,inherited){
  if(typeof value!=='string')return parse(value,inherited);
  try{return parse(JSON.parse(value),inherited);}
  catch(error){if(!(error instanceof SyntaxError))throw error;return parse('[Invalid text component]',{color:colors.red});}
}
const plain=runs=>runs.map(run=>run.text).join('');
const loreDefaults={color:colors.dark_purple,...Object.fromEntries(flags.map(key=>[key,key==='italic']))};
function loreStyle(value) {
  const runs=decode(value,loreDefaults),root=runs.length?null:typeof value==='string'?JSON.parse(value):value;
  const base=style(Array.isArray(root)?root[0]:root,loreDefaults);
  return Object.fromEntries(Object.keys(loreDefaults).map(key=>{
    const values=new Set((runs.length?runs:[base]).map(run=>run[key]??loreDefaults[key]));
    return [key,values.size===1?[...values][0]:null];
  }));
}
const loreAliases={b:'bold',i:'italic',italics:'italic',u:'underline',underlined:'underline',s:'strike',strikethrough:'strike',obfuscate:'obfuscated',magic:'obfuscated'};
const loreFlags={bold:'bold',italic:'italic',underline:'underlined',strike:'strikethrough',obfuscated:'obfuscated'};
const loreBase={...loreDefaults,italic:false};
function loreMarkup(value) {
  const runs=decode(value,loreDefaults),escape=text=>text.replace(/\\/g,'\\\\').replace(/</g,'\\<');
  return (runs.length?runs:[{text:'',...loreStyle(value)}]).map(run=>{
    const tags=[];
    if(run.color&&run.color!==loreBase.color)tags.push(Object.keys(colors).find(name=>colors[name]===run.color)||'color:'+run.color);
    for(const [tag,key] of Object.entries(loreFlags))if(run[key])tags.push(tag);
    return tags.map(tag=>'<'+tag+'>').join('')+escape(run.text)+tags.slice().reverse().map(tag=>'</'+tag.split(':')[0]+'>').join('');
  }).join('');
}
function loreTag(raw) {
  const parts=raw.trim().toLowerCase().split(':'),name=loreAliases[parts[0]]??parts[0];
  const tint=color(name==='color'?parts.slice(1).join(':'):name);
  if(tint)return {name:name==='color'?'color':parts[0],format:{color:tint}};
  if(parts.length===1&&Object.hasOwn(loreFlags,name))return {name,format:{[loreFlags[name]]:true}};
  return {name,format:null};
}
function parseLoreMarkup(text,previous) {
  if(previous!==undefined&&text===loreMarkup(previous))return previous;
  const tokens=[...text.matchAll(/\\([\\<])|<(\/?)([^<>]+)>/g)].map(match=>({start:match.index,end:match.index+match[0].length,raw:match[0],literal:match[1],closing:!!match[2],...(match[3]?loreTag(match[3]):{})}));
  const open=[];
  for(const [index,token] of tokens.entries()){
    if(token.literal)continue;
    if(!token.closing&&token.format&&open.length<64)open.push(index);
    else if(token.closing&&open.length&&tokens[open[open.length-1]].name===token.name){
      const start=open.pop();tokens[start].match=index;token.match=start;
    }
  }
  const styles=[loreBase],runs=[];
  function append(value) {
    if(!value)return;
    const format=styles[styles.length-1],previous=runs[runs.length-1];
    if(previous&&Object.keys(loreBase).every(key=>previous[key]===format[key]))previous.text+=value;
    else runs.push({text:value,...format});
  }
  let cursor=0;
  for(const token of tokens){
    append(text.slice(cursor,token.start));
    if(token.literal)append(token.literal);
    else if(token.match!==undefined){
      if(token.closing)styles.pop();else styles.push({...styles[styles.length-1],...token.format});
    }else append(token.raw);
    cursor=token.end;
  }
  append(text.slice(cursor));
  return JSON.stringify(runs.length?{text:'',italic:false,extra:runs}:{text:'',italic:false});
}
function wrapLoreMarkup(text,start,end,tag) {
  const parsed=loreTag(tag);
  if(!parsed.format)throw new Error('Choose a lore color or text format.');
  const a=start===end?0:start,b=start===end?text.length:end,open='<'+tag+'>',close='</'+parsed.name+'>';
  return {text:text.slice(0,a)+open+text.slice(a,b)+close+text.slice(b),start:a+open.length,end:b+open.length};
}
function title(stack,tooltip=false){
  const components=stack.components??{},custom=components['minecraft:custom_name'],itemName=components['minecraft:item_name'];
  let rarity=components['minecraft:rarity']??rarities[HeritageKit.normalize(stack.id)]??'common';
  const enchantments=components['minecraft:enchantments'];
  if(enchantments&&Object.values(enchantments.levels??enchantments).some(level=>level>0))rarity={common:'rare',uncommon:'rare',rare:'epic'}[rarity]??rarity;
  const inherited={color:colors[rarityColors[rarity]]??colors.white,italic:tooltip&&custom!==undefined};
  if(custom!==undefined||itemName!==undefined)return decode(custom??itemName,inherited);
  return parse(HeritageKit.items.get(HeritageKit.normalize(stack.id))?.name??stack.id,inherited);
}
function tooltip(stack,context){
  const components=stack.components??{};
  if(components['minecraft:hide_tooltip']!==undefined)return [];
  const lines=[title(stack,true)];
  for(const key of ['minecraft:stored_enchantments','minecraft:enchantments']){
    const value=components[key];if(!value||value.show_in_tooltip===false)continue;
    for(const [id,level] of Object.entries(value.levels??value)){
      if(!Number.isInteger(level)||level<=0)continue;
      const name='enchantment.'+HeritageKit.normalize(id).replace(':','.'),single=['binding_curse','vanishing_curse','mending','silk_touch','infinity','flame','channeling','multishot','aqua_affinity'].some(suffix=>id==='minecraft:'+suffix||id===suffix);
      lines.push(parse((translations[name]??id)+(single&&level===1?'':' '+(translations['enchantment.level.'+level]??level)),{color:id.endsWith('_curse')?colors.red:colors.gray}));
    }
  }
  if(Array.isArray(components['minecraft:lore']))for(const line of components['minecraft:lore'])lines.push(decode(line,{color:colors.dark_purple,italic:true}));
  const stats=globalThis.HeritageKitStats;
  if(stats&&components['minecraft:attribute_modifiers']?.show_in_tooltip!==false){
    const groups=new Map();
    for(const modifier of stats.equipmentModifiers(stack)){
      if(!modifier.amount&&!['minecraft:base_attack_damage','minecraft:base_attack_speed'].includes(modifier.id))continue;
      const group=modifier.slot??'any';if(!groups.has(group))groups.set(group,[]);groups.get(group).push(modifier);
    }
    for(const [group,modifiers] of groups){
      lines.push([],parse({translate:'item.modifiers.'+group,fallback:'When equipped ('+group+'):'},{color:colors.gray}));
      for(const modifier of modifiers){
        const operation={add_value:0,add_multiplied_base:1,add_multiplied_total:2}[modifier.operation??'add_value'];
        let amount=modifier.amount;const base=modifier.id==='minecraft:base_attack_damage'?1:modifier.id==='minecraft:base_attack_speed'?4:null;
        if(base!==null)amount+=base;
        const value=stats.number(Math.abs(amount)*(operation?100:modifier.type==='minecraft:generic.knockback_resistance'?10:1));
        lines.push(parse({translate:'attribute.modifier.'+(base!==null?'equals':amount>0?'plus':'take')+'.'+operation,with:[value,{translate:'attribute.name.'+modifier.type.replace('minecraft:',''),fallback:modifier.type}]},{color:base!==null?colors.dark_green:amount>0?colors.blue:colors.red}));
      }
    }
  }
  if(components['minecraft:unbreakable']&&components['minecraft:unbreakable'].show_in_tooltip!==false)lines.push(parse({translate:'item.unbreakable',fallback:'Unbreakable'},{color:colors.blue}));
  const durability=stats?.durability(stack);
  if(durability)lines.push(parse({translate:'item.durability',with:[durability.remaining,durability.maximum]}));
  lines.push(parse(HeritageKit.normalize(stack.id),{color:colors.dark_gray}));
  if(context)lines.push(parse(context,{color:colors.gray}));
  return lines;
}
function wrap(lines,limit,advance){
  const output=[];
  for(const runs of lines){
    let line=[],width=0,lastSpace=-1;
    const flush=()=>{output.push(line);line=[];width=0;lastSpace=-1;};
    for(const run of runs){
      const {text,...format}=run;
      for(const ch of Array.from(text)){
        if(ch==='\n'){flush();continue;}
        const glyph={...format,ch},size=advance(glyph);
        while(width+size>limit&&line.length){
          if(lastSpace>=0){
            const tail=line.slice(lastSpace+1);line=line.slice(0,lastSpace);flush();line=tail;width=line.reduce((sum,g)=>sum+advance(g),0);
          }else flush();
        }
        if(ch===' '&&!line.length)continue;
        line.push(glyph);width+=size;
        if(ch===' ')lastSpace=line.length-1;
      }
    }
    flush();
  }
  return output;
}
const name=stack=>plain(title(stack));
const enchantmentChoices=()=>Object.entries(translations).filter(([key])=>/^enchantment\.minecraft\.[a-z_]+$/.test(key)).map(([key,name])=>({id:'minecraft:'+key.slice('enchantment.minecraft.'.length),name}));
const effectChoices=()=>Object.entries(translations).filter(([key])=>/^effect\.minecraft\.[a-z_]+$/.test(key))
  .map(([key,name])=>({id:'minecraft:'+key.slice('effect.minecraft.'.length),name}));
const effectName=id=>translations['effect.'+(id.includes(':')?id:'minecraft:'+id).replace(':','.')]??id;
const effectLevel=level=>translations['enchantment.level.'+level]??String(level);
globalThis.HeritageItemText={enchantmentChoices,effectChoices,effectName,effectLevel,configure,parse,decode,plain,loreMarkup,parseLoreMarkup,wrapLoreMarkup,title,name,tooltip,wrap,colors};
if(typeof module!=='undefined')module.exports=globalThis.HeritageItemText;
})();

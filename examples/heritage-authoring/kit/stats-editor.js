(() => {
'use strict';

const stats=HeritageKitStats;

function make(tag,properties={},text='') {
  const node=Object.assign(document.createElement(tag),properties);
  if(text)node.textContent=text;
  return node;
}
function label(title,field) {
  const wrapper=make('label',{className:'stack'});
  wrapper.append(title,field);
  return wrapper;
}
function iconLabel(file,text) {
  const wrapper=make('span',{className:'kit-stat-label'});
  wrapper.append(make('img',{src:'kit/assets/'+file+'.png',alt:''}),text);
  return wrapper;
}
function operations(select) {
  for(const [id,label] of Object.entries(stats.operations))select.append(new Option(label,id));
  return select;
}

function create(host,{getKit,update}) {
  const $=name=>host.querySelector('#kit-stat-'+name);
  const starting=[[$('health'),'starting_health'],[$('hunger'),'starting_hunger']];
  const manaFields=[[$('mana'),'amount'],[$('mana-capacity'),'capacity']];
  for(const [field,key] of manaFields)field.addEventListener('change',()=>update(kit=>stats.setMana(kit,key,field.value),field));
  const attributes=$('attributes'),builtins=$('builtins'),coins=$('coins'),add=$('add'),form=$('add-form');
  const name=$('id'),newAmount=$('new-amount'),newOperation=operations($('new-operation'));
  let customRows=new Map(),effectRows=new Map();

  for(const [field,key] of starting){
    field.addEventListener('change',()=>update(kit=>{
      if(field.value==='')delete kit[key];
      else kit[key]=Number(field.value);
    },field));
  }

  function modifierRow(id,key,title=null) {
    const row=make('div',{className:'kit-stat-modifier'});
    const amount=make('input',{id:'kit-stat-'+key+'-amount',type:'number',step:'any',placeholder:'0'});
    const operation=operations(make('select',{id:'kit-stat-'+key+'-operation'}));
    const updateModifier=field=>update(kit=>stats.setModifier(kit,id,amount.value,operation.value),field);
    const amountLabel=label(title??'Amount',amount);
    const opLabel=label('Operation',operation);
    operation.setAttribute('aria-label',(title?.textContent??id)+' operation');
    amount.addEventListener('change',()=>updateModifier(amount));
    operation.addEventListener('change',()=>updateModifier(operation));
    if(!title){
      amount.setAttribute('aria-label',id+' amount');
      const heading=make('code',{className:'kit-stat-id'},id);
      const remove=make('button',{type:'button',id:'kit-stat-'+key+'-remove'},'Remove');
      remove.setAttribute('aria-label','Remove '+id);
      remove.addEventListener('click',()=>{
        if(update(kit=>stats.setModifier(kit,id,''),remove))add.querySelector('summary').focus();
      });
      row.append(heading,amountLabel,opLabel,remove);
    }else row.append(amountLabel,opLabel);
    return {row,amount,operation,id};
  }
  const vanilla=[
    modifierRow(stats.armor,'armor',iconLabel('stats/armor','Armor bonus')),
    modifierRow(stats.maxHealth,'max-health',iconLabel('stats/health','Max health bonus'))
  ];
  for(const {row} of vanilla)builtins.append(row);

  const coinFields=new Map();
  for(const coin of ['gold','silver','bronze']){
    const title=coin[0].toUpperCase()+coin.slice(1),field=make('input',{id:'kit-stat-'+coin,type:'number',min:'0',step:'1'});
    const wrapper=make('div',{className:'kit-coin-field'});
    const decrement=make('button',{type:'button'},'−'),increment=make('button',{type:'button'},'+');
    const stepper=make('div',{className:'kit-coin-stepper'});
    const change=value=>update(kit=>stats.setCoin(kit,coin,value),field);
    const move=delta=>()=>{
      if(!field.validity.valid){field.reportValidity();return;}
      const current=BigInt(stats.purseCounts(getKit())[coin]);
      if(current+delta>=0n)change(String(current+delta));
    };
    const coinLabel=make('label',{htmlFor:field.id});
    coinLabel.append(iconLabel('numismatic/'+coin+'_coin',title));
    decrement.setAttribute('aria-label','Remove one '+coin+' coin');
    increment.setAttribute('aria-label','Add one '+coin+' coin');
    decrement.addEventListener('click',move(-1n));increment.addEventListener('click',move(1n));
    field.addEventListener('change',()=>change(field.value));
    stepper.append(decrement,field,increment);wrapper.append(coinLabel,stepper);coins.append(wrapper);
    coinFields.set(coin,{field,decrement});
  }

  name.addEventListener('input',()=>name.setCustomValidity(''));
  form.addEventListener('submit',event=>{
    event.preventDefault();
    const value=name.value.trim();
    if(!stats.attributeId.test(value)){
      name.setCustomValidity('Enter an attribute ID such as neoforge:swim_speed.');
      name.reportValidity();return;
    }
    const id=stats.normalize(value),kit=getKit();
    if(id===stats.armor||id===stats.maxHealth||stats.modifier(kit,id)){
      name.setCustomValidity('This attribute already has a control above.');
      name.reportValidity();return;
    }
    if(kit.attributes?.length>=32){
      name.setCustomValidity('A kit can have up to 32 attribute modifiers.');
      name.reportValidity();return;
    }
    if(update(next=>stats.setModifier(next,id,newAmount.value,newOperation.value),name)){
      reset();
      customRows.get(id)?.amount.focus();
    }
  });

  const effects=$('effects'),showEffects=$('show-effects'),addEffect=$('add-effect'),effectForm=$('effect-form');
  const effectId=$('effect-id'),effectMode=$('effect-mode'),effectDuration=$('effect-duration'),effectAmplifier=$('effect-amplifier');
  const defaultEffectSeconds=30;

  function capEffectNumber(field,max) {
    const cap=()=>{if(field.valueAsNumber>max)field.value=max;};
    field.addEventListener('input',cap);
    field.addEventListener('change',cap);
  }
  function showDuration(mode,duration,locked=false) {
    const infinite=mode.value==='infinite';
    duration.closest('label').hidden=infinite;
    duration.disabled=locked||infinite;
  }
  const durationTicks=(mode,duration)=>mode.value==='infinite'?stats.infiniteEffectDuration:Math.round(duration.valueAsNumber*20);
  capEffectNumber(effectDuration,stats.maxEffectSeconds);
  capEffectNumber(effectAmplifier,stats.maxEffectAmplifier);
  effectMode.addEventListener('change',()=>showDuration(effectMode,effectDuration));
  const effectChoices=$('effect-choices');
  showEffects.addEventListener('change',()=>update(kit=>{
    if(showEffects.checked)delete kit.show_starting_effects;
    else kit.show_starting_effects=false;
  },showEffects));

  function setEffect(kit,id,changes) {
    const entries=kit.starting_effects??[],index=entries.findIndex(entry=>stats.normalize(entry.effect)===id);
    if(changes===undefined){
      if(index>=0)entries.splice(index,1);
    }else {
      const entry={...entries[index],effect:id,...changes};
      if(index<0)entries.push(entry);else entries[index]=entry;
    }
    if(entries.length)kit.starting_effects=entries;else delete kit.starting_effects;
  }
  function effectRow(id,index) {
    const row=make('div',{className:'kit-stat-modifier'});
    const heading=make('code',{className:'kit-stat-id'},id);
    const mode=make('select',{id:'kit-stat-effect-'+index+'-mode'});
    mode.append(new Option('Timed','timed'),new Option('Infinite','infinite'));
    const duration=make('input',{id:'kit-stat-effect-'+index+'-duration',type:'number',min:'1',max:String(stats.maxEffectSeconds),step:'1',required:true,value:defaultEffectSeconds});
    const amplifier=make('input',{id:'kit-stat-effect-'+index+'-amplifier',type:'number',min:'0',max:String(stats.maxEffectAmplifier),step:'1',required:true});
    capEffectNumber(duration,stats.maxEffectSeconds);
    capEffectNumber(amplifier,stats.maxEffectAmplifier);
    const remove=make('button',{id:'kit-stat-effect-'+index+'-remove',type:'button'},'Remove');
    remove.setAttribute('aria-label','Remove '+id);
    mode.addEventListener('change',()=>{
      showDuration(mode,duration);
      if(!duration.validity.valid)duration.value=defaultEffectSeconds;
      update(kit=>setEffect(kit,id,{duration:durationTicks(mode,duration)}),mode);
    });
    duration.addEventListener('change',()=>update(kit=>setEffect(kit,id,{duration:durationTicks(mode,duration)}),duration));
    amplifier.addEventListener('change',()=>update(kit=>setEffect(kit,id,{amplifier:amplifier.valueAsNumber}),amplifier));
    remove.addEventListener('click',()=>{
      if(update(kit=>setEffect(kit,id),remove))addEffect.querySelector('summary').focus();
    });
    row.append(heading,label('Duration',mode),label('Seconds',duration),label('Amplifier',amplifier),remove);
    return {row,mode,duration,amplifier};
  }
  addEffect.addEventListener('toggle',()=>{
    if(addEffect.open&&!effectChoices.children.length){
      effectChoices.replaceChildren(...HeritageItemText.effectChoices().map(({id,name})=>new Option(name,id)));
    }
  });
  effectId.addEventListener('input',()=>effectId.setCustomValidity(''));
  effectForm.addEventListener('submit',event=>{
    event.preventDefault();
    const value=effectId.value.trim(),id=stats.normalize(value),entries=getKit().starting_effects??[];
    const problem=!stats.attributeId.test(value)?'Enter an effect ID such as minecraft:strength.':
      entries.some(entry=>stats.normalize(entry.effect)===id)?'This effect is already in the kit.':
      entries.length>=32?'A kit can have up to 32 starting effects.':'';
    if(problem){effectId.setCustomValidity(problem);effectId.reportValidity();return;}
    if(update(kit=>setEffect(kit,id,{duration:durationTicks(effectMode,effectDuration),amplifier:effectAmplifier.valueAsNumber}),effectId)){
      effectsReset();effectRows.get(id)?.mode.focus();
    }
  });

  function effectsReset(){
    effectId.setCustomValidity('');effectForm.reset();showDuration(effectMode,effectDuration);addEffect.open=false;
  }

  function reset() {
    name.setCustomValidity('');form.reset();add.open=false;effectsReset();
  }

  function render(kit,invalid) {
    if(invalid||kit.enabled===false)kit={};
    for(const [field,key] of starting)field.value=kit[key]??'';
    showEffects.checked=kit.show_starting_effects!==false;
    const entries=kit.starting_effects??[],ids=entries.map(entry=>stats.normalize(entry.effect));
    if(ids.join('\n')!==[...effectRows.keys()].join('\n')){
      effectRows=new Map(ids.map((id,index)=>[id,effectRow(id,index)]));
      effects.replaceChildren(...[...effectRows.values()].map(entry=>entry.row));
    }
    entries.forEach((entry,index)=>{
      const {mode,duration,amplifier}=effectRows.get(ids[index]);
      const infinite=entry.duration===stats.infiniteEffectDuration;
      mode.value=infinite?'infinite':'timed';
      if(!infinite)duration.value=entry.duration/20;
      amplifier.value=entry.amplifier??0;
      showDuration(mode,duration,mode.disabled);
    });
    for(const [field,key] of manaFields)field.value=kit.starting_resources?.[stats.manaId]?.[key]??'';
    const counts=stats.purseCounts(kit);
    for(const [coin,{field}] of coinFields)field.value=counts[coin];

    const custom=(kit.attributes??[]).map(entry=>stats.normalize(entry.attribute))
      .filter(id=>id!==stats.armor&&id!==stats.maxHealth);
    if(custom.join('\n')!==[...customRows.keys()].join('\n')){
      customRows=new Map(custom.map(id=>[id,modifierRow(id,'attribute-'+id)]));
      attributes.replaceChildren(...[...customRows.values()].map(entry=>entry.row));
    }
    for(const {id,amount,operation} of [...vanilla,...customRows.values()]){
      const value=stats.modifier(kit,id);
      amount.value=value?.amount??'';
      operation.value=value?.operation??'add_value';
    }
  }

  function lock(locked,invalid,target) {
    $('json-error').hidden=!invalid;
    for(const control of host.querySelectorAll('input,select,button')){
      control.disabled=locked;
      if(control.id)control.setAttribute('aria-invalid',String(control.id===target));
    }
    showDuration(effectMode,effectDuration,locked);
    for(const {mode,duration} of effectRows.values())showDuration(mode,duration,locked);
    for(const {field,decrement} of coinFields.values())decrement.disabled=locked||field.value==='0';
    for(const {amount,operation} of vanilla)operation.disabled=locked||amount.value==='';
  }
  return {render,lock,reset};
}

globalThis.HeritageKitStatsEditor={create};
})();

const mc=require('minecraft-protocol'), readline=require('readline');
const port=Number(process.argv[2]),version=process.argv[3],clients={};
const emit=o=>console.log(JSON.stringify(o));
function connect(name,mod){let c=mc.createClient({host:'127.0.0.1',port,username:name,version,auth:'offline',disableChatSigning:true});let a={c,mod,id:null,joined:false};clients[name]=a;
 c.on('login',p=>{a.id=p.entityId;c.write('settings',{locale:name==='QATarget'?'ru_ru':'en_us',viewDistance:3,chatFlags:0,chatColors:true,skinParts:127,mainHand:1,enableTextFiltering:false,enableServerListing:true});});
 c.on('position',p=>{c.write('teleport_confirm',{teleportId:p.teleportId});c.write('position_look',{x:p.x,y:p.y,z:p.z,yaw:p.yaw,pitch:p.pitch,onGround:true});if(!a.joined){a.joined=true;if(mod)c.write('custom_payload',{channel:'minecraft:register',data:Buffer.from('interaction:server_rules_v1\0interaction:incoming_ready_v1')});emit({name,kind:'join',id:a.id});}});
 c.on('custom_payload',p=>emit({name,kind:'packet',channel:p.channel,data:Buffer.from(p.data).toString('hex')}));
 c.on('packet',(p,meta)=>{if(/chat|particle|sound|title|action_bar/.test(meta.name)&&meta.name!=='custom_payload')emit({name,kind:'packet',channel:meta.name.toUpperCase(),data:Buffer.from(JSON.stringify(p,(k,v)=>typeof v==='bigint'?v.toString():v)).toString('hex')});});
 c.on('error',e=>emit({name,kind:'error',error:e.message}));c.on('end',e=>emit({name,kind:'end',error:String(e)}));c.on('kick_disconnect',p=>emit({name,kind:'error',error:JSON.stringify(p)}));
}
readline.createInterface({input:process.stdin}).on('line',line=>{try{let v=JSON.parse(line);if(v.op==='connect')connect(v.name,v.mod);else if(v.op==='send')clients[v.name].c.write('custom_payload',{channel:v.channel,data:Buffer.from(v.data,'hex')});else if(v.op==='command')clients[v.name].c.chat('/'+v.command);else if(v.op==='close'){clients[v.name].c.end('QA close');delete clients[v.name];}else if(v.op==='quit'){for(let a of Object.values(clients))a.c.end('QA done');setTimeout(()=>process.exit(0),100);}}catch(e){emit({kind:'error',error:String(e)})}})

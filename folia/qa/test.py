import os,subprocess,threading,sys,pathlib,shutil,time,traceback,struct
from network import *
root=ROOT.parent.parent;kind,V,P=sys.argv[1],sys.argv[2],int(sys.argv[3]);D=root/'servers'/f'{kind}-{V}';cache=pathlib.Path(os.environ['SERVER_CACHE']);tools=pathlib.Path(os.environ['JAVA_TOOLS']);MOD=V.startswith('26.');OLD=V in ['1.20.1','1.20.2','1.20.4'];FOLIA=kind=='folia'
J25=tools/'jdk-25.0.5.1+2/bin';J17=tools/'jdk-17.0.17+10-jre/bin';J21=pathlib.Path('/usr/lib/jvm/java-21-openjdk-amd64/bin');JAVA=(J25 if MOD else J17 if OLD else J21)/'java'
REQUEST='interaction:gesture_v1';RULES='interaction:server_rules_v1';SYNC='interaction:incoming_rules_v1';READY='interaction:incoming_ready_v1'
ACTIONS=['hug','tight_hug','kiss','handshake','purr','passionate_kiss','love','thank']
ALIASES=['hug','huuug','kiss','handshake','purr','kiiiss','love','thank']
checkcount=0;server=None;hub=None;clients=[];log=[]
def check(test,label):
 global checkcount
 assert test,label;checkcount+=1;print('PASS',checkcount,label,flush=True)
def wait(pred,label,secs=30):
 end=time.monotonic()+secs
 while not pred():
  if time.monotonic()>end:raise TimeoutError(label)
  if any('QA_FAIL' in l for l in log):raise AssertionError(next(l for l in log if 'QA_FAIL' in l))
  if server and server.poll() is not None:raise RuntimeError('server exited')
  time.sleep(.04)
def start(n):
 global server,hub,log
 log=[];lf=open(D/f'interaction-server-{n}.log','w')
 server=subprocess.Popen([str(JAVA),'-Xms256m','-Xmx1500m','-XX:ActiveProcessorCount=4','-Dcom.mojang.eula.agree=true','-jar','server.jar','nogui'],cwd=D,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
 def reader():
  for line in server.stdout:lf.write(line);lf.flush();log.append(line)
  lf.close()
 threading.Thread(target=reader,daemon=True).start();wait(lambda:any('Done (' in l for l in log),'boot',120);check(any('Interaction scheduler:' in l and ('Folia region-owned' if FOLIA else 'Paper synchronous') in l for l in log),'plugin enabled with expected scheduler');hub=OldHub(V,P) if OLD else ModernHub(V,P,D,str(J25/'javap'))
def stop():
 global server,hub,clients
 for c in clients:
  if not c.dead:c.close()
 clients=[]
 if hub:hub.close();hub=None
 if server and server.poll() is None:server.stdin.write('stop\n');server.stdin.flush();server.wait(45)
 if server:check(server.returncode==0,'clean shutdown');server=None
 def failure(l):return 'Thread failed' in l or 'Cannot access' in l or ('[Interaction]' in l and ('Exception' in l or 'Error' in l)) or 'QA_FAIL' in l or 'TickThread.ensureTickThread' in l or 'Could not pass event' in l
 check(not any(failure(l) for l in log),'no Folia thread ownership or plugin exception')
def cmd(text,token):
 old=len(log);server.stdin.write(text+'\n');server.stdin.flush();wait(lambda:any(token in l for l in log[old:]),text,40)
def place(c,x,z):cmd(f'interactionqa place {c.name} {x} {z}',f'QA_PLACED {c.name} {x} {z}');time.sleep(.25)
def join(name,mod=True):
 c=hub.connect(name,mod);clients.append(c);check(c.entity is not None,'joined '+name)
 if mod:
  c.expect(READY,b'');c.expect(RULES,bytes([8])+struct.pack('>8d',*[3.0]*8));check(True,'server ready and rule distances '+name)
 return c
def contains(c,needle,kind=None):
 if isinstance(needle,str):needle=needle.encode()
 return any(needle in p and (kind is None or kind in ch) for ch,p in c.events)
def expect(c,needle,label,kind=None):
 try:c.wait(lambda:contains(c,needle,kind),6)
 except Exception:
  print('EVENTS',c.name,[(ch,p[:250]) for ch,p in c.events[-20:]],flush=True);raise
 check(True,label)
def packet(c,kind):return any(kind in ch for ch,p in c.events)
def expectPacket(c,kind,label):
 c.wait(lambda:packet(c,kind),6);check(True,label)
def reset():
 for c in clients:c.clear()
def req(a,b,i):a.custom(REQUEST,uid(b.name).bytes+bytes([i]))
def sync(c,blocked=0,overrides={}):
 body=vi(blocked)+vi(len(overrides))
 for name,(allow,deny) in overrides.items():body+=st(name)+vi(allow)+vi(deny)
 c.custom(SYNC,body);time.sleep(.15)
def gesture(a,b,i,by_command=True):
 if by_command:a.command(ALIASES[i]+' '+b.name)
 else:req(a,b,i)
def success(a,b,i,by_command=True):
 gesture(a,b,i,by_command);expect(a,'interaction.chat.outgoing.'+ACTIONS[i],f'{a.name} {ACTIONS[i]} outgoing');expect(b,'interaction.chat.incoming.'+ACTIONS[i],f'{b.name} {ACTIONS[i]} incoming')
def denial(a,b,i,by_command=True,reason='interaction.incoming.denied'):
 gesture(a,b,i,by_command);expect(a,reason,f'{ACTIONS[i]} denied ({reason})');time.sleep(.15);check(not contains(b,'interaction.chat.incoming.'+ACTIONS[i]),'no disallowed recipient notification')
def serverrule(c,text):
 c.clear();c.command('interaction '+text)
 c.wait(lambda:contains(c,'Правила входящих') or contains(c,'Incoming gesture rules saved'),6);check(True,text+' saved')
def run():
 start(1);a=join('QAActor');b=join('QATarget');r=join('QARemote');q=join('QASecond');v=join('QAVanilla',False)
 for c,x,z in [(a,2016,2016),(b,2016,2018),(r,12016,12016),(q,12016,12018),(v,2018,2016)]:place(c,x,z)
 cmd('interactionqa check QAActor QATarget QARemote','QA_REGIONS QAActor');cmd('interactionqa check QARemote QASecond QAActor','QA_REGIONS QARemote');check(True,'distinct server-owned regions checked');time.sleep(.4);reset()
 denial(a,b,7,False);sync(a);sync(b);sync(r);sync(q);reset()
 for i in range(8):
  reset();gesture(a,b,i,i%2==0);gesture(r,q,i,i%2!=0)
  expect(a,'interaction.chat.outgoing.'+ACTIONS[i],'first region '+ACTIONS[i]+' outgoing')
  expect(b,'interaction.chat.incoming.'+ACTIONS[i],'first region '+ACTIONS[i]+' incoming')
  expect(r,'interaction.chat.outgoing.'+ACTIONS[i],'second region '+ACTIONS[i]+' outgoing')
  expect(q,'interaction.chat.incoming.'+ACTIONS[i],'second region '+ACTIONS[i]+' incoming')
  expectPacket(v,'PARTICLE','vanilla nearby viewer receives particles')
  check(not contains(r,'QAActor') and not contains(a,'QARemote'),'no cross-region gesture chat')
  if i not in (7,):expectPacket(a,'SOUND','sender sound')
  if i in (5,6):expectPacket(b,'TITLE','recipient title')
  time.sleep(.15)
 reset();gesture(a,b,7,True);expect(a,'interaction.cooldown','per-action cooldown');check(not contains(b,'interaction.chat.incoming.thank'),'cooldown blocks recipient')
 a.close();time.sleep(.35);a=join('QAActor');sync(a);place(a,2016,2016);reset();gesture(a,b,7,True);expect(a,'interaction.cooldown','cooldown survives reconnect')
 serverrule(b,'restrict kiss global');serverrule(q,'restrict thank global');time.sleep(7.5)
 reset();denial(a,b,2);reset();denial(r,q,7);serverrule(b,'permit kiss QAActor');reset();success(a,b,2,False)
 time.sleep(.15);sync(b,blocked=1<<0);reset();denial(a,b,0,False)
 sync(b,blocked=1<<0,overrides={'QAActor':(1<<0,0)});reset();success(a,b,0,False)
 sync(b,blocked=1<<4);b.custom(SYNC,b'\xff');time.sleep(.15);reset();denial(a,b,4,False);sync(b)
 reset();denial(a,q,7,True,'interaction.unavailable')
 place(b,2026,2018);reset();denial(a,b,7,True,'interaction.unavailable');place(b,2016,2018)
 cmd('interactionqa hide QAActor QATarget','QA_HIDE QAActor QATarget');reset();denial(a,b,7,False,'interaction.unavailable');cmd('interactionqa show QAActor QATarget','QA_SHOW QAActor QATarget')
 cmd('interactionqa wall QAActor on','QA_WALL on');reset();denial(a,b,7,False,'interaction.unavailable');cmd('interactionqa wall QAActor off','QA_WALL off')
 cmd('interactionqa gamemode QATarget SPECTATOR','QA_MODE QATarget SPECTATOR');reset();denial(a,b,7,True,'interaction.unavailable');cmd('interactionqa gamemode QATarget SURVIVAL','QA_MODE QATarget SURVIVAL')
 cmd('interactionqa mount QATarget toggle','QA_MOUNT QATarget true');reset();success(a,b,7);cmd('interactionqa mount QATarget toggle','QA_MOUNT QATarget false')
 reset();success(v,a,3)
 place(q,2018,2018);reset();success(q,a,3,False)
 serverrule(b,'restrict all global');b.close();time.sleep(.35);b=join('QATarget',False);place(b,2016,2018);reset();denial(a,b,4);stop()
 start(2);a=join('QAActor',False);b=join('QATarget',False);place(a,2016,2016);place(b,2016,2018);reset();denial(a,b,5);serverrule(b,'incoming reset');time.sleep(.15);reset();success(a,b,5);stop();print('QA_DONE',kind,V,checkcount,flush=True)
if __name__=='__main__':
 try:
  D.mkdir(parents=True,exist_ok=True)
  for file in ['server.jar','versions','libraries','cache']:
   if not (D/file).exists():subprocess.check_call(['cp','-a','--reflink=auto',str(cache/f'{kind}-{V}'/file),str(D/file)])
  for file in ['world','world_nether','world_the_end','plugins/Interaction']:shutil.rmtree(D/file,ignore_errors=True)
  (D/'plugins'/'Interaction').mkdir(parents=True,exist_ok=True)
  shutil.copyfile(ROOT/'InteractionQA.jar',D/'plugins/InteractionQA.jar');shutil.copyfile(ROOT.parent/'dist/interaction-folia-1.2.1-universal.jar',D/'plugins/Interaction.jar')
  cfg=(ROOT.parent/'src/main/resources/config.yml').read_text().replace('cooldownSeconds: 30','cooldownSeconds: 10');(D/'plugins/Interaction/config.yml').write_text(cfg)
  (D/'eula.txt').write_text('eula=true\n');(D/'server.properties').write_text(f'server-port={P}\nserver-ip=127.0.0.1\nonline-mode=false\nwhite-list=false\nenforce-whitelist=false\nenforce-secure-profile=false\nlevel-type=minecraft:flat\ngenerate-structures=false\nspawn-protection=0\nview-distance=3\nsimulation-distance=3\nallow-flight=true\nallow-nether=false\nnetwork-compression-threshold=-1\nmax-players=6\nspawn-animals=false\nspawn-monsters=false\ndifficulty=peaceful\n')
  if FOLIA:(D/'config').mkdir(exist_ok=True);(D/'config/paper-global.yml').write_text('threaded-regions:\n  threads: 2\n')
  run()
 except BaseException:
  traceback.print_exc();print('SERVER TAIL',''.join(log[-30:]),flush=True)
  try:stop()
  except BaseException:traceback.print_exc()
  sys.exit(1)

import socket,struct,threading,time,uuid,hashlib,subprocess,pathlib,sys,zlib,json,zipfile,re
ROOT=pathlib.Path(__file__).parent.resolve()
def vi(n):
 n=n&0xffffffff;a=bytearray()
 while n>127:a.append((n&127)|128);n>>=7
 a.append(n);return bytes(a)
def rv(b,i=0):
 n=0
 for j in range(5):
  x=b[i+j];n|=(x&127)<<(7*j)
  if x<128:return n,i+j+1
 raise ValueError('varint too long')
def st(s):b=s.encode();return vi(len(b))+b
def rs(b):n,i=rv(b);return b[i:i+n].decode(),b[i+n:]
def uid(name):return uuid.UUID(bytes=hashlib.md5(('OfflinePlayer:'+name).encode()).digest(),version=3)
REQ='patpat_fgm_support:request_v1'; OPT='patpat_fgm_support:opt_v1'; EFF='patpat_fgm_support:effect_v1'; RED='patpat_fgm_support:reduced_v1'
class Events:
 def __init__(self,name):self.name=name;self.events=[];self.cv=threading.Condition();self.joined=False;self.dead=False;self.entity=None;self.error=None;self.hello=False
 def event(self,ch,d):
  with self.cv:self.events.append((ch,d));self.cv.notify_all()
 def wait(self,pred,timeout=10):
  end=time.monotonic()+timeout
  with self.cv:
   while not pred():
    if self.error:raise RuntimeError(self.name+': '+str(self.error))
    rem=end-time.monotonic()
    if rem<=0:raise TimeoutError(self.name)
    self.cv.wait(rem)
 def count(self,ch,d=None):return sum(c==ch and (d is None or dd==d) for c,dd in self.events)
 def expect(self,ch,d):self.wait(lambda:self.count(ch,d)>0)
 def clear(self):
  with self.cv:self.events.clear()
class OldHub:
 def __init__(self,version,port):
  self.clients={};self.p=subprocess.Popen(['node',str(ROOT/'old-client.js'),str(port),version],stdin=subprocess.PIPE,stdout=subprocess.PIPE,text=True,bufsize=1);threading.Thread(target=self.read,daemon=True).start()
 def send(self,x):self.p.stdin.write(json.dumps(x)+'\n');self.p.stdin.flush()
 def read(self):
  for line in self.p.stdout:
   try:x=json.loads(line);c=self.clients.get(x.get('name'));k=x['kind']
   except Exception:continue
   if not c:continue
   with c.cv:
    if k=='packet':c.events.append((x['channel'],bytes.fromhex(x['data'])))
    elif k=='join':c.entity=x['id'];c.joined=True
    elif k in ('error','end') and not c.dead:c.error=x.get('error')
    c.cv.notify_all()
 def connect(self,name,mod=True):
  c=OldClient(self,name);self.clients[name]=c;self.send(dict(op='connect',name=name,mod=mod));c.wait(lambda:c.joined,30);time.sleep(.4);return c
 def close(self):
  self.send(dict(op='quit'));self.p.wait(5)
class OldClient(Events):
 def __init__(self,hub,name):super().__init__(name);self.hub=hub
 def custom(self,ch,b=b''):self.hub.send(dict(op='send',name=self.name,channel=ch,data=b.hex()))
 def command(self,text):self.hub.send(dict(op='command',name=self.name,command=text))
 def close(self):self.dead=True;self.hub.send(dict(op='close',name=self.name));time.sleep(.3)
class ModernHub:
 def __init__(self,version,port,server,javap):
  self.version=version;self.port=port;self.modern=version.startswith('26.');self.variable=version=='1.21.11';self.POUT='female_gender_mod:clientbound/sync' if self.modern else 'wildfire_gender:sync';self.HIN='female_gender_mod:serverbound/hello' if self.modern else 'wildfire_gender:serverbound/hello';self.HOUT='female_gender_mod:clientbound/hello' if self.modern else 'wildfire_gender:clientbound/hello';self.channels=['interaction:server_rules_v1','interaction:incoming_ready_v1'];self.T={};self.N={}
  jar=next((server/'versions'/version).glob('*.jar'))
  with zipfile.ZipFile(jar) as z:self.protocol=json.loads(z.read('version.json'))['protocol_version']
  for state,f in [('login','login.LoginProtocols'),('config','configuration.ConfigurationProtocols'),('game','game.GameProtocols')]:
   raw=subprocess.check_output([javap,'-p','-c','-classpath',str(jar),'net.minecraft.network.protocol.'+f],text=True);names=re.findall(r'// Field [^\n]*?PacketTypes\.((?:CLIENTBOUND|SERVERBOUND)_[A-Z0-9_]+):',raw)
   for direction in ('CLIENTBOUND','SERVERBOUND'):
    n=[x[len(direction)+1:] for x in names if x.startswith(direction+'_')];self.T[state,direction]={x:i for i,x in enumerate(n)};self.N[state,direction]=n
 def connect(self,name,mod=True):c=ModernClient(self,name,mod);c.wait(lambda:c.joined,30);time.sleep(.4);return c
 def close(self):pass
class ModernClient(Events):
 def __init__(self,h,name,mod):
  super().__init__(name);self.h=h;self.mod=mod;self.state='login';self.s=socket.create_connection(('127.0.0.1',h.port),timeout=10);self.s.settimeout(None);self.lock=threading.Lock();self.compression=None
  self.raw(0,vi(h.protocol)+st('127.0.0.1')+struct.pack('>H',h.port)+vi(2));self.send('HELLO',st(name)+uid(name).bytes);self.thread=threading.Thread(target=self.read,daemon=True);self.thread.start()
 def raw(self,id,payload):
  b=vi(id)+payload
  if self.compression is not None:b=vi(0)+b if len(b)<self.compression else vi(len(b))+zlib.compress(b)
  with self.lock:self.s.sendall(vi(len(b))+b)
 def send(self,name,b=b''):self.raw(self.h.T[self.state,'SERVERBOUND'][name],b)
 def custom(self,ch,b=b''):self.send('CUSTOM_PAYLOAD',st(ch)+b)
 def command(self,text):self.send('CHAT_COMMAND',st(text))
 def readN(self,n):
  b=bytearray()
  while len(b)<n:
   x=self.s.recv(n-len(b))
   if not x:raise EOFError()
   b.extend(x)
  return bytes(b)
 def read(self):
  try:
   while not self.dead:
    l=0
    for j in range(5):
     x=self.readN(1)[0];l|=(x&127)<<(7*j)
     if x<128:break
    b=self.readN(l)
    if self.compression is not None:
     size,i=rv(b);b=zlib.decompress(b[i:]) if size else b[i:]
    id,i=rv(b);p=b[i:];n=self.h.N[self.state,'CLIENTBOUND'][id]
    if n in ('SETUP_COMPRESSION','LOGIN_COMPRESSION'):self.compression=rv(p)[0]
    elif n=='APPLY_OPTIONS':self.send('OPTIONS_APPLIED')
    elif n in ('LOGIN_FINISHED','GAME_PROFILE'):
     self.send('LOGIN_ACKNOWLEDGED');self.state='config';self.send('CLIENT_INFORMATION',st('ru_ru' if self.name=='QATarget' else 'en_us')+bytes([3,0,1,127,1,0,1]+([0] if self.h.protocol>=768 else [])));self.custom('minecraft:brand',st('fabric' if self.mod else 'vanilla'))
    elif n=='SELECT_KNOWN_PACKS':self.send('SELECT_KNOWN_PACKS',b'\x00')
    elif n=='FINISH_CONFIGURATION':self.send('FINISH_CONFIGURATION');self.state='game'
    elif n=='KEEP_ALIVE':self.send('KEEP_ALIVE',p)
    elif n=='PING':self.send('PONG',p)
    elif n=='CUSTOM_PAYLOAD':
     ch,data=rs(p)
     if self.mod and ch=='minecraft:register':
      if self.state=='game':self.custom('minecraft:register','\0'.join(self.h.channels).encode())
     self.event(ch,data)
    elif n=='LOGIN':
     self.entity=struct.unpack('>i',p[:4])[0]
     if self.mod:self.custom('minecraft:register','\0'.join(self.h.channels).encode())
    elif n=='PLAYER_POSITION':
     if self.h.protocol<=767:x,y,z,yaw,pitch=struct.unpack('>3d2f',p[:32]);tid,_=rv(p,33)
     else:tid,i=rv(p);x,y,z,dx,dy,dz,yaw,pitch=struct.unpack('>6d2f',p[i:i+56])
     data=vi(tid)
     if self.h.protocol>=777:data+=struct.pack('>3d2f',x,y,z,yaw,pitch)
     self.send('ACCEPT_TELEPORTATION',data)
     if not self.joined:
      if 'PLAYER_LOADED' in self.h.T['game','SERVERBOUND']:self.send('PLAYER_LOADED')
      with self.cv:self.joined=True;self.cv.notify_all()
    elif n=='CHUNK_BATCH_FINISHED':self.send('CHUNK_BATCH_RECEIVED',struct.pack('>f',20))
    elif any(x in n for x in ('CHAT','PARTICLES','SOUND','TITLE','ACTION_BAR')):self.event(n,p)
    elif 'DISCONNECT' in n:raise RuntimeError('disconnect '+repr(p[:500]))
  except Exception as e:
   with self.cv:
    if not self.dead:self.error=e
    self.cv.notify_all()
 def close(self):
  self.dead=True
  try:self.s.shutdown(socket.SHUT_RDWR);self.s.close()
  except:pass
  self.thread.join(1)

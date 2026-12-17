"""NEXUS: explicit, foreground-only outbound tools. No inbound control server."""
import http.client, ipaddress, json, re, socket, ssl, threading, time
import native_workspace as workspace
import native_identity as identity
from urllib.parse import urlsplit

MAX_REPLY=512*1024
MAX_REQUEST=32*1024
PROTOCOL='2025-11-25'
VERSIONS={PROTOCOL,'2025-06-18','2025-03-26'}
OPENAI='https://api.openai.com/v1/responses'
TOKEN=re.compile(r'[!-~]{1,2048}\Z')
NAME=re.compile(r'[A-Za-z0-9_.-]{1,128}\Z')

class NexusError(ValueError): pass

def require(value,message):
    if not value:raise NexusError(message)

def endpoint(value):
    require(isinstance(value,str) and 1<=len(value)<=500 and all(33<=ord(x)<=126 for x in value),'Enter a public HTTPS endpoint.')
    try:
        p=urlsplit(value);host=p.hostname;port=p.port
        require(p.scheme=='https' and host and not p.username and not p.password and not p.fragment and not p.query and port in (None,443),'Use HTTPS on port 443, without user info, query or fragment.')
        require(re.fullmatch(r'[A-Za-z0-9](?:[A-Za-z0-9.-]{0,251}[A-Za-z0-9])?',host) and '.' in host and not host.endswith(('.local','.internal','.localhost','.home','.lan')),'Enter a public DNS hostname.')
        try:ipaddress.ip_address(host)
        except ValueError:pass
        else:raise NexusError('IP-literal endpoints are not supported.')
        require(not any(x in (p.path or '/').lower() for x in ('\\','%0a','%0d')),'Invalid endpoint path.')
        return host,p.path or '/'
    except (ValueError,TypeError) as e:
        if isinstance(e,NexusError):raise
        raise NexusError('Invalid HTTPS endpoint.') from None

def token(value,optional=False):
    require(isinstance(value,str) and ((optional and value=='') or TOKEN.fullmatch(value)),'Invalid credential format.')
    return value

def public_addresses(host):
    rows=socket.getaddrinfo(host,443,type=socket.SOCK_STREAM)
    require(rows,'Endpoint DNS lookup failed.')
    result=[]
    for fam,kind,proto,_,addr in rows:
        ip=ipaddress.ip_address(addr[0]);base=ip.ipv4_mapped if isinstance(ip,ipaddress.IPv6Address) else None
        check=base or ip
        require(check.is_global and not check.is_multicast and not check.is_reserved and not check.is_loopback and not check.is_link_local and not check.is_unspecified,'Endpoint resolves to a non-public address.')
        # Reject transitional IPv6 prefixes which may encode other destinations.
        if isinstance(ip,ipaddress.IPv6Address):require(ip.sixtofour is None and ip.teredo is None,'Unsupported IPv6 transition address.')
        result.append((fam,kind,proto,addr))
    return result

class PinnedHTTPS(http.client.HTTPSConnection):
    def send(self,data):
        self.guard();return super().send(data)
    def connect(self):
        self.guard()
        # Use the exact validated socket address, not a second DNS lookup. TLS verifies the original DNS name.
        for fam,kind,proto,addr in public_addresses(self.host):
            sock=socket.socket(fam,kind,proto);sock.settimeout(self.timeout)
            try:
                sock.connect(addr);self.sock=self._context.wrap_socket(sock,server_hostname=self.host);self.guard();return
            except NexusError:
                sock.close();self.close();raise
            except OSError:sock.close()
        raise OSError('TLS connection unavailable')

class Session:
    def __init__(self):self._guard=threading.Lock();self._epoch=0;self.mcp=None;self.openai=None;self.last={};self._connections=set();self._workspace_history=[]
    def revoke(self):
        with self._guard:
            self._epoch+=1;self.mcp=None;self.openai=None;self.last.clear();self._workspace_history.clear();connections=list(self._connections)
        for conn in connections:
            try:
                if conn.sock:conn.sock.shutdown(socket.SHUT_RDWR)
            except OSError:pass
            try:conn.close()
            except OSError:pass
    def epoch(self):
        with self._guard:return self._epoch
    def alive(self,epoch):require(epoch==self.epoch(),'NEXUS session ended. Reauthorize in the foreground.')
    def configure(self,kind,value,credential,epoch):
        if kind=='mcp':endpoint(value);state={'url':value,'token':token(credential,True),'session':'','version':PROTOCOL,'tools':{},'seq':0}
        else:
            require(isinstance(value,str) and NAME.fullmatch(value),'Enter a valid OpenAI API model ID.')
            state={'model':value,'token':token(credential)}
        with self._guard:
            require(epoch==self._epoch,'NEXUS session ended.')
            setattr(self,kind,state)
            if kind=='openai':self._workspace_history.clear()
    def status(self):
        with self._guard:return {'mcp_configured':self.mcp is not None,'openai_configured':self.openai is not None,'mcp_ready':bool(self.mcp and self.mcp.get('ready')),'last':dict(self.last)}
    def request(self,url,credential,body,epoch,extra=None,notification=False,rpc_id=None):
        self.alive(epoch);host,path=endpoint(url);raw=json.dumps(body,ensure_ascii=True,allow_nan=False).encode();require(len(raw)<=MAX_REQUEST,'NEXUS request too large.')
        headers={'Content-Type':'application/json','Accept':'application/json, text/event-stream','User-Agent':'GENESIS-NEXUS/6.2'}
        if credential:headers['Authorization']='Bearer '+credential
        if extra:headers.update(extra)
        conn=PinnedHTTPS(host,443,timeout=12,context=ssl.create_default_context());deadline=time.monotonic()+35;conn.guard=lambda:self.alive(epoch)
        with self._guard:
            require(epoch==self._epoch,'NEXUS session ended.');self._connections.add(conn)
        try:
            conn.request('POST',path,body=raw,headers=headers);self.alive(epoch);response=conn.getresponse();code=response.status
            require(code in (200,202,204),f'NEXUS endpoint HTTP {code}. Check endpoint, credential, quota or server permissions. No redirect followed.')
            sid=response.getheader('Mcp-Session-Id','');require(not sid or TOKEN.fullmatch(sid),'Invalid MCP session identifier.')
            if notification:require(code in (202,204),'MCP notification not accepted.');return {},sid
            require(code==200,'Endpoint returned no result.')
            ctype=response.getheader('Content-Type','').split(';')[0].strip().lower()
            require(ctype in ('application/json','text/event-stream'),'Unexpected endpoint response type.')
            if ctype=='text/event-stream':
                require(rpc_id is not None,'Unexpected streaming response.');total=0;parts=[];result=None
                while time.monotonic()<deadline:
                    self.alive(epoch);line=response.readline(MAX_REPLY+1);total+=len(line);require(total<=MAX_REPLY,'MCP reply exceeded limit.')
                    if not line:break
                    if line.startswith(b'data:'):parts.append(line[5:].strip())
                    elif not line.strip() and parts:
                        msg=json.loads(b'\n'.join(parts));parts=[]
                        if isinstance(msg,dict) and msg.get('id')==rpc_id and 'method' not in msg:result=msg;break
                require(result is not None,'No matching MCP response. Server requests/notifications are not executed.')
            else:
                chunks=[];size=0
                while True:
                    self.alive(epoch);require(time.monotonic()<deadline,'NEXUS response deadline reached.')
                    part=response.read1(min(8192,MAX_REPLY+1-size))
                    if not part:break
                    size+=len(part);require(size<=MAX_REPLY,'NEXUS response exceeded limit.');chunks.append(part)
                result=json.loads(b''.join(chunks))
            self.alive(epoch);require(isinstance(result,dict),'Invalid endpoint response.');return result,sid
        except NexusError:raise
        except (OSError,http.client.HTTPException,ValueError,UnicodeError):raise NexusError('NEXUS connection or response failed. Check service and internet. Remote execution may have occurred; do not retry writes blindly.') from None
        finally:
            conn.close()
            with self._guard:self._connections.discard(conn)
    def rpc(self,state,method,params,epoch,notification=False):
        state['seq']+=1;ident=state['seq'];body={'jsonrpc':'2.0','method':method,'params':params}
        if not notification:body['id']=ident
        headers={}
        if method!='initialize':headers['MCP-Protocol-Version']=state['version']
        if state['session']:headers['Mcp-Session-Id']=state['session']
        obj,sid=self.request(state['url'],state['token'],body,epoch,headers,notification,None if notification else ident)
        if notification:return {}
        require(obj.get('jsonrpc')=='2.0' and type(obj.get('id')) is int and obj['id']==ident and 'method' not in obj and 'error' not in obj and isinstance(obj.get('result'),dict),'MCP returned an error or invalid response.')
        if sid:
            require(not state['session'] or sid==state['session'],'MCP session changed unexpectedly. Reconnect.')
            state['session']=sid
        return obj['result']
    def list_tools(self,epoch):
        s=self.mcp;require(s is not None,'Configure MCP first.');self.alive(epoch)
        s['tools']={}
        if not s.get('ready'):
            s['session']='';s['version']=PROTOCOL
            r=self.rpc(s,'initialize',{'protocolVersion':PROTOCOL,'capabilities':{},'clientInfo':{'name':'GENESIS Nexus','version':'6.1.0'}},epoch)
            require(r.get('protocolVersion') in VERSIONS and isinstance(r.get('capabilities'),dict) and 'tools' in r['capabilities'],'Server does not advertise a supported MCP tool protocol.')
            s['version']=r['protocolVersion'];self.rpc(s,'notifications/initialized',{},epoch,True);s['ready']=True
        cursor=None;seen=set();found={}
        for _ in range(3):
            r=self.rpc(s,'tools/list',{'cursor':cursor} if cursor else {},epoch);items=r.get('tools');require(isinstance(items,list),'Invalid MCP tool list.')
            for t in items:
                require(isinstance(t,dict) and isinstance(t.get('name'),str) and NAME.fullmatch(t['name']) and isinstance(t.get('inputSchema'),dict),'Unsupported MCP tool metadata.')
                require(t['name'] not in found,'Duplicate MCP tool name.');found[t['name']]={'name':t['name'],'description':str(t.get('description',''))[:1000],'inputSchema':t['inputSchema']}
                require(len(found)<=64,'Too many MCP tools; use a smaller server scope.')
            cursor=r.get('nextCursor');
            if not cursor:break
            require(isinstance(cursor,str) and len(cursor)<=1024 and cursor not in seen,'Invalid MCP list cursor.');seen.add(cursor)
        require(not cursor,'MCP tool list exceeds three pages; use a smaller server scope.')
        self.alive(epoch);s['tools']=found;return list(found.values())
    def call_tool(self,name,arguments,epoch):
        s=self.mcp;require(s is not None and s.get('ready') and name in s['tools'],'List tools and choose an advertised tool first.')
        require(isinstance(arguments,dict),'Tool arguments must be a JSON object.')
        r=self.rpc(s,'tools/call',{'name':name,'arguments':arguments},epoch)
        # Render as inert text, never as commands; binary/audio/image data are not interpreted.
        out=[]
        for item in r.get('content',[]) if isinstance(r.get('content'),list) else []:
            if isinstance(item,dict) and item.get('type')=='text' and isinstance(item.get('text'),str):out.append(item['text'])
        if not out and isinstance(r.get('structuredContent'),dict):out.append(json.dumps(r['structuredContent'],ensure_ascii=False))
        return {'answer':('Tool reported an error.\n' if r.get('isError') else 'Remote tool returned a result.\n')+ ('\n'.join(out)[:16000] or '[No supported text output]'),'origin':'External MCP result · untrusted · not automatically executed or saved'}
    def clear_workspace(self):
        with self._guard:self._workspace_history.clear()
    def ask_workspace(self,text,mode,epoch):
        mode=workspace.mode(mode)
        require(isinstance(text,str) and 1<=len(text.strip())<=2000,'Enter 1–2000 characters.')
        with self._guard:
            require(epoch==self._epoch,'NEXUS session ended.')
            previous=list(self._workspace_history) if mode!='research' else []
        instructions=workspace.BRIEF if mode=='development' else identity.model_prompt()+'External reasoning mode. Be accurate and explicit about uncertainty. No private device access or executed tools without evidence. Answer in the owner’s language (German or English) unless asked otherwise. Check calculations and consistency.'
        # Only exchanges already sent in this foreground session, same selected mode.
        history=[(q,a) for m,q,a in previous if m==mode][-3:]
        items=[]
        for q,a in history:items.extend([{'role':'user','content':q},{'role':'assistant','content':a}])
        items.append({'role':'user','content':text})
        while len(items)>1 and len(json.dumps(items,ensure_ascii=True).encode())>21000:del items[:2]
        result=self.ask_openai(text,mode=='research',epoch,workspace_input=items,instructions=instructions)
        if mode!='research' and not result['incomplete']:
            from native_evolution import response_problem
            if not response_problem(result['answer']):
                with self._guard:
                    require(epoch==self._epoch,'NEXUS session ended.')
                    self._workspace_history.append((mode,text,result['answer'][:2000]));del self._workspace_history[:-3]
        return result
    def ask_openai(self,text,web,epoch,workspace_input=None,instructions=None):
        s=self.openai;require(s is not None,'Configure OpenAI first.');require(isinstance(text,str) and 1<=len(text.strip())<=6000,'Enter 1–6000 characters.')
        body={'model':s['model'],'input':text,'instructions':identity.model_prompt()+'External reasoning mode. Answer in the owner’s language (German or English) unless asked otherwise. Answer accurately, state uncertainty, distinguish verified sources from claims. Do not claim access to private device data or executed tools without evidence.','store':False,'max_output_tokens':1600}
        if workspace_input is not None:body.update(input=workspace_input,instructions=instructions,max_output_tokens=4096)
        if web:body.update(tools=[{'type':'web_search'}],max_tool_calls=3)
        start=time.monotonic();r,_=self.request(OPENAI,s['token'],body,epoch);require(r.get('status') in ('completed','incomplete') and isinstance(r.get('output'),list),'OpenAI did not return a usable response.')
        texts=[];urls=[];search_seen=False
        for item in r['output']:
            if not isinstance(item,dict):continue
            if item.get('type')=='web_search_call' and item.get('status')=='completed':search_seen=True
            if item.get('type')!='message':continue
            for c in item.get('content',[]):
                if not isinstance(c,dict):continue
                if c.get('type') in ('output_text','refusal'):
                    val=c.get('text') if c.get('type')=='output_text' else c.get('refusal')
                    if isinstance(val,str):texts.append(val)
                    for a in c.get('annotations',[]):
                        if isinstance(a,dict) and a.get('type')=='url_citation' and isinstance(a.get('url'),str) and a['url'].startswith(('https://','http://')) and len(a['url'])<=1000 and a['url'] not in urls:urls.append(a['url'])
        require(texts,'OpenAI returned no displayable text.');full_answer='\n'.join(texts);answer=full_answer[:11000] if workspace_input is not None else full_answer[:18000]
        if urls:answer+='\n\nProvider-reported sources:\n'+'\n'.join(urls[:15])
        incomplete=r['status']=='incomplete' or (workspace_input is not None and (len(full_answer)>11000 or len(answer)>14960))
        if workspace_input is not None:answer=answer[:14960]
        if incomplete:answer+='\n\n[Incomplete response]'
        self.alive(epoch);return {'answer':answer,'origin':'OpenAI API · '+('search reported; verify sources' if search_seen else 'no completed web search reported')+' · '+str(round(time.monotonic()-start,1))+' s','incomplete':incomplete,'search_reported':search_seen}

SESSION=Session()

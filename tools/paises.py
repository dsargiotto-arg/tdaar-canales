import json,re,subprocess,concurrent.futures as cf
C=[('es','España'),('mx','México'),('cl','Chile'),('uy','Uruguay'),('py','Paraguay'),('bo','Bolivia'),('pe','Perú'),('co','Colombia'),('ec','Ecuador'),('ve','Venezuela'),('br','Brasil'),('us','Estados Unidos'),('pt','Portugal'),('it','Italia'),('fr','Francia'),('de','Alemania'),('gb','Reino Unido'),('cr','Costa Rica'),('pa','Panamá'),('do','Rep. Dominicana'),('gt','Guatemala'),('sv','El Salvador'),('hn','Honduras'),('ni','Nicaragua'),('cu','Cuba')]
pay=re.compile(r'(?i)\b(hbo|espn|fox|disney|discovery|amc|tnt|star|cinemax|paramount|mtv|nickelodeon|nick|beIN|sky|dazn|canal\+|movistar|directv|warner|axn|sony|universal|lifetime|a&e|history|national geographic|cartoon|tooncast|eurosport|premier|netflix|prime|apple|tyc|win sports|claro|tigo|xxx|adult|playboy|sex|erotic|porn|hot )')
bad_grp=re.compile(r'(?i)xxx|adult')
cand=[]
for cc,nm in C:
    t=subprocess.run(['curl','-s','-L','-m','60',f'https://iptv-org.github.io/iptv/countries/{cc}.m3u'],capture_output=True).stdout.decode('utf-8','ignore').splitlines()
    i=0; n=0
    while i<len(t):
        l=t[i]
        if l.startswith('#EXTINF'):
            name=l.split(',',1)[1].strip(); grp=(re.search(r'group-title="([^"]*)"',l) or [None,''])[1]
            logo=(re.search(r'tvg-logo="([^"]*)"',l) or [None,''])[1]
            j=i+1; skip=False
            while j<len(t) and t[j].startswith('#'):
                if re.search(r'http-referrer|http-user-agent',t[j]): skip=True
                j+=1
            url=t[j] if j<len(t) else ''
            i=j
            if 'http-user-agent' in l or 'http-referrer' in l: skip=True
            host=re.sub(r'^https?://([^/]+).*',r'\1',url)
            if not url.startswith('http') or re.match(r'^\d+\.\d+\.\d+\.\d+',host) or skip: i+=1; continue
            clean=re.sub(r'\s*\((?:\d+[pi])\)','',name); clean=re.sub(r'\s*\[.*?\]','',clean).strip()
            if pay.search(clean) or bad_grp.search(grp) or 'Geo-blocked' in name: i+=1; continue
            cand.append((cc,nm,clean,url,logo))
        i+=1
print('candidatos',len(cand))
def test(c):
    cc,nm,name,url,logo=c
    try:
        o=subprocess.run(['curl','-s','-m','12','-L','-A','Mozilla/5.0','--max-filesize','300000','-o','-',url],capture_output=True,timeout=20).stdout[:200]
    except Exception: return None
    return c if o.lstrip().startswith(b'#EXTM3U') else None
with cf.ThreadPoolExecutor(20) as ex: ok=[x for x in ex.map(test,cand) if x]
print('ok',len(ok))
out=[]; per={}
order={cc:i for i,(cc,_) in enumerate(C)}
seen=set()
for cc,nm,name,url,logo in sorted(ok,key=lambda x:(order[x[0]],x[2].lower())):
    if per.get(cc,0)>=45: continue
    key=(cc,name.lower())
    if key in seen: continue
    seen.add(key); per[cc]=per.get(cc,0)+1
    e={"name":f"{nm} · {name}","sources":[{"k":"hls","v":url}]}
    if logo.startswith('http'): e['logo']=logo
    out.append(e)
print(per)
d=json.load(open('app/src/main/assets/channels.json',encoding='utf-8'))
d['paises']=out; d['version']=4
json.dump(d,open('app/src/main/assets/channels.json','w',encoding='utf-8'),ensure_ascii=False,indent=1)
print(len(out))

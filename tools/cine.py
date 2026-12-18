import json,re,subprocess,concurrent.futures as cf
def m3u(u):
    t=subprocess.run(['curl','-s','-L','-m','60',u],capture_output=True).stdout.decode('utf-8','ignore').splitlines()
    out=[];i=0
    while i<len(t):
        if t[i].startswith('#EXTINF'):
            l=t[i]; name=l.split(',',1)[1].strip(); j=i+1; ref=False
            while j<len(t) and t[j].startswith('#'):
                if re.search('http-referrer|http-user-agent',t[j]): ref=True
                j+=1
            if 'http-referrer' in l or 'http-user-agent' in l: ref=True
            url=t[j].strip() if j<len(t) else ''
            logo=(re.search(r'tvg-logo="([^"]*)"',l) or [0,''])[1]
            out.append((name,url,logo,ref)); i=j
        i+=1
    return out
base='https://iptv-org.github.io/iptv/'
spa={u for _,u,_,_ in m3u(base+'languages/spa.m3u')}
pay=re.compile(r'(?i)\b(hbo|espn|fox|disney|discovery|amc|tnt|star|cinemax|paramount|mtv|nickelodeon|beIN|sky|dazn|canal\+|movistar|directv|warner|axn|sony|universal|lifetime|a&e|history|cartoon|eurosport|premier|netflix|prime|apple|tyc|win sports|claro|tigo|xxx|adult|playboy|sex|erotic|porn|hot|golf channel|nba|nfl|mlb|ufc|wwe|f1|formula)\b')
cats={'Películas':['movies','classic'],'Series y comedia':['series','comedy'],'Deportes':['sports']}
cand=[];seen=set()
for cat,names in cats.items():
    for n in names:
        for name,url,logo,ref in m3u(base+f'categories/{n}.m3u'):
            if url in seen or url not in spa or ref or not url.startswith('http'): continue
            host=re.sub(r'^https?://([^/]+).*',r'\1',url)
            clean=re.sub(r'\s*\((?:\d+[pi])\)|\s*\[.*?\]','',name).strip()
            if re.match(r'^\d+\.\d+\.\d+\.\d+',host) or pay.search(clean) or 'Geo-blocked' in name: continue
            seen.add(url); cand.append((cat,clean,url,logo))
print('candidatos',len(cand))
def test(c):
    try:
        o=subprocess.run(['curl','-s','-m','12','-L','-A','Mozilla/5.0','--max-filesize','300000','-o','-',c[2]],capture_output=True,timeout=20).stdout[:200]
    except Exception: return None
    return c if o.lstrip().startswith(b'#EXTM3U') else None
with cf.ThreadPoolExecutor(16) as ex: ok=[x for x in ex.map(test,cand) if x]
print('ok',len(ok))
out=[];names=set()
for cat,name,url,logo in sorted(ok,key=lambda x:(x[0],x[1].lower())):
    if (cat,name.lower()) in names: continue
    names.add((cat,name.lower()))
    e={'name':f'{cat} · {name}','label':name,'country':cat,'sources':[{'k':'hls','v':url}]}
    if logo.startswith('http'): e['logo']=logo
    out.append(e)
p='app/src/main/assets/channels.json'
d=json.load(open(p,encoding='utf-8')); d['cine']=out; d['version']=7
json.dump(d,open(p,'w',encoding='utf-8'),ensure_ascii=False,indent=1)
import collections; print(collections.Counter(x['country'] for x in out))
for x in out[:80]: print(x['name'])

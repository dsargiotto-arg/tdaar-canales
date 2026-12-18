import json,subprocess,re,concurrent.futures as cf
p='app/src/main/assets/channels.json'
d=json.load(open(p,encoding='utf-8'))
def get(u):
    try: return json.loads(subprocess.run(['curl','-s','-m','60',u],capture_output=True).stdout.decode('utf-8','ignore'))
    except Exception: return []
def genre(tags,name):
    t=(tags or '').lower()+' '+name.lower()
    R=[('Años 70',r'\b70s\b|1970|seventies'),('Años 80',r'\b80s\b|1980|eighties'),('Años 90',r'\b90s\b|1990|nineties'),
       ('Country',r'country|bluegrass'),('Jazz',r'jazz|blues|swing'),('Clásica',r'classical|classic fm|orchestra|opera|clásica'),
       ('Rock',r'rock|metal|punk|alternative|indie'),('Dance y electrónica',r'dance|electro|house|techno|trance|edm|chill|ambient|lounge'),
       ('Hip hop y R&B',r'hip.?hop|rap\b|r&b|rnb|urban'),('Noticias y charla',r'news|talk|noticias|politic|public radio|sport|deporte|bbc'),
       ('Oldies y clásicos',r'oldies|classic hits|golden|gold\b|vinyl|nostalgia'),('Pop y hits',r'pop|hits|top 40|top40|contemporary|variety'),
       ('Latina',r'latin|salsa|cumbia|reggaeton|tropical|merengue|bachata|ranchera|regional')]
    for g,rx in R:
        if re.search(rx,t): return g
    return 'Otros'
byc={}
for x in d['mundo']: byc.setdefault(x['cc'].upper(),[]).append(x)
def work(cc):
    st=get(f'https://de1.api.radio-browser.info/json/stations/search?countrycode={cc}&hidebroken=true&order=votes&reverse=true&limit=500')
    m={s['name'].strip().lower():s.get('tags','') for s in st}
    for x in byc[cc]: x['genre']=genre(m.get(x['label'].strip().lower(),''),x['label'])
with cf.ThreadPoolExecutor(6) as ex: list(ex.map(work,[c for c in byc if len(c)==2]))
for x in byc.get('INT',[]): x['genre']='Otros'
# radios dedicadas a los 70 (US, GB, + otros)
have={x['name'].lower() for x in d['mundo']}
def ok(s):
    try:
        o=subprocess.run(['curl','-s','-m','10','-L','-A','Mozilla/5.0','-r','0-2000','-o','-','-w','%{http_code}',s['url_resolved']],capture_output=True,timeout=15).stdout
        return s if o and not o.lstrip().startswith(b'<') and o[-3:] in (b'200',b'206') else None
    except Exception: return None
NAMES={'US':'Estados Unidos','GB':'Reino Unido','ES':'España','MX':'México','FR':'Francia','IT':'Italia','DE':'Alemania','BR':'Brasil','CA':'Canadá','NL':'Países Bajos'}
add=0
for cc,nm in NAMES.items():
    st=get(f'https://de1.api.radio-browser.info/json/stations/search?tag=70s&countrycode={cc}&hidebroken=true&order=votes&reverse=true&limit=30')
    st=[s for s in st if s['url_resolved'].startswith('http') and s.get('codec','').upper() in ('MP3','AAC','AAC+','')]
    with cf.ThreadPoolExecutor(10) as ex: good=[s for s in ex.map(ok,st) if s]
    n=0
    for s in good:
        full=f"{s['name'].strip()} · {cc}"
        if full.lower() in have or len(s['name'].strip())<2: continue
        have.add(full.lower()); n+=1
        e={'name':full,'label':s['name'].strip(),'country':nm,'cc':cc.lower(),'genre':'Años 70','sources':[{'k':'audio','v':s['url_resolved']}]}
        if (s.get('favicon') or '').startswith('http'): e['logo']=s['favicon']
        d['mundo'].append(e)
        if n>=8: break
    add+=n; print(cc,n)
d['version']=6
json.dump(d,open(p,'w',encoding='utf-8'),ensure_ascii=False,indent=1)
import collections
for c in ['US','GB']:
    print(c,collections.Counter(x.get('genre') for x in d['mundo'] if x['cc']==c.lower()).most_common())

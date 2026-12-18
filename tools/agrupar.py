import json,subprocess,concurrent.futures as cf
p='app/src/main/assets/channels.json'
d=json.load(open(p,encoding='utf-8'))
NAMES={'ES':'España','MX':'México','US':'Estados Unidos','GB':'Reino Unido','UY':'Uruguay','CL':'Chile','CO':'Colombia','BR':'Brasil','FR':'Francia','IT':'Italia','DE':'Alemania','IN':'India','PE':'Perú','PT':'Portugal','PY':'Paraguay','BO':'Bolivia','EC':'Ecuador','VE':'Venezuela','JP':'Japón','CA':'Canadá','NL':'Países Bajos','CH':'Suiza','TR':'Turquía','CN':'China','RU':'Rusia','FI':'Finlandia','AT':'Austria','PL':'Polonia','IR':'Irán','TW':'Taiwán','INT':'Internacional','CR':'Costa Rica','PA':'Panamá','DO':'Rep. Dominicana','GT':'Guatemala','SV':'El Salvador','HN':'Honduras','NI':'Nicaragua','CU':'Cuba','AR':'Argentina'}
# radios en inglés EE.UU. y Reino Unido
have={x['name'].lower() for x in d['mundo']}
def fetch(cc):
    u=f'https://de1.api.radio-browser.info/json/stations/search?countrycode={cc}&hidebroken=true&order=votes&reverse=true&limit=150'
    return json.loads(subprocess.run(['curl','-s','-m','60',u],capture_output=True).stdout.decode('utf-8','ignore'))
def ok(s):
    try:
        o=subprocess.run(['curl','-s','-m','10','-L','-A','Mozilla/5.0','-r','0-2000','-o','-','-w','%{http_code}',s['url_resolved']],capture_output=True,timeout=15).stdout
        return s if o and not o.lstrip().startswith(b'<') and o[-3:] in (b'200',b'206') else None
    except Exception: return None
add=0
for cc in ['US','GB']:
    c=[s for s in fetch(cc) if s['url_resolved'].startswith('http') and s.get('lastcheckok')==1 and 'english' in (s.get('language') or '').lower() or (s.get('language','')=='' and cc in('US','GB'))]
    c=[s for s in c if s['url_resolved'].startswith('http') and s.get('codec','').upper() in ('MP3','AAC','AAC+','')]
    with cf.ThreadPoolExecutor(16) as ex: good=[x for x in ex.map(ok,c[:120]) if x]
    n=0
    for s in good:
        nm=f"{s['name'].strip()} · {cc}"
        if nm.lower() in have or len(s['name'].strip())<2: continue
        have.add(nm.lower())
        e={'name':nm,'sources':[{'k':'audio','v':s['url_resolved']}]}
        if (s.get('favicon') or '').startswith('http'): e['logo']=s['favicon']
        d['mundo'].append(e); n+=1
        if n>=40: break
    add+=n; print(cc,n)
# país / etiqueta
for x in d['mundo']:
    lab,_,code=x['name'].rpartition(' · ')
    if not lab: lab,code=x['name'],'INT'
    code=code.strip().upper()
    x['label']=lab; x['country']=NAMES.get(code,code); x['cc']=code.lower()
inv={v:k for k,v in NAMES.items()}
for x in d['paises']:
    pais,_,lab=x['name'].partition(' · ')
    x['label']=lab; x['country']=pais; x['cc']=inv.get(pais,'').lower()
d['version']=5
json.dump(d,open(p,'w',encoding='utf-8'),ensure_ascii=False,indent=1)
import collections
print(collections.Counter(x['country'] for x in d['mundo']).most_common(6), len(d['mundo']))

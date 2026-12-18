import json,re,sys
ch=json.load(open('chans.json',encoding='utf-8')); lg=json.load(open('logos.json',encoding='utf-8'))
logo={}
for l in lg:
    logo.setdefault(l['channel'],[]).append(l)
def pick(cid):
    L=logo.get(cid)
    if not L: return None
    L=sorted(L,key=lambda x:(x.get('format')!='PNG', -(x.get('width') or 0)))
    return L[0]['url']
want={'TN - Todo Noticias':['TN','Todo Noticias'],'C5N':['C5N'],'A24':['A24'],'LN+':['LN+','La Nación Más','LN Plus'],'Canal 26':['Canal 26'],'Crónica TV':['Crónica TV','Cronica TV'],
'Telefe':['Telefe'],'Telefe Noticias':['Telefe Noticias'],'El Trece':['El Trece'],'El Nueve':['El Nueve','Canal 9'],'América TV':['América TV','America TV'],'TV Pública (Canal 7)':['TV Pública','Televisión Pública','TV Publica'],
'Infobae TV':['Infobae'],'Luzu TV':['Luzu'],'Olga':['Olga'],'El Garage TV':['El Garage','Garage'],'Canal Rural':['Canal Rural'],'Chacra TV':['Chacra'],'CNN en Español':['CNN en Español','CNN Latinoamérica','CNN en Espanol'],
'DW en Español':['DW Español','DW en Español','DW Espanol'],'France 24 Español':['France 24 Español','France 24 Espanol'],'RTVE 24H (España)':['24 Horas','Canal 24 Horas'],
'NTN24':['NTN24'],'Noticias Caracol':['Noticias Caracol'],'Latina Noticias':['Latina Noticias','Latina'],'Más Milenio':['Milenio'],'N+ Foro':['Foro TV','N+ Foro'],'Azteca Noticias':['Azteca Noticias'],'Telemadrid':['Telemadrid'],'Euronews Español':['Euronews Español','euronews Spanish','Euronews Spanish'],'Canal Sur':['Canal Sur'],'Canal RCN':['Canal RCN','RCN']}
out={}
for k,names in want.items():
    best=None
    for n in names:
        for c in ch:
            nm=[c['name']]+c.get('alt_names',[])
            if any(x.lower()==n.lower() for x in nm) and c['id'] in logo and not c.get('closed'):
                best=(c['id'],pick(c['id'])); 
                if c['country'] in('AR','ES','CO','MX','PE','INT','DE','FR','US'): break
        if best: break
    out[k]=best; print(k,'->',best)
json.dump({k:(v[1] if v else None) for k,v in out.items()},open('logos_map.json','w'),indent=1)

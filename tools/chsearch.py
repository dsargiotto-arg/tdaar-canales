import re,subprocess,urllib.parse,json,sys
def search(q):
    u="https://www.youtube.com/results?search_query="+urllib.parse.quote(q)+"&sp=EgIQAg%253D%253D"
    h=subprocess.run(['curl','-s','-m','25','-L','-A','Mozilla/5.0','-H','Accept-Language: es-AR','-H','Cookie: CONSENT=YES+1; SOCS=CAI',u],capture_output=True).stdout.decode('utf-8','ignore')
    m=re.search(r'var ytInitialData = (\{.*?\});</script>',h,re.S)
    res=[]
    if not m: return res
    d=json.loads(m.group(1))
    def walk(o):
        if isinstance(o,dict):
            if 'channelRenderer' in o:
                c=o['channelRenderer']; t=c.get('title',{}).get('simpleText','')
                th=c.get('thumbnail',{}).get('thumbnails',[])
                if th:
                    u=th[-1]['url']; u='https:'+u if u.startswith('//') else u
                    res.append((t,re.sub(r'=s\d+.*$','=s400',u)))
            for x in o.values(): walk(x)
        elif isinstance(o,list):
            for x in o: walk(x)
    walk(d); return res
for q in ["Vorterix","Los 40 Argentina","Nacional Rock 93.7","DSports Radio","107.9 El Observador","FM La Patriada"]:
    print(q,'=>',search(q)[:3])

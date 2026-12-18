import re,json,subprocess
def page(tab):
    import urllib.request
    r=urllib.request.Request(f'https://www.youtube.com/@emint360/{tab}',headers={'User-Agent':'Mozilla/5.0','Accept-Language':'es-AR,es;q=0.9','Cookie':'CONSENT=YES+1; SOCS=CAI'})
    return urllib.request.urlopen(r,timeout=40).read().decode('utf-8')
out={}
for tab in ['videos','shorts']:
    h=page(tab); m=re.search(r'var ytInitialData = (\{.*?\});</script>',h,re.S); d=json.loads(m.group(1)); res=[]
    def walk(o):
        if isinstance(o,dict):
            vid=o.get('videoId')
            if vid and len(vid)==11:
                t=o.get('title')
                if isinstance(t,dict):
                    t=t.get('simpleText') or ''.join(r.get('text','') for r in t.get('runs',[]))
                    if t and vid not in [r[0] for r in res]: res.append((vid,t))
            if 'shortsLockupViewModel' in o:
                sl=o['shortsLockupViewModel']; vid=sl.get('onTap',{}).get('innertubeCommand',{}).get('reelWatchEndpoint',{}).get('videoId'); t=sl.get('overlayMetadata',{}).get('primaryText',{}).get('content')
                if vid and t and vid not in [r[0] for r in res]: res.append((vid,t))
            if 'lockupViewModel' in o:
                lv=o['lockupViewModel']; vid=lv.get('contentId'); t=lv.get('metadata',{}).get('lockupMetadataViewModel',{}).get('title',{}).get('content')
                if vid and t and len(vid)==11 and vid not in [r[0] for r in res]: res.append((vid,t))
            for x in o.values(): walk(x)
        elif isinstance(o,list):
            for x in o: walk(x)
    walk(d); out[tab]=res; print(tab,len(res),[r[1].encode('ascii','replace').decode()[:50] for r in res[:3]])
json.dump(out,open('podlist.json','w',encoding='utf-8'),ensure_ascii=False)

import json,re,sys,urllib.request
out={}
for mod in ["demorag","document-streaming-ingestion-service"]:
    for line in open(sys.argv[1]+"/"+mod+"/deps.txt",encoding="utf-8"):
        m=re.match(r"\s*([^:\s]+):([^:]+):jar:([^:]+):(\w+)",line)
        if m: out.setdefault((m[1],m[2],m[3]),set()).add(mod)
keys=sorted(out)
q={"queries":[{"package":{"ecosystem":"Maven","name":f"{g}:{a}"},"version":v} for g,a,v in keys]}
req=urllib.request.Request("https://api.osv.dev/v1/querybatch",data=json.dumps(q).encode(),headers={"Content-Type":"application/json","User-Agent":"m0-assessment"})
res=json.load(urllib.request.urlopen(req,timeout=60))["results"]
rows=[]
for (g,a,v),r in zip(keys,res):
    ids=[x["id"] for x in r.get("vulns",[])]
    if ids: rows.append((f"{g}:{a}:{v}",sorted(out[(g,a,v)]),ids))
print(len(keys),"artifacts checked;",len(rows),"with advisories")
for r in rows: print(r[0],"|",",".join(r[1]),"|",len(r[2]),"|"," ".join(r[2][:8]))

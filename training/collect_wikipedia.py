"""Bounded Wikimedia API collector; no hidden tabs or bypassing limits."""
import argparse, asyncio, re
from pathlib import Path
import aiohttp
API="https://en.wikipedia.org/w/api.php"
HEADERS={"User-Agent":"JellyAI-Sea-2.0 educational prototype"}

async def fetch(session, sem, title):
    async with sem:
        params={"action":"query","prop":"extracts","explaintext":1,"titles":title,"format":"json","redirects":1}
        try:
            async with session.get(API,params=params,timeout=aiohttp.ClientTimeout(total=30)) as r:
                r.raise_for_status(); data=await r.json()
            page=next(iter(data["query"]["pages"].values()))
            body=re.sub(r"\s+"," ",page.get("extract","")).strip()
            return page.get("title",title),body
        except Exception as e:
            print("Skipped",title,str(e)); return title,""

async def main(limit, concurrency, out):
    out.mkdir(parents=True,exist_ok=True)
    async with aiohttp.ClientSession(headers=HEADERS,connector=aiohttp.TCPConnector(limit=concurrency)) as s:
        params={"action":"query","list":"allpages","aplimit":min(limit,500),"format":"json"}
        async with s.get(API,params=params) as r:
            r.raise_for_status(); listing=await r.json()
        sem=asyncio.Semaphore(concurrency)
        results=await asyncio.gather(*(fetch(s,sem,x["title"]) for x in listing["query"]["allpages"]))
    saved=0
    for title,body in results:
        if len(body)<300: continue
        name=re.sub(r"[^a-zA-Z0-9_-]+","_",title)[:80]
        (out/(name+".txt")).write_text(body,encoding="utf-8"); saved+=1
    print(f"Saved {saved} pages. This bounded run does not fetch a million pages.")
if __name__=="__main__":
    p=argparse.ArgumentParser(); p.add_argument("--limit",type=int,default=100)
    p.add_argument("--concurrency",type=int,default=4); p.add_argument("--out",type=Path,default=Path("training/data"))
    a=p.parse_args(); asyncio.run(main(a.limit,a.concurrency,a.out))

"""Produce a single versioned notice set for both platforms. No network I/O."""
from pathlib import Path
import json, hashlib, time

REVISION='2026-12-18.1'
PUBLISHER='NBS — No Bloat Software'

def data():
    root=Path(__file__).resolve().parent
    if (root/'legal.json').is_file():
        return json.loads((root/'legal.json').read_text('utf-8'))
    src=root.parent
    terms={n:(src/'legal'/f'{n}.txt').read_text('utf-8').strip()
           for n in ('terms-ru','terms-en','privacy-ru','privacy-en')}
    value=dict(publisher=PUBLISHER,version=REVISION,**terms)
    value['digest']=hashlib.sha256(json.dumps(value,ensure_ascii=False,sort_keys=True).encode()).hexdigest()
    value['notices']=(src/'NOTICE.txt').read_text('utf-8').strip()
    value['licenses']={p.stem:p.read_text('utf-8') for p in sorted((src/'licenses').glob('*.txt'))}
    return value

def pack():
    return json.dumps(data(),ensure_ascii=False,separators=(',',':')).encode('utf-8')

def current(record,doc):
    return (isinstance(record,dict) and record.get('digest')==doc['digest']
            and record.get('version')==doc['version'] and type(record.get('acceptedAt')) is int
            and record['acceptedAt']>0)

def receipt(doc):
    return dict(digest=doc['digest'],version=doc['version'],acceptedAt=int(time.time()*1000))

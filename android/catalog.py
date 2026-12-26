import re,json,hashlib,pathlib
root=pathlib.Path('../tinyasr-main')
rows=[]
for file,langs in re.findall(r'file: "([^"]+\.tzf)", name: ".*?", langs: (\[.*?\])',(root/'web/index.html').read_text()):
 langs=json.loads(langs)
 if file=='fa.tzf':file='en-fa.tzf';langs=['fa','en']
 elif 'en' in langs:langs.remove('en')
 if len(langs)>1 and 'bn' in langs:langs.remove('bn')
 f=root/'models'/(file+'.gz')
 sha=hashlib.sha256(f.read_bytes()).hexdigest()
 for lang in langs:
  rows.append('\t'.join([lang,f.name,str(f.stat().st_size),sha]))
pathlib.Path('assets/models.tsv').write_text('\n'.join(rows)+'\n')
print(len(rows),len(set(r.split('\t')[1] for r in rows)))

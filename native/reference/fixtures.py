"""Generate disposable synthetic tables outside the repository."""
import base64
import io
import json
from pathlib import Path
import sys
from PIL import Image, ImageDraw

root = Path(sys.argv[1])
root.mkdir(parents=True, exist_ok=False)

def photo(i):
    image = Image.new("RGB", (160,120), (i%256,i//256,130))
    draw = ImageDraw.Draw(image)
    draw.ellipse((35,15,125,105),fill="white")
    draw.text((64,54),str(i),fill="black")
    buf = io.BytesIO()
    image.save(buf, format='JPEG',quality=82)
    return 'data:image/jpeg;base64,' + base64.b64encode(buf.getvalue()).decode()

def row(i, photos):
    return dict(name=f'Участник {i+1}', grades={k:str((i+int(k))%8) for k in '543210'},
                n=str(i%4), photo=photo(i) if photos else '')

for name, tables, size, photos in [('empty',0,0,False),('small',5,10,False),
        ('medium',20,25,False),('large',100,10,False),('stress',500,10,False),
        ('photos',100,100,True),('single',1,1000,True)]:
    folder = root/name
    folder.mkdir()
    for t in range(tables):
        rows = [row(t*size+i,photos) for i in range(size)]
        path = folder/f'group-{t+1}.json'
        path.write_text(json.dumps(dict(rows=rows),ensure_ascii=False))
        assert json.loads(path.read_text())['rows']==rows
    assert len(list(folder.glob('*.json')))==tables
    print(name,tables,tables*size)
bad = root/'invalid'
bad.mkdir()
for name, content in [('truncated.json','{"rows":['),('broken.xlsx','PK'),
                      ('range.json','{"rows":[{"grades":{"5":10000}}]}'),
                      ('fraction.json','{"rows":[{"n":1.5}]}')]:
    (bad/name).write_text(content)

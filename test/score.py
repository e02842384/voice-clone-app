import numpy as np, re, unicodedata as u
from faster_whisper import WhisperModel
m=WhisperModel('medium',compute_type='int8')
def norm(s): return ''.join(c for c in u.normalize('NFKD',s) if u.category(c)[0]=='L')
def dist(a,b):
    p=list(range(len(b)+1))
    for i,x in enumerate(a,1):
        q=[i]
        for j,y in enumerate(b,1): q.append(min(p[j]+1,q[-1]+1,p[j-1]+(x!=y)))
        p=q
    return p[-1]
err=total=0
for i,t in enumerate(open('test/ar.txt',encoding='utf8').read().split('\n')[:6]):
    x=np.fromfile(f'out{i}.raw','<f4'); x=np.interp(np.arange(0,len(x),1.5),np.arange(len(x)),x).astype('float32')
    h=' '.join(s.text for s in m.transcribe(x,language='ar')[0])
    err+=dist(norm(t),norm(h)); total+=len(norm(t))
print('SCORE',round(100*(1-err/total),1))

import sys, os, struct, json, numpy as np
from pxr import Usd, UsdGeom, UsdShade, Gf, Sdf
from PIL import Image
src, out, name = sys.argv[1], sys.argv[2], sys.argv[3]
maxtex=int(sys.argv[4]) if len(sys.argv)>4 else 512
st=Usd.Stage.Open(src)
scale=UsdGeom.GetStageMetersPerUnit(st) or 1.0
up=UsdGeom.GetStageUpAxis(st)
cache=UsdGeom.XformCache()
os.makedirs(out,exist_ok=True)
def mat_info(prim):
    rel=prim.GetRelationship('material:binding')
    if not rel: return None
    t=rel.GetTargets()
    return str(t[0]) if t else None
def tex_of(mp):
    mat=st.GetPrimAtPath(mp)
    col=None;tex=None
    for sh in Usd.PrimRange(mat):
        if sh.GetTypeName()=='Shader':
            s=UsdShade.Shader(sh)
            ida=s.GetIdAttr().Get()
            if ida=='UsdPreviewSurface':
                i=s.GetInput('diffuseColor')
                if i:
                    c=i.Get()
                    if c is not None: col=[float(x) for x in c]
                    cs=i.GetConnectedSources()
                    if cs and cs[0]:
                        try:
                            src_=cs[0][0].source if hasattr(cs[0][0],'source') else cs[0][0].source
                            f=UsdShade.Shader(src_.GetPrim()).GetInput('file')
                            if f and f.Get(): tex=f.Get().path
                        except Exception as e: pass
    return col,tex
groups={}  # key -> lists
for p in st.Traverse():
    if not p.IsA(UsdGeom.Mesh): continue
    m=UsdGeom.Mesh(p)
    pts=np.array(m.GetPointsAttr().Get(),dtype=np.float64)
    fvc=np.array(m.GetFaceVertexCountsAttr().Get()); fvi=np.array(m.GetFaceVertexIndicesAttr().Get())
    xf=np.array(cache.GetLocalToWorldTransform(p)).reshape(4,4)
    P=(np.c_[pts,np.ones(len(pts))]@xf)[:,:3]*scale
    if up=='Z': P=np.c_[P[:,0],P[:,2],-P[:,1]]
    # triangulate fan
    tri=[];off=0
    for c in fvc:
        for k in range(1,c-1): tri.append((off,off+k,off+k+1))
        off+=c
    tri=np.array(tri)
    vi=fvi[tri].reshape(-1)  # per-corner vertex index
    pos=P[vi]
    pv=UsdGeom.PrimvarsAPI(p).GetPrimvar('st0') or UsdGeom.PrimvarsAPI(p).GetPrimvar('st')
    if pv and pv.Get() is not None:
        uv=np.array(pv.Get(),dtype=np.float64)
        iv=pv.GetIndices()
        ci=np.array(iv) if iv else None
        if pv.GetInterpolation()=='faceVarying':
            corner=(ci if ci is not None else np.arange(len(fvi)))
            uvc=uv[corner[tri.reshape(-1)]]
        else:
            uvc=uv[(ci if ci is not None else np.arange(len(uv)))[vi]] if len(uv)>0 else np.zeros((len(vi),2))
    else: uvc=np.zeros((len(vi),2))
    # flat-ish normals from geometry (smooth by vertex index)
    a=pos[0::3];b=pos[1::3];c=pos[2::3]
    fn=np.cross(b-a,c-a); fn/= (np.linalg.norm(fn,axis=1,keepdims=True)+1e-12)
    vn=np.zeros_like(P); 
    triv=vi.reshape(-1,3)
    for k in range(3): np.add.at(vn,triv[:,k],fn)
    vn/= (np.linalg.norm(vn,axis=1,keepdims=True)+1e-12)
    nrm=vn[vi]
    mp=mat_info(p)
    col,tex=tex_of(mp) if mp else (None,None)
    key=(mp,tex)
    g=groups.setdefault(key,{'pos':[],'nrm':[],'uv':[],'col':col,'tex':tex,'mat':mp})
    g['pos'].append(pos);g['nrm'].append(nrm);g['uv'].append(uvc)
# write
mats=[]
TARGET=float(os.environ.get('TARGET_LEN','4.5'))
allp=np.concatenate([np.concatenate(g['pos']) for g in groups.values()])
mn0,mx0=allp.min(0),allp.max(0)
zl=mx0[2]-mn0[2]; sc=TARGET/zl
cx=(mn0[0]+mx0[0])/2; cz=(mn0[2]+mx0[2])/2; y0=mn0[1]
# rear lights decide facing: want rear at -Z (car faces +Z)
rz=[g['pos'] for k,g in groups.items() if 'red_glass' in str(k[0])]
flip=1.0
if rz:
    rm=np.concatenate(rz[0])[:,2].mean()
    if rm>cz: flip=-1.0
print('scale',sc,'flip',flip,'dims',(mx0-mn0)*sc)
for g in groups.values():
    for i in range(len(g['pos'])):
        p=g['pos'][i].copy(); n=g['nrm'][i].copy()
        p[:,0]=(p[:,0]-cx)*sc; p[:,1]=(p[:,1]-y0)*sc; p[:,2]=(p[:,2]-cz)*sc
        if flip<0:
            p[:,0]*=-1; p[:,2]*=-1; n[:,0]*=-1; n[:,2]*=-1
        g['pos'][i]=p; g['nrm'][i]=n
big=max(groups.values(),key=lambda g: sum(len(a) for a in g['pos']))
bp=np.concatenate(big['pos']); bn=np.concatenate(big['nrm'])
ctr=np.array([0,0.65,0])
sgn=1.0 if np.mean(np.sum(bn*(bp-ctr),axis=1))>0 else -1.0
print('normal sign',sgn)
if sgn<0:
    for g in groups.values():
        g['nrm']=[-n for n in g['nrm']]
allpos=np.concatenate([np.concatenate(g['pos']) for g in groups.values()])
mn,mx=allpos.min(0),allpos.max(0)
print('bbox',mn,mx)
with open(os.path.join(out,name+'.bin'),'wb') as f:
    f.write(struct.pack('<I',len(groups)))
    for key,g in groups.items():
        pos=np.concatenate(g['pos']).astype('<f4'); nrm=np.concatenate(g['nrm']).astype('<f4'); uv=np.concatenate(g['uv']).astype('<f4')
        uv[:,1]=1-uv[:,1] if True else uv[:,1]
        texname=''
        if g['tex']:
            tp=os.path.join(os.path.dirname(src) if False else '',g['tex'])
            texname=os.path.basename(g['tex'])
        col=g['col'] or [0.6,0.6,0.6]
        nm=(g['mat'] or 'none').split('/')[-1]
        name_b=nm.encode(); tex_b=texname.encode()
        f.write(struct.pack('<I',len(name_b))+name_b+struct.pack('<I',len(tex_b))+tex_b)
        f.write(struct.pack('<3f',*col)); f.write(struct.pack('<I',len(pos)))
        f.write(pos.tobytes()); f.write(nrm.tobytes()); f.write(uv.tobytes())
        mats.append((nm,texname,col,len(pos)//3))
for m in mats: print(m)

import shutil
tdir=os.path.join(os.path.dirname(src),'0')
for k,g in groups.items():
    if g['tex']:
        tp=os.path.join(os.path.dirname(src),g['tex'])
        im=Image.open(tp).convert('RGB' if not tp.endswith('png') else 'RGBA'); 
        w,h=im.size; r=min(1,maxtex/max(w,h)); im=im.resize((max(1,int(w*r)),max(1,int(h*r))))
        im.save(os.path.join(out,os.path.basename(g['tex']).rsplit('.',1)[0]+('.png' if tp.endswith('png') else '.jpg')),quality=82)
print('bytes',os.path.getsize(os.path.join(out,name+'.bin')))

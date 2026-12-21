import moderngl, numpy as np, os, re
SH = os.environ.get('VEX_SHADER_DIR', 'effects/build/shaders')  # dari repo root, setelah :effects:testDebugUnitTest
ctx = moderngl.create_standalone_context(backend='egl')
VERT = open(f'{SH}/pass.vert').read()
quad = ctx.buffer(np.array([-1,-1, 1,-1, -1,1, 1,1], dtype='f4').tobytes())
_progs = {}
def prog(name):
    if name not in _progs:
        _progs[name] = ctx.program(vertex_shader=VERT, fragment_shader=open(f'{SH}/{name}.frag').read())
    return _progs[name]

def plan(counts, needs):
    steps=[]; cur=0
    for e,n in enumerate(counts):
        orig = cur if (n>0 and needs[e]) else -1
        for p in range(n):
            dst=0
            while dst==cur or dst==orig: dst+=1
            steps.append((e,p,cur,dst,orig)); cur=dst
    return steps

def mk(img):
    h,w,_=img.shape
    t=ctx.texture((w,h),4,img.astype('f4').tobytes(),dtype='f4')
    t.repeat_x=False; t.repeat_y=False
    return t

def run(chain, img, ppu=1.0):
    """chain: list of (effect_id, npasses, needs_orig, values dict, colors dict, time). img (H,W,4) premultiplied float."""
    h,w,_=img.shape
    bufs=[mk(img), mk(np.zeros_like(img)), mk(np.zeros_like(img))]
    fbos=[ctx.framebuffer(color_attachments=[b]) for b in bufs]
    steps=plan([c[1] for c in chain],[c[2] for c in chain])
    for (e,p,src,dst,orig) in steps:
        eid,_,_,vals,cols,tm=chain[e]
        pr=prog(f'{eid}_{p}')
        fbos[dst].use(); ctx.viewport=(0,0,w,h)
        bufs[src].use(0)
        def setu(n,v):
            if n in pr: pr[n].value=v
        setu('uTex',0)
        if orig>=0:
            bufs[orig].use(1); setu('uOrig',1)
        setu('uSize',(float(w),float(h))); setu('uTexel',(1.0/w,1.0/h)); setu('uPxPerUnit',ppu)
        setu('uTime',tm); setu('uPass',float(p))
        for k,v in vals.items(): setu('u_'+k,float(v))
        for k,argb in cols.items():
            setu('u_'+k,(((argb>>16)&255)/255,((argb>>8)&255)/255,(argb&255)/255,((argb>>24)&255)/255))
        vao=ctx.vertex_array(pr,[(quad,'2f','aPos')])
        vao.render(moderngl.TRIANGLE_STRIP)
    last=steps[-1][3] if steps else 0
    out=np.frombuffer(bufs[last].read(),dtype='f4').reshape(h,w,4).copy()
    return out, steps

import glob
def fx(eid, n, needs, vals, cols=None, t=0.0):
    n=len(glob.glob(f'{SH}/{eid}_*.frag'))  # jumlah lintasan diambil dari hasil dump Kotlin
    return (eid,n,needs,vals,cols or {},t)
def blank(h=64,w=64): return np.zeros((h,w,4),'f4')
def solid(h,w,rgba):
    a=np.zeros((h,w,4),'f4'); r,g,b,al=rgba; a[...]=[r*al,g*al,b*al,al]; return a

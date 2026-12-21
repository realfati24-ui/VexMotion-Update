# Uji perilaku shader efek pada GL perangkat lunak (Mesa llvmpipe), meniru jalur PreviewRenderer.drawWithFx.
# Pakai: ./gradlew :effects:testDebugUnitTest && python3 scripts/gl-effect-tests/test_fx.py
# Butuh: pip install moderngl numpy; apt install libegl1 libgl1-mesa-dri libegl-mesa0. Toleransi identitas 2e-3 karena filter linear llvmpipe berbobot ~1/2048.
from fx import *
import sys
fails=[]
def check(name, cond, info=''):
    print(('OK   ' if cond else 'GAGAL'), name, info)
    if not cond: fails.append(name)

# --- Gaussian blur
img=blank(96,96); img[40:56,40:56]=[1,1,1,1]
o,_=run([fx('gaussian_blur',2,False,dict(radius_x=12,radius_y=12))],img)
check('gaussian: energi alfa terjaga', abs(o[...,3].sum()-img[...,3].sum())/img[...,3].sum()<0.02, f'{o[...,3].sum():.1f} vs {img[...,3].sum():.1f}')
check('gaussian: menyebar keluar kotak', o[36,48,3]>0.02 and o[48,48,3]<1.0)
check('gaussian: simetris', abs(o[48,30,3]-o[48,65,3])<0.02 and abs(o[30,48,3]-o[65,48,3])<0.02)
o0,_=run([fx('gaussian_blur',2,False,dict(radius_x=0,radius_y=0))],img)
check('gaussian: radius 0 = identitas', np.abs(o0-img).max()<1e-5)
ox,_=run([fx('gaussian_blur',2,False,dict(radius_x=12,radius_y=0))],img)
check('gaussian: hanya mendatar', ox[36,48,3]<1e-4 and ox[48,36,3]>0.02)

# --- directional
o,_=run([fx('directional_blur',1,False,dict(angle=0,length=24))],img)
check('blur gerak sudut 0: hanya mendatar', o[48,36,3]>0.05 and o[36,48,3]<1e-4)
o,_=run([fx('directional_blur',1,False,dict(angle=90,length=24))],img)
check('blur gerak sudut 90: hanya tegak', o[36,48,3]>0.05 and o[48,36,3]<1e-4)

# --- radial
o,_=run([fx('radial_blur',1,False,dict(amount=0.3,center_x=0,center_y=0))],img)
check('blur zoom: pusat tetap, tepi menyebar', abs(o[48,48,3]-1)<1e-3 and o[48,58,3]<1.0)

# --- chroma key
ck=blank(32,32)
ck[:,:10]=[0,1,0,1]; ck[:,10:20]=[0,0.6,0,1]; ck[:,20:]=[1,0,0,1]
o,_=run([fx('chroma_key',1,False,dict(similarity=0.4,smoothness=0.15,spill=0.5),{'key':0xFF00FF00})],ck)
check('chroma key: hijau terang dihapus', o[5,5,3]<0.01)
check('chroma key: hijau gelap (bayangan) juga dihapus', o[5,15,3]<0.01)
check('chroma key: merah utuh', abs(o[5,25,3]-1)<1e-3 and abs(o[5,25,0]-1)<1e-3)
o,_=run([fx('chroma_key',1,False,dict(similarity=0.4,smoothness=0.15,spill=0.5),{'key':0xFF0000FF})],ck)
check('chroma key biru: hijau tidak ikut terhapus', o[5,5,3]>0.99)

# --- luma key
lk=blank(8,32); lk[:,:16]=[0.05,0.05,0.05,1]; lk[:,16:]=[0.95,0.95,0.95,1]
o,_=run([fx('luma_key',1,False,dict(mode=0,threshold=0.5,softness=0.1))],lk)
check('luma key hapus gelap', o[2,4,3]<0.01 and o[2,28,3]>0.99)
o,_=run([fx('luma_key',1,False,dict(mode=1,threshold=0.5,softness=0.1))],lk)
check('luma key hapus terang', o[2,4,3]>0.99 and o[2,28,3]<0.01)

# --- glow
gi=blank(96,96); gi[:,:]=[0.05,0.05,0.05,1]; gi[44:52,44:52]=[1,1,1,1]
o,st=run([fx('glow',3,True,dict(threshold=0.6,radius=16,intensity=1.0),{'tint':0xFFFFFFFF})],gi)
check('glow: 3 buffer, asli tidak ditimpa', all(s[3]!=s[4] for s in st) and st[-1][4]==0)
check('glow: tidak pernah mengurangi', (o-gi).min()>-2e-3)
check('glow: halo di sekitar titik terang', o[48,38,0]>gi[48,38,0]+0.05, f'{o[48,38,0]:.3f}')
check('glow: tidak > 1', o.max()<=1.0001)
check('glow: area gelap jauh nyaris tak berubah', abs(o[5,5,0]-gi[5,5,0])<0.01)
gt,_=run([fx('glow',3,True,dict(threshold=0.6,radius=16,intensity=1.0),{'tint':0xFFFF0000})],gi)
check('glow tint merah: halo dominan merah', gt[48,38,0]-gi[48,38,0] > 3*(gt[48,38,2]-gi[48,38,2]) )
g0,_=run([fx('glow',3,True,dict(threshold=0.6,radius=16,intensity=0.0),{'tint':0xFFFFFFFF})],gi)
check('glow intensitas 0 = identitas', np.abs(g0-gi).max()<2e-3)

# --- drop shadow (kotak buram di tengah, +offset = kanan/bawah)
si=blank(128,128); si[50:70,50:70]=[1,0,0,1]
o,_=run([fx('drop_shadow',3,True,dict(offset_x=16,offset_y=16,blur=6,opacity=0.8),{'color':0xFF000000})],si)
check('bayangan: gambar asli utuh', np.abs(o[52:68,52:68]-si[52:68,52:68]).max()<1e-4)
check('bayangan: muncul di kanan-bawah', o[78,78,3]>0.5, f'{o[78,78,3]:.2f}')
check('bayangan: tidak muncul di kiri-atas', o[45,45,3]<0.02 and o[78,78,3]>10*o[42,42,3])
check('bayangan: hitam di bawah gambar', o[78,78,0]<0.01 and o[78,78,2]<0.01)
check('bayangan: opasitas membatasi alfa', o[78,78,3]<=0.81)
s0,_=run([fx('drop_shadow',3,True,dict(offset_x=16,offset_y=16,blur=0,opacity=1),{'color':0xFF000000})],si)
check('bayangan blur 0: tepi tegas', s0[78,78,3]>0.99 and s0[78,92,3]<0.01)

# --- levels / tint / invert style
li=solid(8,8,(0.5,0.5,0.5,1))
o,_=run([fx('levels',1,False,dict(black=0.0,white=1.0,gamma=2.0))],li)
check('level gamma 2 mencerahkan tengah', o[2,2,0]>0.65, f'{o[2,2,0]:.3f}')
o,_=run([fx('levels',1,False,dict(black=0.5,white=1.0,gamma=1.0))],li)
check('level titik hitam 50% -> 0', o[2,2,0]<0.01)
o,_=run([fx('tint',1,False,dict(amount=1.0),{'dark':0xFF000000,'light':0xFFFFFFFF})],solid(8,8,(1,0,0,1)))
check('tint hitam-putih: merah jadi abu', abs(o[2,2,0]-o[2,2,1])<1e-3 and abs(o[2,2,1]-0.299)<0.01)
o,_=run([fx('tint',1,False,dict(amount=0.0),{'dark':0xFF000000,'light':0xFFFFFFFF})],solid(8,8,(1,0,0,1)))
check('tint jumlah 0 = identitas', abs(o[2,2,0]-1)<1e-4 and o[2,2,1]<1e-4)

# --- vignette
vi=solid(64,64,(1,1,1,1))
o,_=run([fx('vignette',1,False,dict(amount=0.8,size=0.4,softness=0.5))],vi)
check('vinyet: pusat utuh, sudut gelap', o[32,32,0]>0.99 and o[1,1,0]<0.4, f'{o[32,32,0]:.2f} {o[1,1,0]:.2f}')
check('vinyet: alfa tidak berubah', np.abs(o[...,3]-1).max()<1e-5)

# --- pixelate
pi=np.random.RandomState(1).rand(64,64,4).astype('f4'); pi[...,:3]*=pi[...,3:4]
o,_=run([fx('pixelate',1,False,dict(size=16))],pi)
check('mosaik: isi tiap kotak seragam', np.abs(o[1:15,1:15]-o[8,8]).max()<0.03 and np.abs(o[17:31,17:31]-o[24,24]).max()<0.03)

# --- sharpen
fl=solid(32,32,(0.4,0.4,0.4,1))
o,_=run([fx('sharpen',1,False,dict(amount=2.0,radius=1.5))],fl)
check('pertajam: area rata tak berubah', np.abs(o-fl).max()<2e-3)
ed=blank(32,32); ed[:,:16]=[0.3,0.3,0.3,1]; ed[:,16:]=[0.7,0.7,0.7,1]
o,_=run([fx('sharpen',1,False,dict(amount=2.0,radius=1.5))],ed)
check('pertajam: kontras tepi naik', o[16,14,0]<0.3-0.02 and o[16,17,0]>0.7+0.02)

# --- film grain
gr=solid(32,32,(0.5,0.5,0.5,1)); trans=blank(32,32)
a,_=run([fx('film_grain',1,False,dict(amount=0.5,size=1),t=0.0)],gr)
b,_=run([fx('film_grain',1,False,dict(amount=0.5,size=1),t=0.5)],gr)
check('grain: ada variasi', a[...,0].std()>0.05, f'std={a[...,0].std():.3f}')
check('grain: berganti menurut waktu', np.abs(a-b).mean()>0.02)
c,_=run([fx('film_grain',1,False,dict(amount=0.5,size=1),t=0.0)],gr)
check('grain: deterministik pada waktu sama', np.abs(a-c).max()<1e-6)
d,_=run([fx('film_grain',1,False,dict(amount=0.5,size=1),t=0.0)],trans)
check('grain: bagian transparan tetap kosong', np.abs(d).max()<1e-6)
e,_=run([fx('film_grain',1,False,dict(amount=0.0,size=1),t=0.0)],gr)
check('grain jumlah 0 = identitas', np.abs(e-gr).max()<1e-5)

# --- chromatic aberration
ca=blank(32,64); ca[:,28:36]=[1,1,1,1]
o,_=run([fx('chromatic_aberration',1,False,dict(amount=4,angle=0))],ca)
check('aberasi: merah & biru bergeser berlawanan', o[16,24,0]>0.5 and o[16,24,2]<0.1 and o[16,39,2]>0.5 and o[16,39,0]<0.1, f'{o[16,24]} {o[16,39]}')
o,_=run([fx('chromatic_aberration',1,False,dict(amount=0,angle=0))],ca)
check('aberasi 0 = identitas', np.abs(o-ca).max()<1e-5)

# --- wave
wi=np.random.RandomState(2).rand(64,64,4).astype('f4'); wi[...,:3]*=wi[...,3:4]
o,_=run([fx('wave_warp',1,False,dict(direction=0,amplitude=0,wavelength=80,speed=0.5),t=0.3)],wi)
check('gelombang amplitudo 0 = identitas', np.abs(o-wi).max()<2e-3)
bar=blank(64,64); bar[:,28:36]=[1,1,1,1]
o,_=run([fx('wave_warp',1,False,dict(direction=0,amplitude=6,wavelength=64,speed=0),t=0.0)],bar)
cols=[np.argmax(o[r,:,3]) for r in range(0,64,4)]
check('gelombang mendatar: kolom bergeser per baris', max(cols)-min(cols)>=6, f'{min(cols)}..{max(cols)}')
o2,_=run([fx('wave_warp',1,False,dict(direction=0,amplitude=6,wavelength=64,speed=1),t=0.25)],bar)
check('gelombang bergerak menurut waktu', np.abs(o-o2).max()>0.1)

# --- rantai: blur lalu glow lalu bayangan (urutan buffer campuran)
ch=[fx('gaussian_blur',2,False,dict(radius_x=4,radius_y=4)), fx('glow',3,True,dict(threshold=0.5,radius=10,intensity=1),{'tint':0xFFFFFFFF}), fx('drop_shadow',3,True,dict(offset_x=8,offset_y=8,blur=4,opacity=0.7),{'color':0xFF000000}), fx('invert',1,False,dict(amount=0.0))]
o,st=run(ch,gi)
check('rantai 4 efek: tidak ada NaN, nilai 0..1', np.isfinite(o).all() and o.min()>=-1e-4 and o.max()<=1.0001, f'langkah={len(st)}')
print('\nGAGAL:', fails if fails else 'tidak ada')
sys.exit(1 if fails else 0)

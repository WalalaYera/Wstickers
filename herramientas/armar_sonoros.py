"""Arma el paquete «Prueba con sonido». Uso: armar_sonoros.py cuadros sonidos_ogg destino"""
from PIL import Image;import glob,json,os,subprocess,sys
cu,so,de=sys.argv[1:];os.makedirs(de,exist_ok=True);st=[]
for k,n,e in(('bocina','Bocina',['📢','😤']),('gong','Gong',['🛎️','😵']),('timbre','Timbre',['🔔','🙋']),('trombon','Trombón triste',['🎺','😞'])):
    F=[Image.open(p).convert('RGBA') for p in sorted(glob.glob(f'{cu}/{k}/*.png'))]
    for q,a in((80,70),(68,50),(55,40)):
        F[0].save(f'{de}/{k}.webp',save_all=True,append_images=F[1:],duration=66,loop=0,quality=q,alpha_quality=a,method=4,background=(0,0,0,0))
        if os.path.getsize(f'{de}/{k}.webp')<470_000:break
    # Receta de WhatsApp: mono, volumen parejo y sin huecos en los tiempos.
    subprocess.run(['ffmpeg','-y','-v','error','-i',f'{so}/{k}.ogg','-ac','1','-af','loudnorm=I=-16:TP=-2,aresample=48000:async=1:first_pts=0','-c:a','libopus','-b:a','48k','-map_metadata','-1',f'{de}/{k}.opus'],check=True)
    st.append(dict(archivo=k+'.webp',nombre=n,emojis=e,sonido=k+'.opus'))
    print(k,len(F),q,os.path.getsize(f'{de}/{k}.webp'),os.path.getsize(f'{de}/{k}.opus'))
Image.open(f'{cu}/timbre/006.png').resize((96,96),Image.LANCZOS).save(f'{de}/icono.png',optimize=True)
json.dump(dict(nombre='Prueba con sonido',animado=True,sonido=True,icono='icono.png',stickers=st),open(f'{de}/paquete.json','w'),ensure_ascii=False,indent=1)

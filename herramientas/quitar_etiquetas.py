"""Deja en los WebP solo los bloques de imagen. Con la etiqueta C2PA, WhatsApp agregaba el sticker pero no lo dibujaba.
Uso: python3 quitar_etiquetas.py archivo.webp...   (Los originales no se tocan.)"""
import sys
IMAGEN = {b'VP8X', b'ANIM', b'ANMF', b'ALPH', b'VP8 ', b'VP8L'}
for f in sys.argv[1:]:
    b = open(f, 'rb').read(); i = 12; sale = b''; fuera = []
    while i + 8 <= len(b):
        z = int.from_bytes(b[i+4:i+8], 'little'); fin = i + 8 + z + (z & 1)
        if b[i:i+4] in IMAGEN: sale += b[i:fin]
        else: fuera.append(b[i:i+4].decode('latin1'))
        i = fin
    assert i == len(b), f
    if fuera:
        open(f, 'wb').write(b'RIFF' + (len(sale) + 4).to_bytes(4, 'little') + b'WEBP' + sale)
        print(f, 'sin', fuera)

"""Builds res/font/dots.ttf, the 5x7 dot font used by the ticking clocks. Needs: pip install fonttools"""
import math, pathlib
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen
G={'0':'01110,10001,10011,10101,11001,10001,01110','1':'00100,01100,00100,00100,00100,00100,01110','2':'01110,10001,00001,00110,01000,10000,11111','3':'11110,00001,00001,01110,00001,00001,11110','4':'00010,00110,01010,10010,11111,00010,00010','5':'11111,10000,11110,00001,00001,10001,01110','6':'00110,01000,10000,11110,10001,10001,01110','7':'11111,00001,00010,00100,01000,01000,01000','8':'01110,10001,10001,01110,10001,10001,01110','9':'01110,10001,10001,01111,00001,00010,01100',':':'0,0,1,0,1,0,0'}
R=43  # dot radius in units; one dot step is 100, so 7 rows fill the 700 em
def dot(p,x,y):
    n=8; k=R/math.cos(math.pi/n)
    p.moveTo((round(x+R),round(y)))
    for i in range(n):
        a=-2*math.pi*(i+.5)/n; b=-2*math.pi*(i+1)/n
        p.qCurveTo((round(x+k*math.cos(a)),round(y+k*math.sin(a))),(round(x+R*math.cos(b)),round(y+R*math.sin(b))))
    p.closePath()
names={c:f'uni{ord(c):04X}' for c in G}; glyphs={}; adv={}
for c,s in G.items():
    p=TTGlyphPen(None); rows=s.split(',')
    for r,l in enumerate(rows):
        for x,b in enumerate(l):
            if b=='1': dot(p,x*100+50,700-(r*100+50))
    glyphs[names[c]]=p.glyph(); adv[names[c]]=((len(rows[0])+1)*100,0)
e=TTGlyphPen(None).glyph(); order=['.notdef','space']+list(names.values())
glyphs.update({'.notdef':e,'space':e}); adv.update({'.notdef':(300,0),'space':(300,0)})
f=FontBuilder(700); f.setupGlyphOrder(order); f.setupCharacterMap({32:'space',**{ord(c):n for c,n in names.items()}}); f.setupGlyf(glyphs)
g=f.font['glyf']; f.setupHorizontalMetrics({n:(a,g[n].xMin if hasattr(g[n],'xMin') else 0) for n,(a,_) in adv.items()})
f.setupHorizontalHeader(ascent=700,descent=0); f.setupOS2(sTypoAscender=700,sTypoDescender=0,sTypoLineGap=0,usWinAscent=700,usWinDescent=0)
f.setupNameTable({'familyName':'Dots','styleName':'Regular'}); f.setupPost()
f.save(pathlib.Path(__file__).parent.parent/'app/src/main/res/font/dots.ttf')

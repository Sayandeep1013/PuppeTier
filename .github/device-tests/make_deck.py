"""Makes a small test deck: notes, a hidden slide (4) and two animations on the last slide. python make_deck.py out.pptx [--wide|--square]"""
import sys
from lxml import etree
from pptx import Presentation
from pptx.util import Inches

P = 'http://schemas.openxmlformats.org/presentationml/2006/main'


def click(n, shape_id):
    """One "Appear" on click."""
    i = 3 + n * 4
    return f'''<p:par><p:cTn id="{i}" fill="hold"><p:stCondLst><p:cond delay="indefinite"/></p:stCondLst><p:childTnLst><p:par><p:cTn id="{i+1}" fill="hold"><p:stCondLst><p:cond delay="0"/></p:stCondLst><p:childTnLst>
<p:par><p:cTn id="{i+2}" presetID="1" presetClass="entr" presetSubtype="0" fill="hold" nodeType="clickEffect"><p:stCondLst><p:cond delay="0"/></p:stCondLst><p:childTnLst>
<p:set><p:cBhvr><p:cTn id="{i+3}" dur="1" fill="hold"><p:stCondLst><p:cond delay="0"/></p:stCondLst></p:cTn><p:tgtEl><p:spTgt spid="{shape_id}"/></p:tgtEl><p:attrNameLst><p:attrName>style.visibility</p:attrName></p:attrNameLst></p:cBhvr><p:to><p:strVal val="visible"/></p:to></p:set>
</p:childTnLst></p:cTn></p:par></p:childTnLst></p:cTn></p:par></p:childTnLst></p:cTn></p:par>'''


def animate(slide, shapes):
    xml = f'''<p:timing xmlns:p="{P}"><p:tnLst><p:par><p:cTn id="1" dur="indefinite" restart="never" nodeType="tmRoot"><p:childTnLst><p:seq concurrent="1" nextAc="seek"><p:cTn id="2" dur="indefinite" nodeType="mainSeq"><p:childTnLst>{''.join(click(n, s.shape_id) for n, s in enumerate(shapes))}</p:childTnLst></p:cTn><p:prevCondLst><p:cond evt="onPrev" delay="0"><p:tgtEl><p:sldTgt/></p:tgtEl></p:cond></p:prevCondLst><p:nextCondLst><p:cond evt="onNext" delay="0"><p:tgtEl><p:sldTgt/></p:tgtEl></p:cond></p:nextCondLst></p:seq></p:childTnLst></p:cTn></p:par></p:tnLst></p:timing>'''
    slide._element.append(etree.fromstring(xml))


deck = Presentation()  # 4:3
if '--square' not in sys.argv:
    deck.slide_width, deck.slide_height = Inches(13.333), Inches(7.5)
titles = ['Welcome', 'Two', 'Three', 'Hidden slide', 'Five', 'Last slide, two animations']
for n, title in enumerate(titles, 1):
    slide = deck.slides.add_slide(deck.slide_layouts[5])
    slide.shapes.title.text = title
    slide.notes_slide.notes_text_frame.text = f'Notes for slide {n}'
    if n == 4:
        slide._element.set('show', '0')
    if n == 6:
        boxes = []
        for k in range(2):
            box = slide.shapes.add_textbox(Inches(1), Inches(3 + k), Inches(5), Inches(0.8))
            box.text_frame.text = f'Appears with press {k + 1}'
            boxes.append(box)
        animate(slide, boxes)
deck.save(sys.argv[1])
print('made', sys.argv[1])

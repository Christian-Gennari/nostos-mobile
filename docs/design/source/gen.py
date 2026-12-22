import re
P='/home/dev/coding/projects/nostos-rebirth/Nostos.Frontend/node_modules/@phosphor-icons/core/assets/'
def ic(n,s=22,w='regular'):
    f=P+w+'/'+n+('' if w=='regular' else '-'+w)+'.svg'
    return re.sub(r'<svg ',f'<svg width="{s}" height="{s}" ',open(f).read(),1)
def cov(i,w,extra=''): return f'<img class="cv" src="img/{i}.jpg" style="width:{w}px;height:{round(w*1.5)}px;{extra}">'
MOBY,MIDD,WALD,MEDI,FRAN,PRID,DALL,ODYS,HEAR,SENE,CONF,CRIM='e7a021ba e9588f92 b4eda29b 41082fb4 2c180488 0a229ae8 405951d2 d238febc 1af9953d c3f0b18a 5ba53be9 90b1b576'.split()
st=f'<div class="st"><span>9:41</span><span class="r">{ic("wifi-high",15,"bold")}{ic("battery-high",18,"fill")}</span></div>'
def nav(a):
    o=''
    for n,i in [('Home','house'),('Library','books'),('Notes','note'),('Search','magnifying-glass')]:
        o+=f'<div class="ni {"on" if n==a else ""}"><span>{ic(i,22,"fill" if n==a else "regular")}</span>{n}</div>'
    return f'<div class="nav">{o}</div>'
mini=f'<div class="mini">{cov(MIDD,30)}<div class="g"><b>Middlemarch</b><small>Chapter 20 · 14 min left</small></div>{ic("play",22,"fill")}<i style="width:42%"></i></div>'
fab=f'<div class="fab">{ic("plus",22,"bold")}</div>'
pill='<div class="pill"></div>'
def ph(cap,body,cls=''): return f'<figure><div class="ph {cls}">{st}{body}{pill}</div><figcaption>{cap}</figcaption></figure>'
on=ic("check-circle",14,"fill")
homeA=f'''<div class="pad" style="padding-top:18px"><div class="hero">{cov(MOBY,172)}</div>
<h1 style="text-align:center;margin-top:22px">Moby-Dick</h1><p class="mu" style="text-align:center;margin:2px 0 0">Herman Melville</p>
<p class="last">“…I quietly take to the ship. There is nothing surprising in this.”</p>
<div class="btn">Continue reading</div><p class="tiny" style="text-align:center;margin-top:10px">Chapter 1 · 8% · on this phone</p></div>
<div class="strip">{cov(MEDI,54)}{cov(WALD,54)}{cov(FRAN,54)}{cov(DALL,54)}{cov(ODYS,54)}</div>{mini}{nav("Home")}'''
homeB=f'''<div class="pad" style="padding-top:20px"><h1 class="big">Tuesday evening</h1>
<div class="row lead">{cov(MOBY,92)}<div class="g"><h2>Moby-Dick</h2><p class="mu">Herman Melville</p><p class="tiny" style="margin-top:8px">Chapter 1 · 8%</p><div class="btn sm">Continue</div></div></div>
<div class="row li">{cov(MIDD,40)}<div class="g"><b>Middlemarch</b><small>Chapter 20 · 14 min left</small></div>{ic("headphones",20)}</div>
<div class="row li">{cov(MEDI,40)}<div class="g"><b>Meditations</b><small>Book four · 31%</small></div>{ic("book-open",20)}</div>
<h3>You kept this in October</h3>
<p class="q"><mark class="sage">If we had a keen vision and feeling of all ordinary human life, it would be like hearing the grass grow and the squirrel’s heart beat…</mark></p>
<p class="tiny">George Eliot, Middlemarch · chapter 20</p></div>{fab}{nav("Home")}'''
def tile(i,t,a,d=False): return f'<div class="tile">{cov(i,100)}<b>{t}</b><small>{on if d else ""}{a}</small></div>'
lib=f'''<div class="pad" style="padding-top:20px"><div class="hd"><h1 class="big">Library</h1><span>{ic("sliders-horizontal")}</span></div>
<div class="chips"><span class="on">All</span><span>On this phone</span><span>Reading</span><span>Audiobooks</span></div>
<div class="grid">{tile(MOBY,"Moby-Dick","Melville",1)}{tile(MIDD,"Middlemarch","Eliot",1)}{tile(MEDI,"Meditations","Aurelius",1)}{tile(WALD,"Walden","Thoreau")}{tile(FRAN,"Frankenstein","Shelley")}{tile(PRID,"Pride and…","Austen")}{tile(DALL,"Mrs. Dalloway","Woolf")}{tile(ODYS,"The Odyssey","Homer",1)}{tile(HEAR,"Heart of…","Conrad")}</div></div>{nav("Library")}'''
book=f'''<div class="tb">{ic("arrow-left")}<span class="g"></span>{ic("heart")}{ic("dots-three-vertical",22,"bold")}</div>
<div class="pad"><div class="row" style="align-items:flex-end;gap:18px">{cov(MIDD,124)}<div class="g"><h1>Middle&shy;march</h1><p class="mu">George Eliot</p><p class="tiny" style="margin-top:10px">1871 · 3 editions</p></div></div>
<div class="two"><div class="btn">{ic("book-open",19)}Read</div><div class="btn out">{ic("headphones",19)}Listen</div></div>
<p class="tiny dl">{on}Ebook and audiobook are on this phone · 412 MB</p>
<div class="hd" style="margin-top:22px"><h3 style="margin:0">Notes</h3><span class="tiny">18</span></div>
<p class="q"><mark class="sage">…we should die of that roar which lies on the other side of silence.</mark></p><p class="note">The whole book in one sentence. Use for the essay on attention.</p><p class="tiny"><span class="tp">Attention</span> chapter 20</p>
<hr><p class="q"><mark class="amber">The growing good of the world is partly dependent on unhistoric acts…</mark></p><p class="tiny"><span class="tp">Moral luck</span> finale</p></div>{nav("Library")}'''
T1='Call me Ishmael. Some years ago—never mind how long precisely—having little or no money in my purse, and nothing particular to interest me on shore, I thought I would sail about a little and see the watery part of the world. It is a way I have of driving off the spleen and regulating the circulation.'
T2='whenever I find myself growing grim about the mouth; whenever it is a damp, drizzly November in my soul;'
T3=' whenever I find myself involuntarily pausing before coffin warehouses, and bringing up the rear of every funeral I meet; and especially whenever my hypos get such an upper hand of me, that it requires a strong moral principle to prevent me from deliberately stepping into the street, and methodically knocking people’s hats off—then, I account it high time to get to sea as soon as I can.'
def page(sel,h=True): return f'<div class="page">{"<h4>Loomings</h4>" if h else ""}<p>{T1} {"<span class=sel>" if sel else ""}W{T2[1:]}{"</span>" if sel else ""}{T3} This is my substitute for pistol and ball.</p></div>'
read=f'{page(0)}<div class="ft"><span>4 pages left in chapter</span><span>8%</span></div>'
ctl=f'''<div class="tb over">{ic("arrow-left")}<span class="g"><b>Moby-Dick</b></span>{ic("magnifying-glass")}{ic("bookmark-simple")}</div>{page(0)}
<div class="ctl"><div class="sl"><i style="width:8%"></i><u style="left:8%"></u></div><div class="hd tiny" style="margin:0 0 6px"><span>1. Loomings</span><span>8%</span></div><div class="tools"><div>{ic("list")}Contents</div><div>{ic("note-pencil")}Notes</div><div>{ic("text-aa")}Text</div><div>{ic("headphones")}Listen</div></div></div>'''
sel=f'''{page(1)}<div class="ctl selb"><div class="pens"><span style="background:#b7e4cf" class="on"></span><span style="background:#ffda00"></span><span style="background:#bcd9f2"></span><span style="background:#f7c6d9"></span><b class="g"></b><span class="ib">{ic("copy")}</span><span class="ib">{ic("dots-three",22,"bold")}</span></div><div class="two" style="margin-top:12px"><div class="btn out">{ic("note-pencil",19)}Add note</div><div class="btn">{ic("highlighter",19)}Highlight</div></div></div>'''
play=f'''<div class="tb">{ic("caret-down")}<span class="g"></span>{ic("list")}</div><div class="pad" style="text-align:center;padding-top:14px">{cov(MIDD,212,"margin:0 auto")}
<h1 style="margin-top:26px">Chapter 20</h1><p class="mu">Middlemarch · George Eliot</p>
<div class="sl" style="margin-top:26px"><i style="width:62%"></i><u style="left:62%"></u></div><div class="hd tiny" style="margin:0"><span>23:08</span><span>14 min left</span></div>
<div class="pc">{ic("skip-back",24,"fill")}{ic("arrow-counter-clockwise",30)}<span>{ic("pause",30,"fill")}</span>{ic("arrow-clockwise",30)}{ic("skip-forward",24,"fill")}</div>
<div class="tools"><div>{ic("gauge")}1.2×</div><div>{ic("moon")}Sleep</div><div>{ic("scissors")}Keep this</div><div>{ic("book-open")}Read</div></div></div>'''
capt=f'''<div class="tb">{ic("x")}<span class="g"></span><b style="font-size:15px">Save</b></div><div class="photo"><p>The longest and shortest are thus brought to the same. <mark class="sage2">For the present is the same to all, though that which perishes is not the same;</mark> and so that which is lost appears to be a mere moment.</p></div>
<div class="pad" style="padding-top:18px"><p class="q" style="margin-top:0">For the present is the same to all, though that which perishes is not the same;</p><div class="row li" style="border-top:1px solid var(--bd);margin-top:14px">{cov(MEDI,34)}<div class="g"><b>Meditations</b><small>Marcus Aurelius · paper</small></div>{ic("caret-right",18)}</div><div class="row li"><div class="g"><b>Page</b></div><b>24</b></div><div class="row li"><div class="g mu">Add a thought or a [[topic]]</div></div></div>'''
css=open('style.css').read()
def doc(items,cols): return f'<!doctype html><meta charset=utf-8><style>{css}</style><main style="grid-template-columns:repeat({cols},360px)">{"".join(items)}</main>'
open('home.html','w').write(doc([ph('A · One book',homeA),ph('B · The desk',homeB),ph('A · dark',homeA,'dark'),ph('B · dark',homeB,'dark')],4))
open('screens.html','w').write(doc([ph('Library',lib),ph('Book page',book),ph('Player',play),ph('Photo quote',capt)],4))
open('reader.html','w').write(doc([ph('Reading',read,'paper'),ph('After a tap',ctl,'paper'),ph('Selected text',sel,'paper'),ph('Dark',sel,'dark')],4))
